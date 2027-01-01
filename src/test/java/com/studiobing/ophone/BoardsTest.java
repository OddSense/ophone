package com.studiobing.ophone;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What's on boards: that it's still there the next time, that steps can be taken back, and that nothing in a file can do any harm. */
class BoardsTest {
    @TempDir
    Path folder;

    @BeforeAll
    static void open() throws Exception {
        Studio.open();
    }

    private static Boards.Item note(String text) {
        Boards.Item item = new Boards.Item(Boards.Kind.NOTE, 3, 4, 26, 26);
        item.color = 0xFFFFD84F;
        item.text = text;
        return item;
    }

    private static float[] line(int places, long seed) {
        Random random = new Random(seed);
        float[] at = new float[2 * places];
        float x = 10, y = 10, turn = 0;
        for (int i = 0; i < places; i++) {
            turn += (random.nextFloat() - 0.5F) * 0.7F;
            at[2 * i] = x += (float) Math.cos(turn) * 0.8F;
            at[2 * i + 1] = y += (float) Math.sin(turn) * 0.8F;
        }
        return at;
    }

    private static Boards.Item drawing(List<Ink> ink) {
        Boards.Item item = new Boards.Item(Boards.Kind.INK, 0, 0, 40, 40);
        item.across = 40;
        item.ink = ink;
        return item;
    }

    private Boards again() {
        return new Boards(folder);
    }

    @Test
    void staysThere() {
        Boards boards = again();
        assertTrue(boards.shown("").isEmpty());
        assertFalse(Files.exists(folder.resolve("photos")), "nothing's written before there's something to write");
        Boards.Board board = boards.add();
        // Nobody wants a file for something with nothing in it.
        boards.save();
        assertEquals(List.of(), files());
        board.name("Nether");
        board.step();
        board.add(note("Gold boots 👋"));
        Boards.Item arrow = new Boards.Item(Boards.Kind.SHAPE, 5, 5, -20, 12);
        arrow.form = Form.POINTER;
        board.add(arrow);
        float[] way = line(200, 1);
        board.add(drawing(List.of(new Ink(0xFFFF3B30, 1.2F, true, way))));
        board.plain(true);
        board.favorite(true);
        board.x = 12;
        board.zoom = 2;
        boards.save();
        Boards.Board read = again().shown("").getFirst();
        assertEquals("Nether", read.title());
        assertTrue(read.plain && read.favorite);
        assertEquals(2, read.zoom);
        assertEquals(3, read.items().size());
        assertEquals("Gold boots 👋", read.items().get(0).text);
        assertEquals(-20, read.items().get(1).wide);
        Ink ink = read.items().get(2).ink.getFirst();
        assertTrue(ink.marker);
        assertEquals(0xFFFF3B30, ink.color);
        assertArrayEquals(way, ink.places(), 0.011F);
        assertFalse(read.undoes(), "steps are only for as long as the game runs");
        // It's found by what it says, not only by its name.
        Boards all = again();
        assertEquals(1, all.shown("gold").size());
        assertEquals(1, all.shown("NETHER").size());
        assertEquals(0, all.shown("end").size());
        all.delete(all.shown("").getFirst());
        assertEquals(0, again().shown("").size());
    }

    private Boards.Board find(String id) {
        return again().shown("").stream().filter(board -> board.id.equals(id)).findFirst().orElse(null);
    }

