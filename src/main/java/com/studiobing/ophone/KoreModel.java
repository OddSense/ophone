package com.studiobing.ophone;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Makes the downloaded voice almost three times as fast. Its numbers are packed into bytes, so it's a small download, but one of its steps ("ConvInteger") also
 * calculates with bytes, and that takes much longer than with normal numbers. So those steps are swapped for normal ones, and the bytes are unpacked once
 * when the voice wakes up. What comes out is the same voice. The file is a list of steps in the format of ONNX, which is protobuf, and only a few of them change.
 */
final class KoreModel {
    /** Steps with more numbers than this stay, as they're quick anyway and would take a lot of memory. */
    private static final int MOST = 1_500_000;
    /** The numbers of the fields in the file. */
    private static final int GRAPH = 7, NODE = 1, NUMBERS = 5, INPUT = 1, OUTPUT = 2, NAME = 3, KIND = 4, SETTING = 5, NUMBERS_NAME = 8, NUMBERS_DATA = 9;

    /** One step: what goes in, what comes out, and its settings as they are in the file. */
    private static final class Step {
        final List<String> in = new ArrayList<>(), out = new ArrayList<>();
        final ByteArrayOutputStream settings = new ByteArrayOutputStream();
        String name = "", kind = "";
        ByteBuffer raw;
    }

    private KoreModel() {
    }

    /** Returns how many steps are quicker now. */
    static int quicken(Path from, Path to) throws IOException {
        ByteBuffer file;
        try (FileChannel in = FileChannel.open(from, StandardOpenOption.READ)) {
            // Not mapped, or Windows wouldn't let it be deleted afterward.
            file = ByteBuffer.allocate((int) in.size());
            while (file.hasRemaining() && in.read(file) >= 0) ;
            file.flip();
        }
        int start = -1, graphAt = -1, graphEnd = -1;
        for (int at = 0; at < file.limit(); ) {
            file.position(at);
            long key = number(file);
            int size = size(file, key), body = file.position();
            if (key >>> 3 == GRAPH) {
                start = at;
                graphAt = body;
                graphEnd = body + size;
            }
            at = body + size;
        }
        if (graphAt < 0) throw new IOException("there are no steps in it");
        List<Step> steps = new ArrayList<>();
        List<ByteBuffer> rest = new ArrayList<>();
        Map<String, Integer> sizes = new HashMap<>();
        for (int at = graphAt; at < graphEnd; ) {
            file.position(at);
            long key = number(file);
            int size = size(file, key), body = file.position(), end = body + size;
            if (key >>> 3 == NODE) {
                Step step = step(file.slice(body, size));
                step.raw = file.slice(at, end - at);
                steps.add(step);
            } else {
                rest.add(file.slice(at, end - at));
                if (key >>> 3 == NUMBERS) numbers(file.slice(body, size), sizes);
            }
            at = end;
        }
        ByteArrayOutputStream now = new ByteArrayOutputStream(1 << 20);
        int quicker = swap(steps, sizes, now);
        long length = now.size();
        for (ByteBuffer one : rest) length += one.limit();
        try (FileChannel channel = FileChannel.open(to, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING); OutputStream out = new BufferedOutputStream(Channels.newOutputStream(channel), 1 << 16)) {
            write(out, file.slice(0, start));
            number(out, GRAPH << 3 | 2);
            number(out, length);
            now.writeTo(out);
            for (ByteBuffer one : rest) write(out, one);
            write(out, file.slice(graphEnd, file.limit() - graphEnd));
        }
        return quicker;
    }

    /** Writes all steps, with other ones in the place of the slow ones. */
    private static int swap(List<Step> steps, Map<String, Integer> sizes, ByteArrayOutputStream to) {
        Map<String, Step> makes = new HashMap<>();
        Map<String, List<Step>> uses = new HashMap<>();
        for (Step step : steps) {
            for (String one : step.out) makes.put(one, step);
            for (String one : step.in) uses.computeIfAbsent(one, key -> new ArrayList<>()).add(step);
        }
        Set<Step> gone = new HashSet<>();
        Map<Step, List<Step>> instead = new HashMap<>();
        int count = 0;
        for (Step slow : steps) {
            if (!slow.kind.equals("ConvInteger") || slow.in.size() != 4 || sizes.getOrDefault(slow.in.get(1), Integer.MAX_VALUE) > MOST) continue;
            // Packed, calculated, turned into normal numbers, and those times the sizes that were packed away.
            Step packs = makes.get(slow.in.get(0)), turns = only(uses, slow), times = turns == null ? null : only(uses, turns);
            if (packs == null || !packs.kind.equals("DynamicQuantizeLinear") || times == null || !turns.kind.equals("Cast") || !times.kind.equals("Mul")) continue;
            Step scales = makes.get(times.in.get(times.in.get(0).equals(turns.out.getFirst()) ? 1 : 0));
            if (scales == null || !scales.kind.equals("Mul") || !scales.in.contains(packs.out.get(1))) continue;
            String scale = scales.in.get(scales.in.get(0).equals(packs.out.get(1)) ? 1 : 0), name = "quick" + count++;
            instead.put(slow, List.of(make("Cast", name + "a", List.of(slow.in.get(1)), name + "a", true), make("Cast", name + "z", List.of(slow.in.get(3)), name + "z", true),
                make("Sub", name + "s", List.of(name + "a", name + "z"), name + "s", false), make("Mul", name + "w", List.of(name + "s", scale), name + "w", false)));
            Step quick = make("Conv", name, List.of(packs.in.getFirst(), name + "w"), times.out.getFirst(), false);
            quick.settings.writeBytes(slow.settings.toByteArray());
            instead.put(times, List.of(quick));
            gone.add(turns);
            if (uses.get(scales.out.getFirst()).size() == 1) gone.add(scales);
        }
        Set<String> needed = new HashSet<>();
        for (Step step : steps) {
            if (gone.contains(step)) continue;
            for (Step one : instead.getOrDefault(step, List.of(step))) needed.addAll(one.in);
        }
        for (Step step : steps) {
            // Nothing has to be packed anymore for a step that's gone.
            if (gone.contains(step) || step.kind.equals("DynamicQuantizeLinear") && step.out.stream().noneMatch(needed::contains)) continue;
            List<Step> other = instead.get(step);
            if (other == null) {
                byte[] raw = new byte[step.raw.limit()];
                step.raw.get(0, raw);
                to.writeBytes(raw);
            } else for (Step one : other) write(one, to);
        }
        return count;
    }

