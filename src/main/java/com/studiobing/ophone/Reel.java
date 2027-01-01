package com.studiobing.ophone;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A video of the phone: an ordinary QuickTime file with a JPEG for every picture and sound that isn't packed at all. That's larger than other videos,
 * but any picture of it can be read at once, which is what looking for a place in it and cutting it need, and it takes nothing that the game doesn't
 * bring along. Computers can play the files as they are.
 */
final class Reel implements AutoCloseable {
    /** How many samples of sound a second has, for each ear. */
    static final int RATE = 44_100;
    /** Before every picture, so that what was filmed before a crash can still be found. */
    private static final int MARK = 0x6F506846, HEAD = 16;
    /** What one that isn't finished is called. */
    static final String PART = ".part";

    final int width, height;
    /** When each picture comes, in milliseconds. */
    private final int[] times;
    private final int[] sizes;
    private final long[] places;
    /** How long it is, in milliseconds. */
    final int length;
    private final long[] sounds;
    private final int[] counts;
    /** How many samples of sound there are, or 0. */
    final long samples;
    private final FileChannel file;

    private Reel(FileChannel file, Index index) {
        this.file = file;
        width = index.width;
        height = index.height;
        times = index.times;
        sizes = index.sizes;
        places = index.places;
        length = index.length;
        sounds = index.sounds;
        counts = index.counts;
        long all = 0;
        for (int count : counts) all += count;
        samples = all;
    }

    static Reel open(Path path) throws IOException {
        FileChannel file = FileChannel.open(path, StandardOpenOption.READ);
        try {
            return new Reel(file, Index.read(file));
        } catch (IOException | RuntimeException e) {
            file.close();
            throw e instanceof IOException io ? io : new IOException("Not a video of the phone", e);
        }
    }

    // ---------------------------------------------------------------- looking at it

    /** Where everything is in the file, for the page that turns it into an .mp4. */
    String index() {
        com.google.gson.JsonObject all = new com.google.gson.JsonObject();
        com.google.gson.Gson gson = new com.google.gson.Gson();
        all.addProperty("width", width);
        all.addProperty("height", height);
        all.addProperty("length", length);
        all.add("times", gson.toJsonTree(times));
        all.add("sizes", gson.toJsonTree(sizes));
        all.add("places", gson.toJsonTree(places));
        all.add("sounds", gson.toJsonTree(sounds));
        all.add("counts", gson.toJsonTree(counts));
        return all.toString();
    }

    int count() {
        return times.length;
    }

    double seconds() {
        return length / 1000.0;
    }

    int time(int frame) {
        return times[frame];
    }

    /** Which picture is there at some time. */
    int at(double seconds) {
        int found = Arrays.binarySearch(times, (int) Math.round(seconds * 1000));
        return Within.of(found >= 0 ? found : -found - 2, 0, times.length - 1);
    }

    /** One picture, still packed. From any thread. */
    byte[] frame(int at) throws IOException {
        ByteBuffer data = ByteBuffer.allocate(sizes[at]);
        fill(file, data, places[at]);
        return data.array();
    }

    /** Sound from a place on, both ears after one another. Where there's none it's silent. */
    void sound(long from, short[] to, int count) throws IOException {
        Arrays.fill(to, 0, count * 2, (short) 0);
        long start = 0;
        for (int i = 0; i < counts.length && start < from + count; i++) {
            long first = Math.max(from, start), last = Math.min(from + count, start + counts[i]);
            if (last > first) {
                ByteBuffer data = ByteBuffer.allocate((int) (last - first) * 4).order(ByteOrder.LITTLE_ENDIAN);
                fill(file, data, sounds[i] + (first - start) * 4);
                data.flip();
                data.asShortBuffer().get(to, (int) (first - from) * 2, (int) (last - first) * 2);
            }
            start += counts[i];
        }
    }

    private static void fill(FileChannel file, ByteBuffer to, long from) throws IOException {
        while (to.hasRemaining()) {
            int read = file.read(to, from);
            if (read < 0) throw new EOFException("A video ends too early");
            from += read;
        }
    }

    @Override
    public void close() {
        try {
            file.close();
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't close a video", e);
        }
    }

    // ---------------------------------------------------------------- the list at its end of what's where

    private static final class Index {
        int width, height, length;
        int[] times = {}, sizes = {}, counts = {};
        long[] places = {}, sounds = {};