    private List<String> files() {
        try (Stream<Path> all = Files.list(folder)) {
            return all.map(file -> file.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void steps() {
        Boards.Board board = new Boards.Board();
        Boards.Item note = note("one");
        board.step();
        board.add(note);
        board.step();
        Boards.Item moved = note.copy();
        moved.x = 50;
        board.put(moved);
        board.step();
        board.remove(note.id);
        assertTrue(board.items().isEmpty());
        board.undo();
        assertEquals(50, board.items().getFirst().x);
        board.undo();
        assertEquals(3, board.items().getFirst().x);
        board.redo();
        assertEquals(50, board.items().getFirst().x);
        // Doing something else is another way on, so the old one is gone.
        board.step();
        board.add(note("two"));
        assertFalse(board.redoes());
        // One that changed nothing was none.
        board.step();
        board.settle();
        board.undo();
        assertEquals(1, board.items().size());
        for (int i = 0; i < 300; i++) {
            board.step();
            Boards.Item next = board.items().getFirst().copy();
            next.x = i;
            board.put(next);
        }
        int count = 0;
        while (board.undoes()) {
            board.undo();
            count++;
        }
        assertEquals(80, count);
    }

    @Test
    void layers() {
        Boards.Board board = new Boards.Board();
        for (String one : List.of("a", "b", "c")) board.add(note(one));
        board.lay(board.items().getFirst(), true);
        assertEquals(List.of("b", "c", "a"), board.items().stream().map(item -> item.text).toList());
        board.lay(board.items().get(1), false);
        assertEquals(List.of("c", "b", "a"), board.items().stream().map(item -> item.text).toList());
    }

    @Test
    void limits() {
        Boards.Board board = new Boards.Board();
        for (int i = 0; i < Boards.MOST; i++) assertTrue(board.add(note("" + i)));
        assertFalse(board.add(note("one more")));
        assertEquals(Boards.MOST, board.items().size());
        Boards.Board other = new Boards.Board();
        Boards.Item far = note("far");
        far.x = Boards.FAR * 2;
        assertFalse(other.add(far));
        Boards.Item odd = note("odd");
        odd.wide = Float.NaN;
        assertFalse(other.add(odd));
        Boards.Item large = note("large");
        large.high = Boards.LARGEST + 1;
        assertFalse(other.add(large));
        other.name("x".repeat(200));
        assertEquals(Boards.NAME, other.title().length());
        Jotting words = new Jotting("");
        words.type("y".repeat(2000));
        assertEquals(Boards.WORDS, words.real().length());
        // No line has more places than that, whoever made it.
        assertEquals(Ink.MOST, new Ink(0, 1, false, line(5000, 2)).places().length / 2);
    }

    /** Files that are broken, from somebody else, or changed by hand. */
    @Test
    void broken() throws Exception {
        Boards boards = again();
        for (String name : List.of("Good", "Bad")) {
            Boards.Board board = boards.add();
            board.name(name);
            board.add(note(name));
        }
        boards.save();
        Boards.Board bad = boards.shown("Bad").getFirst(), good = boards.shown("Good").getFirst();
        Path file = folder.resolve(bad.id + ".json");
        String text = Files.readString(file);
        Path photo = folder.resolve("photos/abcdefabcdef.jpg");
        Files.createDirectories(photo.getParent());
        Files.write(photo, new byte[]{1, 2, 3});

        // Half of one: it's put aside, the other one is still there, and so are all pictures, as it could be mended.
        Files.writeString(file, text.substring(0, text.length() / 2));
        assertEquals(List.of("Good"), again().shown("").stream().map(Boards.Board::title).toList());
        assertTrue(Files.exists(folder.resolve(bad.id + ".json.broken")));
        assertTrue(Files.exists(photo));
        Files.delete(folder.resolve(bad.id + ".json.broken"));
        assertEquals(1, again().shown("").size());
        assertFalse(Files.exists(photo), "nothing needs it anymore");

        // Each of these is either left out or made into something that works.
        String item = "{\"id\":\"%s\",\"kind\":\"%s\",\"x\":%s,\"y\":0,\"wide\":20,\"high\":20,\"color\":0,\"text\":\"hi\",\"size\":0.5,\"across\":20%s}";
        List<String> items = List.of("null", "{}", item.formatted("aaaa0001", "NOTE", "1", ""), item.formatted("aaaa0001", "NOTE", "2", ""), item.formatted("../../x", "NOTE", "1", ""),
            item.formatted("aaaa0002", "CASTLE", "1", ""), item.formatted("aaaa0003", "NOTE", "1e30", ""), item.formatted("aaaa0004", "PHOTO", "1", ",\"photo\":\"../../../secret.jpg\""),
            item.formatted("aaaa0005", "SHAPE", "1", ",\"form\":\"NOTHING\""), item.formatted("aaaa0006", "INK", "1", ",\"ink\":[null,{\"wide\":1,\"way\":\"???\"},{\"wide\":-4,\"way\":\"AAAA\"}]"),
            item.formatted("aaaa0007", "INK", "1", ",\"ink\":[{\"color\":0,\"wide\":1,\"way\":\"" + Ink.pack(new float[]{1, 1, 5, 5}) + "\"}]"), item.formatted("aaaa0008", "NOTE", "1", ",\"size\":900"));
        Files.writeString(file, "{\"name\":null,\"x\":1e20,\"y\":3,\"zoom\":-5,\"items\":[" + String.join(",", items) + "]}");
        Boards.Board mended = find(bad.id);
        assertNotNull(mended);
        assertEquals(List.of("aaaa0001", "aaaa0007", "aaaa0008"), mended.items().stream().map(one -> one.id).toList());
        assertEquals(1, mended.items().getFirst().x);
        assertEquals(4, mended.items().getLast().size);
        assertEquals(0, mended.x);
        assertTrue(mended.zoom >= 0.1F);
        for (Boards.Item one : mended.items()) {
            one.words();
            one.has(3, 3, 1);
        }
        for (String nothing : List.of("", "null", "[]", "7", "{\"items\":7}")) {
            Files.writeString(file, nothing);
            assertNotNull(find(good.id), "after " + nothing);
            Files.deleteIfExists(folder.resolve(bad.id + ".json.broken"));
        }
    }

    @Test
    void ink() {
        float[] straight = {0, 0, 10, 0, 20, 0, 30, 0};
        Ink ink = new Ink(0, 1, false, straight);
        assertTrue(ink.touches(15, 0.4F, 0.2F));
        assertFalse(ink.touches(15, 3, 1));
        assertEquals(List.of(ink), ink.without(15, 9, 2), "the eraser was somewhere else");
        List<Ink> two = ink.without(15, 0, 3);
        assertEquals(2, two.size());
        assertEquals(12, two.get(0).right(), 1.2F);
        assertEquals(18, two.get(1).left(), 1.2F);
        assertTrue(new Ink(0, 1, false, new float[]{5, 5}).without(5, 5, 2).isEmpty());
        // Somewhere between all places there's no other one that matters.
        float[] thin = Ink.thin(straight, 0.05F);
        assertArrayEquals(new float[]{0, 0, 30, 0}, thin);
        // A corner stays one.
        float[] corner = Ink.soften(new float[]{0, 0, 10, 0, 10, 10});
        boolean there = false;
        for (int i = 0; i < corner.length; i += 2) there |= corner[i] == 10 && corner[i + 1] == 0;
        assertTrue(there);
        for (int seed = 0; seed < 20; seed++) for (float one : Ink.soften(line(300, seed))) assertTrue(Float.isFinite(one));
        assertEquals(0, Ink.unpack("not a line at all!").length);
        assertEquals(0, Ink.unpack(null).length);
        Random random = new Random(5);
        for (int i = 0; i < 300; i++) {
            byte[] bytes = new byte[random.nextInt(60)];
            random.nextBytes(bytes);
            float[] at = Ink.unpack(java.util.Base64.getEncoder().encodeToString(bytes));
            assertEquals(0, at.length % 2);
            for (float one : at) assertTrue(Math.abs(one) <= Boards.FAR);
        }
    }

    /** Every shape is filled by its triangles, all of it and nothing else. */
    @Test
    void forms() {
        for (Form form : Form.values()) {
            if (form.line()) continue;
            for (float[] size : new float[][]{{30, 30}, {60, 12}, {8, 70}}) {
                float[] at = form.outline(size[0], size[1]);
                int[] fill = Form.fill(at);
                assertEquals(at.length / 2 - 2, fill.length / 3, form + "");
                double whole = 0, parts = 0;
                for (int i = 0, j = at.length - 2; i < at.length; j = i, i += 2) whole += at[j] * at[i + 1] - at[i] * at[j + 1];
                for (int i = 0; i < fill.length; i += 3) {
                    int a = 2 * fill[i], b = 2 * fill[i + 1], c = 2 * fill[i + 2];
                    parts += Math.abs((at[b] - at[a]) * (at[c + 1] - at[a + 1]) - (at[c] - at[a]) * (at[b + 1] - at[a + 1]));
                }
                assertEquals(Math.abs(whole), parts, Math.abs(whole) * 0.001, form + " " + size[0]);
                for (int i = 0; i < at.length; i += 2) assertTrue(at[i] > -0.01F && at[i] < size[0] + 0.01F && at[i + 1] > -0.01F && at[i + 1] < size[1] + 0.01F, form + " stays in its frame");
            }
        }
    }

    /** As much as there can be on one, saved and read again. */
    @Test
    void fast() {
        Boards boards = again();
        Boards.Board board = boards.add();
        board.name("Large");
        for (int i = 0; i < 25; i++) {
            List<Ink> ink = new java.util.ArrayList<>();
            for (int k = 0; k < 100; k++) ink.add(new Ink(0, 1, false, Ink.thin(line(300, i * 100L + k), 0.05F)));
            board.add(drawing(ink));
        }
        assertEquals(Boards.STROKES, board.strokes());
        assertFalse(board.add(drawing(List.of(new Ink(0, 1, false, line(5, 1))))), "a copy of a drawing could be too much, too");
        long start = System.nanoTime();
        boards.save();
        long saved = System.nanoTime();
        Boards.Board read = again().shown("").getFirst();
        System.out.println("FREEFORM saving " + (saved - start) / 1_000_000 + " ms, reading " + (System.nanoTime() - saved) / 1_000_000 + " ms, " + folder.resolve(board.id + ".json").toFile().length() / 1024 + " KB");
        assertEquals(Boards.STROKES, read.strokes());
    }
}
