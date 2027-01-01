package com.studiobing.ophone;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Turns sounds that were written down into a voice. It runs as a small program of its own next to the game: whatever goes wrong in there, the game doesn't even
 * notice, and all of its memory is free again as soon as it's closed. That's why it knows nothing but Java itself and what was downloaded, and why all of it has
 * to be in this one class. It ends by itself when nobody's there anymore to tell it something.
 */
public final class KoreProgram {
    /** What it's told, and what it tells. */
    static final int SAY = 1, FORGET = 2, READY = 1, SOUND = 2, TROUBLE = 3;
    /** How much belongs to one length in the file with the voice, and how many lengths there are. */
    private static final int STYLE = 256, LENGTHS = 510;

    private static final LinkedBlockingQueue<Object[]> WORK = new LinkedBlockingQueue<>();
    private static volatile int first;
    /** What's being made right now, so it can be stopped in the middle. */
    private static volatile Object run;
    private static volatile int runs = -1;

    private KoreProgram() {
    }

    /** @param args the file with the model, the one with the voice, and how many threads it may use */
    public static void main(String[] args) throws Exception {
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(System.out, 1 << 16));
        // Whatever else is written there would be taken for a sound.
        System.setOut(new PrintStream(System.err));
        Thread ears = new Thread(() -> listen(new DataInputStream(new BufferedInputStream(System.in))), "listens");
        ears.setDaemon(true);
        ears.start();
        // What it's calculated with leaves an empty folder there every time.
        File[] left = new File(System.getProperty("java.io.tmpdir")).listFiles();
        if (left != null) for (File one : left) one.delete();
        try {
            speak(args, out);
        } catch (Throwable e) {
            Throwable why = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            why.printStackTrace();
            trouble(out, -1, why);
        }
        // Not the long way out, as some of what's loaded crashes there.
        Runtime.getRuntime().halt(0);
    }

    private static void listen(DataInputStream in) {
        try {
            while (true) {
                int what = in.readByte(), id = in.readInt();
                if (what == FORGET) {
                    first = id;
                    WORK.removeIf(one -> (int) one[0] < id);
                    Object now = run;
                    if (now != null && runs < id) now.getClass().getMethod("setTerminate", boolean.class).invoke(now, true);
                    continue;
                }
                long[] sounds = new long[in.readInt()];
                for (int i = 0; i < sounds.length; i++) sounds[i] = in.readUnsignedByte();
                WORK.add(new Object[]{id, sounds, in.readFloat()});
            }
        } catch (IOException | ReflectiveOperationException e) {
            // The game's gone.
            Runtime.getRuntime().halt(0);
        }
    }

    private static void trouble(DataOutputStream out, int id, Throwable why) throws IOException {
        out.writeByte(TROUBLE);
        out.writeInt(id);
        out.writeUTF(String.valueOf(why).substring(0, Math.min(300, String.valueOf(why).length())));
        out.flush();
    }

    private static void speak(String[] args, DataOutputStream out) throws Exception {
        ByteBuffer voice = ByteBuffer.allocate(STYLE * LENGTHS * 4).order(ByteOrder.LITTLE_ENDIAN);
        try (InputStream in = new FileInputStream(new File(args[1]))) {
            in.readNBytes(voice.array(), 0, voice.capacity());
        }
        // Only by their names, as none of this is there when the mod's built.
        Class<?> environments = Class.forName("ai.onnxruntime.OrtEnvironment"), sessions = Class.forName("ai.onnxruntime.OrtSession"), options = Class.forName("ai.onnxruntime.OrtSession$SessionOptions"),
            runOptions = Class.forName("ai.onnxruntime.OrtSession$RunOptions"), tensors = Class.forName("ai.onnxruntime.OnnxTensor"), results = Class.forName("ai.onnxruntime.OrtSession$Result");
        Object environment = environments.getMethod("getEnvironment").invoke(null);
        // On Windows it would tell its maker how it's used.
        environments.getMethod("setTelemetry", boolean.class).invoke(environment, false);
        Object how = options.getConstructor().newInstance();
        options.getMethod("setIntraOpNumThreads", int.class).invoke(how, Integer.parseInt(args[2]));
        options.getMethod("setInterOpNumThreads", int.class).invoke(how, 1);
        // Its threads would wait for more work at full speed, which the game needs more.
        options.getMethod("addConfigEntry", String.class, String.class).invoke(how, "session.intra_op.allow_spinning", "0");
        Object session = environments.getMethod("createSession", String.class, options).invoke(environment, args[0], how);
        out.writeByte(READY);
        out.flush();
        while (true) {
            Object[] next = WORK.take();
            int id = (int) next[0];
            if (id < first) continue;
            long[] sounds = (long[]) next[1], padded = new long[sounds.length + 2];
            System.arraycopy(sounds, 0, padded, 1, sounds.length);
            float[] style = new float[STYLE];
            voice.asFloatBuffer().position(Math.min(sounds.length, LENGTHS - 1) * STYLE).get(style);
            Object options2 = runOptions.getConstructor().newInstance(), result = null;
            Map<String, Object> given = new HashMap<>();
            try {
                given.put("tokens", tensors.getMethod("createTensor", environments, LongBuffer.class, long[].class).invoke(null, environment, LongBuffer.wrap(padded), new long[]{1, padded.length}));
                given.put("style", tensors.getMethod("createTensor", environments, FloatBuffer.class, long[].class).invoke(null, environment, FloatBuffer.wrap(style), new long[]{1, STYLE}));
                given.put("speed", tensors.getMethod("createTensor", environments, FloatBuffer.class, long[].class).invoke(null, environment, FloatBuffer.wrap(new float[]{(float) next[2]}), new long[]{1}));
                runs = id;
                run = options2;
                if (id < first) continue;
                result = sessions.getMethod("run", Map.class, runOptions).invoke(session, given, options2);
                Object sound = results.getMethod("get", int.class).invoke(result, 0);
                FloatBuffer all = (FloatBuffer) tensors.getMethod("getFloatBuffer").invoke(sound);
                if (id < first) continue;
                out.writeByte(SOUND);
                out.writeInt(id);
                out.writeInt(all.remaining());
                while (all.hasRemaining()) out.writeFloat(all.get());
                out.flush();
            } catch (InvocationTargetException e) {
                // Stopped in the middle, as nobody wants to hear it anymore.
                if (id >= first) trouble(out, id, e.getCause());
            } finally {
                run = null;
                if (result != null) ((AutoCloseable) result).close();
                for (Object one : given.values()) ((AutoCloseable) one).close();
                ((AutoCloseable) options2).close();
            }
        }
    }
}
