package com.studiobing.ophone;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Photos and videos to somebody on the same server, if the server has oPhone too: piece by piece, slow enough that nobody's game notices. The other phone
 * says when it has all of it. Only used on the game's own thread, except for getting the pieces ready.
 */
final class Handoff {
    private static final int PIECE = Relay.Pass.LARGEST - 100, EACH = 4, PATIENCE = 20 * 30, AT_ONCE = 3, MOST = 16 << 20, LOOK = 12_000;
    private static final int TYPES = 0, START = 1, PART = 2, DONE = 3, WORDS = 4, SPEAKS = 5;

    /** How it gets to the other phone. */
    interface Wire {
        boolean reaches(String player);

        void send(String player, byte[] what);
    }

    interface Ear {
        void types(String player);

        /** All of something is here. */
        void got(String player, String id, Media.Shot shot, byte[] what);

        /** Something from here is there, or never will be. */
        void over(String player, String id, boolean fine);

        /** A line from the other phone that's no message, with a very small picture or none. */
        default void words(String player, String text, byte[] look) {
        }
    }

    private static final class Going {
        final String to, id;
        final byte[] what;
        final Media.Shot shot;
        final byte[] look;
        int at = -1, waited;

        Going(String to, String id, byte[] what, Media.Shot shot, byte[] look) {
            this.to = to;
            this.id = id;
            this.what = what;
            this.shot = shot;
            this.look = look;
        }
    }

    private static final class Coming {
        String from = "", id = "";
        Media.Shot shot = new Media.Shot();
        /** Only takes the room of what's already here, whatever the other phone says. */
        final ByteArrayOutputStream what = new ByteArrayOutputStream();
        int size, waited;
    }

    private final Wire wire;
    private final Ear ear;
    private final Deque<Going> going = new ArrayDeque<>();
    private final Map<String, Coming> coming = new HashMap<>();
    private int ticks;

    Handoff(Wire wire, Ear ear) {
        this.wire = wire;
        this.ear = ear;
    }

    boolean reaches(String player) {
        return wire.reaches(player);
    }

    void send(String to, String id, byte[] what, Media.Shot shot, byte[] look) {
        if (what.length > MOST) ear.over(to, id, false);
        else going.add(new Going(to, id, what, shot, look));
    }

    void types(String to) {
        if (wire.reaches(to)) wire.send(to, new byte[]{TYPES});
    }