        static Index read(FileChannel file) throws IOException {
            long at = 0, all = file.size();
            while (at + 8 <= all) {
                ByteBuffer head = ByteBuffer.allocate(16);
                while (head.hasRemaining() && at + head.position() < all) if (file.read(head, at + head.position()) < 0) break;
                long size = head.getInt(0) & 0xFFFFFFFFL;
                String kind = name(head, 4);
                if (size == 1) size = head.getLong(8);
                if (kind.equals("moov")) {
                    if (size > 1 << 28 || at + size > all) throw new IOException("Something's wrong with the end of a video");
                    ByteBuffer data = ByteBuffer.allocate((int) size - 8);
                    fill(file, data, at + 8);
                    Index index = new Index();
                    index.parse(data.flip());
                    if (index.times.length == 0) throw new IOException("There are no pictures of the phone in it");
                    return index;
                }
                if (size < 8) break;
                at += size;
            }
            throw new IOException("Not a video of the phone");
        }

        private static String name(ByteBuffer data, int at) {
            return new String(new byte[]{data.get(at), data.get(at + 1), data.get(at + 2), data.get(at + 3)}, java.nio.charset.StandardCharsets.ISO_8859_1);
        }

        private String media = "";
        private int scale = 1000;
        private int[][] pace = {}, chunks = {};
        private int[] many = {};
        private long[] offsets = {};
        private int same;

        /** Goes through the boxes in boxes. */
        private void parse(ByteBuffer in) throws IOException {
            while (in.remaining() >= 8) {
                int from = in.position(), size = in.getInt(from);
                String kind = name(in, from + 4);
                if (size < 8 || size > in.remaining()) return;
                ByteBuffer box = in.slice(from + 8, size - 8);
                switch (kind) {
                    case "trak" -> {
                        parse(box);
                        track();
                    }
                    case "mdia", "minf", "stbl" -> parse(box);
                    case "mvhd" -> length = (int) ((box.getInt(16) & 0xFFFFFFFFL) * 1000 / Math.max(1, box.getInt(12)));
                    case "mdhd" -> scale = Math.max(1, box.getInt(12));
                    case "stsd" -> {
                        media = name(box, 12);
                        if (media.equals("jpeg")) {
                            width = box.getShort(40);
                            height = box.getShort(42);
                        }
                    }
                    case "stts" -> pace = table(box, 4, 2);
                    case "stsc" -> chunks = table(box, 4, 3);
                    case "stsz" -> {
                        same = box.getInt(4);
                        many = new int[box.getInt(8)];
                        if (same == 0) for (int i = 0; i < many.length; i++) many[i] = box.getInt(12 + i * 4);
                    }
                    case "stco", "co64" -> {
                        offsets = new long[box.getInt(4)];
                        for (int i = 0; i < offsets.length; i++) offsets[i] = kind.equals("co64") ? box.getLong(8 + i * 8) : box.getInt(8 + i * 4) & 0xFFFFFFFFL;
                    }
                    default -> {
                    }
                }
                in.position(from + size);
            }
        }

        private static int[][] table(ByteBuffer box, int at, int wide) {
            int[][] rows = new int[box.getInt(at)][wide];
            for (int i = 0; i < rows.length; i++) for (int j = 0; j < wide; j++) rows[i][j] = box.getInt(at + 4 + (i * wide + j) * 4);
            return rows;
        }

        /** Now everything about one of the two is known. */
        private void track() {
            if (media.equals("jpeg")) {
                sizes = many;
                times = new int[many.length];
                long time = 0;
                int at = 0;
                for (int[] row : pace) {
                    for (int i = 0; i < row[0] && at < times.length; i++) {
                        times[at++] = (int) (time * 1000 / scale);
                        time += row[1];
                    }
                }
                places = new long[many.length];
                each((frame, place) -> places[frame] = place);
            } else if (media.equals("sowt") && scale == RATE) {
                sounds = offsets;
                counts = new int[offsets.length];
                for (int i = 0; i < counts.length; i++) counts[i] = in(i);
            }
        }

        private int in(int chunk) {
            int count = 0;
            for (int[] row : chunks) if (row[0] <= chunk + 1) count = row[1];
            return count;
        }

        private interface Each {
            void at(int frame, long place);
        }

        private void each(Each what) {
            int frame = 0;
            for (int i = 0; i < offsets.length; i++) {
                long place = offsets[i];
                for (int j = in(i); j > 0 && frame < many.length; j--) {
                    what.at(frame, place);
                    place += same == 0 ? many[frame] : same;
                    frame++;
                }
            }
        }
    }

    // ---------------------------------------------------------------- making one

    /** Writes one picture after the other, then the sound, and then the list of all of it. */
    static final class Writer implements AutoCloseable {
        private static final int CHUNK = RATE / 2;
        private final Path path, part;
        private final FileChannel file;
        private final int width, height;
        private long at;
        private final long inside;
        private int count, chunks;
        private int[] times = new int[1024], sizes = new int[1024], counts = new int[64];
        private long[] places = new long[1024], sounds = new long[64];
        private boolean done;