    /** The one step that takes what comes out of this one. */
    private static Step only(Map<String, List<Step>> uses, Step step) {
        List<Step> all = uses.getOrDefault(step.out.getFirst(), List.of());
        return all.size() == 1 ? all.getFirst() : null;
    }

    private static Step make(String kind, String name, List<String> in, String out, boolean decimal) {
        Step step = new Step();
        step.kind = kind;
        step.name = name;
        step.in.addAll(in);
        step.out.add(out);
        // "to = 1", which means normal numbers.
        if (decimal) step.settings.writeBytes(new byte[]{SETTING << 3 | 2, 9, 1 << 3 | 2, 2, 't', 'o', 3 << 3, 1, (byte) (20 << 3), 1, 2});
        return step;
    }

    private static Step step(ByteBuffer from) {
        Step step = new Step();
        while (from.hasRemaining()) {
            int start = from.position();
            long key = number(from);
            int size = size(from, key), body = from.position();
            switch ((int) (key >>> 3)) {
                case INPUT -> step.in.add(text(from, body, size));
                case OUTPUT -> step.out.add(text(from, body, size));
                case NAME -> step.name = text(from, body, size);
                case KIND -> step.kind = text(from, body, size);
                case SETTING -> {
                    byte[] all = new byte[body + size - start];
                    from.get(start, all);
                    step.settings.writeBytes(all);
                }
                default -> {
                }
            }
            from.position(body + size);
        }
        return step;
    }

    private static void write(Step step, ByteArrayOutputStream to) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (String one : step.in) text(all, INPUT, one);
        for (String one : step.out) text(all, OUTPUT, one);
        text(all, NAME, step.name);
        text(all, KIND, step.kind);
        all.writeBytes(step.settings.toByteArray());
        try {
            number(to, NODE << 3 | 2);
            number(to, all.size());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        to.writeBytes(all.toByteArray());
    }

    private static void numbers(ByteBuffer from, Map<String, Integer> sizes) {
        String name = "";
        int length = Integer.MAX_VALUE;
        while (from.hasRemaining()) {
            long key = number(from);
            int size = size(from, key), body = from.position();
            if (key >>> 3 == NUMBERS_NAME) name = text(from, body, size);
            if (key >>> 3 == NUMBERS_DATA) length = size;
            from.position(body + size);
        }
        sizes.put(name, length);
    }

    // ---------------------------------------------------------------- how it's written

    /** How long what comes next is. Behind a number that's part of the key's kind, it's that number itself. */
    private static int size(ByteBuffer from, long key) {
        return switch ((int) (key & 7)) {
            case 0 -> {
                int at = from.position();
                number(from);
                int size = from.position() - at;
                from.position(at);
                yield size;
            }
            case 1 -> 8;
            case 2 -> Math.toIntExact(number(from));
            case 5 -> 4;
            default -> throw new IllegalArgumentException("this isn't a model");
        };
    }

    private static long number(ByteBuffer from) {
        long all = 0;
        for (int by = 0; by < 64; by += 7) {
            byte one = from.get();
            all |= (long) (one & 127) << by;
            if (one >= 0) return all;
        }
        throw new IllegalArgumentException("this isn't a model");
    }

    private static void number(OutputStream to, long number) throws IOException {
        long left = number;
        while (left > 127) {
            to.write((int) (left & 127 | 128));
            left >>>= 7;
        }
        to.write((int) left);
    }

    private static String text(ByteBuffer from, int at, int size) {
        byte[] all = new byte[size];
        from.get(at, all);
        return new String(all, StandardCharsets.UTF_8);
    }

    private static void text(ByteArrayOutputStream to, int field, String text) {
        byte[] all = text.getBytes(StandardCharsets.UTF_8);
        try {
            number(to, (long) field << 3 | 2);
            number(to, all.length);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        to.writeBytes(all);
    }

    private static void write(OutputStream to, ByteBuffer from) throws IOException {
        byte[] some = new byte[1 << 16];
        for (int at = 0; at < from.limit(); ) {
            int much = Math.min(some.length, from.limit() - at);
            from.get(at, some, 0, much);
            to.write(some, 0, much);
            at += much;
        }
    }
}
