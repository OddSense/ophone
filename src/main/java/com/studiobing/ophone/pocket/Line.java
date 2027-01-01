package com.studiobing.ophone.pocket;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * What the two games tell each other, over a connection that never leaves this computer. Each has one thread that writes and one that reads, so neither
 * game ever waits for the other one.
 */
final class Line implements AutoCloseable {
    /** Everything there is to say. The second game only sends the first three. */
    enum Word {
        /** The secret, as the very first thing. */
        HELLO,
        PICTURE,
        /** What's on it: see {@link Second.Now}. */
        NOW,
        /** One of its pictures is on the phone, so there can be another one. */
        TAKEN,
        SIZE, MOUSE, MOVE, BUTTON, WHEEL, KEY, LETTER, VOLUME, THERE, LEAVE;

        static final Word[] ALL = values();
    }

    interface Listener {
        /** @param values what comes with it */
        void hear(Word word, double[] values);

        /** Somewhere to put a picture of that many bytes. */
        ByteBuffer room(int bytes);

        void picture(ByteBuffer pixels, int width, int height);

        /** The other game is gone. */
        void gone();
    }

    private record Out(ByteBuffer head, ByteBuffer pixels, Runnable after) {
    }

    private static final int MOST = 32 * 1024 * 1024, VALUES = 16;
    private final SocketChannel to;
    private final Listener listener;
    private final LinkedBlockingQueue<Out> out = new LinkedBlockingQueue<>();
    private volatile boolean closed;

    Line(SocketChannel to, Listener listener, String name) {
        this.to = to;
        this.listener = listener;
        thread(name + " reads", this::read);
        thread(name + " writes", this::write);
    }

    private static void thread(String name, Runnable what) {
        Thread thread = new Thread(what, name);
        thread.setDaemon(true);
        thread.start();
    }

    private static ByteBuffer head(Word word, int length, int more) {
        return ByteBuffer.allocateDirect(8 + more).order(ByteOrder.nativeOrder()).putInt(word.ordinal()).putInt(length);
    }

    void send(Word word, double... values) {
        if (closed) return;
        ByteBuffer head = head(word, values.length * 8, values.length * 8);
        for (double value : values) head.putDouble(value);
        out.add(new Out(head.flip(), null, null));
    }

    /** @param after once it's sent, and also if that didn't work */
    void send(ByteBuffer pixels, int width, int height, Runnable after) {
        if (closed) {
            after.run();
            return;
        }
        out.add(new Out(head(Word.PICTURE, 8 + pixels.remaining(), 8).putInt(width).putInt(height).flip(), pixels, after));
    }

    private void write() {
        try {
            while (true) {
                Out next = out.take();
                if (next.head == null) break;
                try {
                    if (closed) continue;
                    ByteBuffer[] all = next.pixels == null ? new ByteBuffer[]{next.head} : new ByteBuffer[]{next.head, next.pixels};
                    while (all[all.length - 1].hasRemaining()) to.write(all);
                } finally {
                    if (next.after != null) next.after.run();
                }
            }
        } catch (IOException | InterruptedException e) {
            // It's gone, which the other thread tells.
        }
        shut();
    }

    private boolean fill(ByteBuffer room) throws IOException {
        while (room.hasRemaining()) if (to.read(room) < 0) return false;
        room.flip();
        return true;
    }

    private void read() {
        ByteBuffer head = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder()), small = ByteBuffer.allocateDirect(VALUES * 8).order(ByteOrder.nativeOrder());
        try {
            while (fill(head.clear())) {
                int word = head.getInt(), length = head.getInt();
                if (word < 0 || word >= Word.ALL.length || length < 0 || length > (word == Word.PICTURE.ordinal() ? MOST : VALUES * 8)) break;
                if (word == Word.PICTURE.ordinal()) {
                    if (length < 8 || !fill(small.clear().limit(8))) break;
                    int width = small.getInt(), height = small.getInt();
                    if (width <= 0 || height <= 0 || (long) width * height * 4 != length - 8) break;
                    ByteBuffer pixels = listener.room(length - 8);
                    if (!fill(pixels.clear().limit(length - 8))) break;
                    listener.picture(pixels, width, height);
                    continue;
                }
                if (!fill(small.clear().limit(length))) break;
                double[] values = new double[length / 8];
                for (int i = 0; i < values.length; i++) values[i] = small.getDouble();
                listener.hear(Word.ALL[word], values);
            }
        } catch (IOException e) {
            // Gone, just like after a proper end.
        }
        shut();
        listener.gone();
    }

    private void shut() {
        closed = true;
        try {
            to.close();
        } catch (IOException e) {
            // It's of no use anymore anyway.
        }
        for (Out left; (left = out.poll()) != null; ) if (left.after != null) left.after.run();
    }

    /** Whatever has been said before still arrives. */
    @Override
    public void close() {
        out.add(new Out(null, null, null));
    }
}