        Writer(Path path, int width, int height) throws IOException {
            this.path = path;
            this.width = width;
            this.height = height;
            Files.createDirectories(path.toAbsolutePath().getParent());
            part = path.resolveSibling(path.getFileName() + PART);
            file = FileChannel.open(part, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            Box start = new Box();
            start.open("ftyp").text("qt  ").number(0x20050300).text("qt  ").close();
            // How long this is gets filled in at the end.
            start.number(1).text("mdat").large(0);
            write(start.done());
            inside = at;
        }

        private void write(ByteBuffer data) throws IOException {
            while (data.hasRemaining()) at += file.write(data);
        }

        /** @param time in milliseconds since it started */
        void frame(byte[] picture, int time) throws IOException {
            if (count == times.length) {
                times = Arrays.copyOf(times, count * 2);
                sizes = Arrays.copyOf(sizes, count * 2);
                places = Arrays.copyOf(places, count * 2);
            }
            // Two at the same time would leave one of them without any.
            if (count > 0) time = Math.max(time, times[count - 1] + 1);
            write(ByteBuffer.allocate(HEAD).putInt(MARK).putInt(time).putInt(picture.length).putShort((short) width).putShort((short) height).flip());
            times[count] = time;
            sizes[count] = picture.length;
            places[count++] = at;
            write(ByteBuffer.wrap(picture));
        }

        int frames() {
            return count;
        }

        /** Leaves out every second picture and shows the others twice as fast, for a time-lapse that has become too long. */
        void thin() {
            count = (count + 1) / 2;
            for (int i = 0; i < count; i++) {
                times[i] = times[i * 2] / 2;
                sizes[i] = sizes[i * 2];
                places[i] = places[i * 2];
            }
        }

        /** After the last picture. Both ears after one another. */
        void sound(short[] samples, int count) throws IOException {
            for (int from = 0; from < count; from += CHUNK) {
                int some = Math.min(CHUNK, count - from);
                if (chunks == sounds.length) {
                    sounds = Arrays.copyOf(sounds, chunks * 2);
                    counts = Arrays.copyOf(counts, chunks * 2);
                }
                ByteBuffer data = ByteBuffer.allocate(some * 4).order(ByteOrder.LITTLE_ENDIAN);
                data.asShortBuffer().put(samples, from * 2, some * 2);
                sounds[chunks] = at;
                counts[chunks++] = some;
                write(data);
            }
        }

        /** @param length how long all of it is, in milliseconds */
        void finish(int length) throws IOException {
            if (count == 0) throw new IOException("Nothing was filmed");
            length = Math.max(length, times[count - 1] + 1);
            long end = at;
            write(list(length));
            ByteBuffer size = ByteBuffer.allocate(8).putLong(end - inside + 16).flip();
            file.write(size, inside - 8);
            file.close();
            done = true;
            Files.move(part, path, StandardCopyOption.REPLACE_EXISTING);
        }

        /** Without having been finished, nothing's left of it. */
        @Override
        public void close() throws IOException {
            if (done) return;
            file.close();
            Files.deleteIfExists(part);
        }

        private ByteBuffer list(int length) {
            // Counted from 1904, like Macs did.
            int now = (int) (System.currentTimeMillis() / 1000 + 2_082_844_800L);
            long all = 0;
            for (int i = 0; i < chunks; i++) all += counts[i];
            Box box = new Box();
            box.open("moov");
            box.open("mvhd").number(0).number(now).number(now).number(1000).number(length).number(0x10000).small(0x100).small(0).number(0).number(0);
            box.square().number(0).number(0).number(0).number(0).number(0).number(0).number(3).close();

            box.open("trak");
            box.open("tkhd").number(15).number(now).number(now).number(1).number(0).number(length).number(0).number(0).small(0).small(0).small(0).small(0).square().number(width << 16).number(height << 16).close();
            box.open("mdia");
            box.open("mdhd").number(0).number(now).number(now).number(1000).number(length).number(0).close();
            box.handler("mhlr", "vide").open("minf");
            box.open("vmhd").number(1).number(0).number(0).close().handler("dhlr", "alis").source();
            box.open("stbl");
            box.open("stsd").number(0).number(1).open("jpeg").number(0).small(0).small(1).small(0).small(0).number(0).number(0).number(512).small(width).small(height).number(72 << 16).number(72 << 16).number(0).small(1)
                .bytes(new byte[32]).small(24).small(-1).close().close();
            List<int[]> pace = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int step = (i + 1 < count ? times[i + 1] : length) - times[i];
                if (!pace.isEmpty() && pace.getLast()[1] == step) pace.getLast()[0]++;
                else pace.add(new int[]{1, step});
            }
            box.open("stts").number(0).number(pace.size());
            for (int[] one : pace) box.number(one[0]).number(one[1]);
            box.close();
            box.open("stsc").number(0).number(1).number(1).number(1).number(1).close();
            box.open("stsz").number(0).number(0).number(count);
            for (int i = 0; i < count; i++) box.number(sizes[i]);
            box.close();
            box.open("co64").number(0).number(count);
            for (int i = 0; i < count; i++) box.large(places[i]);
            box.close().close().close().close().close();

            if (all > 0) {
                box.open("trak");
                box.open("tkhd").number(15).number(now).number(now).number(2).number(0).number((int) (all * 1000 / RATE)).number(0).number(0).small(0).small(0).small(0x100).small(0).square().number(0).number(0).close();
                box.open("mdia");
                box.open("mdhd").number(0).number(now).number(now).number(RATE).number((int) all).number(0).close();
                box.handler("mhlr", "soun").open("minf");
                box.open("smhd").number(0).number(0).close().handler("dhlr", "alis").source();
                box.open("stbl");
                box.open("stsd").number(0).number(1).open("sowt").number(0).small(0).small(1).small(0).small(0).number(0).small(2).small(16).small(0).small(0).number(RATE << 16).close().close();
                box.open("stts").number(0).number(1).number((int) all).number(1).close();
                List<int[]> parts = new ArrayList<>();
                for (int i = 0; i < chunks; i++) if (parts.isEmpty() || parts.getLast()[1] != counts[i]) parts.add(new int[]{i + 1, counts[i]});
                box.open("stsc").number(0).number(parts.size());
                for (int[] one : parts) box.number(one[0]).number(one[1]).number(1);
                box.close();
                box.open("stsz").number(0).number(4).number((int) all).close();
                box.open("co64").number(0).number(chunks);
                for (int i = 0; i < chunks; i++) box.large(sounds[i]);
                box.close().close().close().close().close();
            }
            return box.close().done();
        }
    }

