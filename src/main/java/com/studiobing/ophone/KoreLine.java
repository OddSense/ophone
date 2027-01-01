package com.studiobing.ophone;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** The game's end of the line to {@link KoreProgram}. Everybody who's told something here is told on another thread. */
final class KoreLine implements AutoCloseable {
    interface Hears {
        void ready();

        /** What was asked for with this number, as numbers from -1 to 1. */
        void sound(int id, float[] sound);

        /** It's gone, for whatever reason. After {@link #close} nobody's told. */
        void gone(String why);
    }

    /** A minute of sound. Anything longer is none. */
    private static final int MOST = 24_000 * 60;
    private final Process program;
    private final DataOutputStream to;
    private final Hears hears;
    private volatile boolean closed;

    /** @param folder with everything that was downloaded, see {@link KoreKit} */
    KoreLine(Path folder, Hears hears) throws IOException {
        this.hears = hears;
        // Always this version of it.
        String name = KoreProgram.class.getName().replace('.', '/') + ".class";
        Path copy = folder.resolve(KoreKit.CODE).resolve(name);
        Files.createDirectories(copy.getParent());
        try (InputStream in = KoreProgram.class.getResourceAsStream("KoreProgram.class")) {
            if (in == null) throw new IOException("a part of oPhone is missing");
            Files.copy(in, copy, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.createDirectories(folder.resolve(KoreKit.TEMP));
        ProcessBuilder how = new ProcessBuilder(command(folder)).directory(folder.toFile()).redirectError(folder.resolve("last.log").toFile());
        // What's meant for the game would be read by this Java, too.
        how.environment().keySet().removeAll(List.of("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS"));
        program = how.start();
        to = new DataOutputStream(new BufferedOutputStream(program.getOutputStream()));
        Thread thread = new Thread(this::listen, "oPhone Kore");
        thread.setDaemon(true);
        thread.start();
    }

    private static List<String> command(Path folder) {
        List<String> all = new ArrayList<>();
        // The game goes first. Windows has no such thing, but there it's at most every second core.
        if (Files.isExecutable(Path.of("/usr/bin/nice"))) all.addAll(List.of("/usr/bin/nice", "-n", "5"));
        all.add(ProcessHandle.current().info().command().orElseGet(() -> Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        all.addAll(List.of("-Xmx96m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:-UsePerfData", "-Djava.awt.headless=true", "-Djava.io.tmpdir=" + folder.resolve(KoreKit.TEMP), "-Donnxruntime.native.path=" + folder.resolve(KoreKit.NATIVE), "--enable-native-access=ALL-UNNAMED",
            "-cp", folder.resolve(KoreKit.CODE).toString(), KoreProgram.class.getName(), folder.resolve(KoreKit.MODEL).toString(), folder.resolve(KoreKit.VOICE).toString(), String.valueOf(threads(Runtime.getRuntime().availableProcessors()))));
        return all;
    }

    static int threads(int processors) {
        return Math.clamp(processors / 2, 1, 4);
    }

    /** @param sounds the numbers of the sounds, see {@link KoreWords#numbers} */
    synchronized void say(int id, byte[] sounds, float speed) throws IOException {
        to.writeByte(KoreProgram.SAY);
        to.writeInt(id);
        to.writeInt(sounds.length);
        to.write(sounds);
        to.writeFloat(speed);
        to.flush();
    }

    /** Everything before this one doesn't matter anymore. */
    synchronized void forget(int id) throws IOException {
        to.writeByte(KoreProgram.FORGET);
        to.writeInt(id);
        to.flush();
    }

    private void listen() {
        String why = "it ended";
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(program.getInputStream(), 1 << 16))) {
            while (true) {
                int what = in.read();
                if (what < 0) break;
                if (what == KoreProgram.READY) hears.ready();
                else if (what == KoreProgram.SOUND) {
                    int id = in.readInt(), length = in.readInt();
                    if (length < 0 || length > MOST) throw new IOException("a sound with " + length + " numbers");
                    float[] sound = new float[length];
                    for (int i = 0; i < length; i++) sound[i] = in.readFloat();
                    hears.sound(id, sound);
                } else if (what == KoreProgram.TROUBLE) {
                    in.readInt();
                    why = in.readUTF();
                    break;
                } else throw new IOException("something else was written there");
            }
        } catch (IOException e) {
            why = e.toString();
        }
        boolean told = closed;
        close();
        if (!told) hears.gone(why);
    }

    boolean open() {
        return !closed && program.isAlive();
    }

    long id() {
        return program.pid();
    }

    /** All of its memory is free again right after this. */
    @Override
    public void close() {
        closed = true;
        program.destroyForcibly();
    }
}