    void tell(String to, String text, byte[] look) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(all)) {
            out.writeByte(WORDS);
            out.writeUTF(text);
            out.write(look, 0, look.length > LOOK ? 0 : look.length);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        if (wire.reaches(to)) wire.send(to, all.toByteArray());
    }

    /** How much of what somebody sends is here, from 0 to 1. */
    float coming(String from) {
        for (Coming one : coming.values()) if (one.from.equals(from)) return one.what.size() / (float) one.size;
        return 0;
    }

    /** From 0 to 1, or -1 if it isn't on its way. */
    float part(String id) {
        for (Going one : going) if (one.id.equals(id)) return Math.max(0, one.at) / (float) one.what.length;
        return -1;
    }

    /** Everything stays where it is after leaving the server. */
    void clear() {
        for (Going one : going) ear.over(one.to, one.id, false);
        going.clear();
        coming.clear();
    }

    void tick() {
        coming.values().removeIf(one -> one.waited++ > PATIENCE);
        for (Going one : going.toArray(new Going[0])) {
            boolean gone = !wire.reaches(one.to);
            if (!gone && (one.at < one.what.length || one.waited++ < PATIENCE)) continue;
            going.remove(one);
            ear.over(one.to, one.id, false);
        }
        if (++ticks % EACH != 0) return;
        for (Going one : going) if (one.at < one.what.length) {
            next(one);
            return;
        }
    }

    private void next(Going one) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(all)) {
            if (one.at < 0 && one.shot.speech != null) {
                // Phones from before don't know this start, so they don't answer, and nobody thinks that it has got there.
                out.writeByte(SPEAKS);
                out.writeUTF(one.id);
                out.writeByte(one.shot.speech.ordinal());
                out.writeInt(one.shot.seconds);
                out.writeInt(one.what.length);
                out.writeInt(one.look.length);
                out.write(one.look);
                one.at = 0;
            } else if (one.at < 0) {
                out.writeByte(START);
                out.writeUTF(one.id);
                out.writeBoolean(one.shot.video);
                out.writeInt(one.shot.wide);
                out.writeInt(one.shot.high);
                out.writeInt(one.shot.seconds);
                out.writeInt(one.what.length);
                out.writeInt(one.look.length);
                out.write(one.look);
                one.at = 0;
            } else {
                int length = Math.min(PIECE, one.what.length - one.at);
                out.writeByte(PART);
                out.writeUTF(one.id);
                out.writeInt(one.at);
                out.write(one.what, one.at, length);
                one.at += length;
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        wire.send(one.to, all.toByteArray());
    }

    /** From another phone, which could send anything. */
    void hear(String from, byte[] what) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(what))) {
            int kind = in.readUnsignedByte();
            if (kind == TYPES) {
                ear.types(from);
                return;
            }
            if (kind == WORDS) {
                String text = in.readUTF();
                if (text.length() <= Relay.LONGEST && in.available() <= LOOK) ear.words(from, text, in.readAllBytes());
                return;
            }
            String id = in.readUTF(), key = from + " " + id;
            if (!id.matches("[0-9a-f]{32}")) return;
            switch (kind) {
                case START -> start(from, id, in);
                case SPEAKS -> speaks(from, id, in);
                case PART -> {
                    Coming one = coming.get(key);
                    if (one == null || in.readInt() != one.what.size()) return;
                    one.what.writeBytes(in.readAllBytes());
                    one.waited = 0;
                    if (one.what.size() < one.size) return;
                    coming.remove(key);
                    if (one.what.size() > one.size) return;
                    answer(from, id);
                    ear.got(from, id, one.shot, one.what.toByteArray());
                }
                case DONE -> {
                    for (Going one : going.toArray(new Going[0])) if (one.to.equals(from) && one.id.equals(id) && one.at >= one.what.length) {
                        going.remove(one);
                        ear.over(from, id, true);
                    }
                }
                default -> {
                }
            }
        } catch (IOException ignored) {
            // Nothing a phone would send.
        }
    }

    private void start(String from, String id, DataInputStream in) throws IOException {
        Coming one = new Coming();
        one.from = from;
        one.id = id;
        one.shot.video = in.readBoolean();
        one.shot.wide = in.readInt();
        one.shot.high = in.readInt();
        one.shot.seconds = in.readInt();
        if (one.shot.wide < 1 || one.shot.high < 1 || one.shot.wide > 8192 || one.shot.high > 8192) return;
        begin(one, MOST, in);
    }

    private void speaks(String from, String id, DataInputStream in) throws IOException {
        int kind = in.readUnsignedByte();
        if (kind >= Media.Speech.values().length) return;
        Coming one = new Coming();
        one.from = from;
        one.id = id;
        one.shot.speech = Media.Speech.values()[kind];
        one.shot.wide = one.shot.high = 1;
        one.shot.seconds = in.readInt();
        if (one.shot.seconds <= one.shot.speech.longest + 1) begin(one, Packed.most(one.shot.speech.longest), in);
    }

    /** @param most how large it may be */
    private void begin(Coming one, int most, DataInputStream in) throws IOException {
        String from = one.from, id = one.id;
        int size = in.readInt(), look = in.readInt();
        if (size < 1 || size > most || look < 0 || look > LOOK || one.shot.seconds < 0) return;
        if (coming.values().stream().filter(other -> other.from.equals(from)).count() >= AT_ONCE || coming.size() >= 4 * AT_ONCE) return;
        one.shot.look = java.util.Base64.getEncoder().encodeToString(in.readNBytes(look));
        one.size = size;
        coming.put(from + " " + id, one);
    }

    private void answer(String to, String id) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(all)) {
            out.writeByte(DONE);
            out.writeUTF(id);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        wire.send(to, all.toByteArray());
    }
}