    /**
     * Makes a whole one of what was still being filmed when the game stopped. Its sound is lost, as that's only made at the end.
     *
     * @return where it is now, or null if there was nothing in it
     */
    static @org.jspecify.annotations.Nullable Path mend(Path part) throws IOException {
        String name = part.getFileName().toString();
        Path to = part.resolveSibling(name.substring(0, name.length() - PART.length())), from = part.resolveSibling(name + ".old");
        Files.move(part, from, StandardCopyOption.REPLACE_EXISTING);
        Writer writer = null;
        try (FileChannel in = FileChannel.open(from, StandardOpenOption.READ)) {
            // After the two boxes at the start.
            long at = 36;
            int last = 0;
            ByteBuffer head = ByteBuffer.allocate(HEAD);
            while (at + HEAD < in.size()) {
                fill(in, head.clear(), at);
                int size = head.getInt(8);
                if (head.getInt(0) != MARK || size <= 0 || at + HEAD + size > in.size()) break;
                if (writer == null) writer = new Writer(to, head.getShort(12), head.getShort(14));
                ByteBuffer picture = ByteBuffer.allocate(size);
                fill(in, picture, at + HEAD);
                writer.frame(picture.array(), last = head.getInt(4));
                at += HEAD + size;
            }
            if (writer == null) return null;
            writer.finish(last + 33);
            return to;
        } finally {
            if (writer != null) writer.close();
            Files.deleteIfExists(from);
        }
    }

    /** Puts boxes into boxes, each with its size in front. */
    private static final class Box {
        private ByteBuffer data = ByteBuffer.allocate(1 << 14);
        private final int[] open = new int[16];
        private int deep;

        private Box room(int more) {
            if (data.remaining() < more) data = ByteBuffer.allocate(Math.max(data.capacity() * 2, data.position() + more)).put(data.flip());
            return this;
        }

        Box open(String name) {
            room(8);
            open[deep++] = data.position();
            data.putInt(0);
            return text(name);
        }

        Box close() {
            int from = open[--deep];
            data.putInt(from, data.position() - from);
            return this;
        }

        Box number(int value) {
            room(4).data.putInt(value);
            return this;
        }

        Box small(int value) {
            room(2).data.putShort((short) value);
            return this;
        }

        Box large(long value) {
            room(8).data.putLong(value);
            return this;
        }

        Box bytes(byte[] value) {
            room(value.length).data.put(value);
            return this;
        }

        Box text(String value) {
            return bytes(value.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        }

        /** Not turned, and as large as it is. */
        Box square() {
            for (int i = 0; i < 9; i++) number(i == 8 ? 0x40000000 : i % 4 == 0 ? 0x10000 : 0);
            return this;
        }

        Box handler(String kind, String what) {
            return open("hdlr").number(0).text(kind).text(what).number(0).number(0).number(0).bytes(new byte[]{0}).close();
        }

        /** Everything's in this same file. */
        Box source() {
            return open("dinf").open("dref").number(0).number(1).open("alis").number(1).close().close().close();
        }

        ByteBuffer done() {
            return data.flip();
        }
    }
}
