package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Everything in the Freeform app, the same in every world. Each board is a file of its own, so a large drawing is only written when it has changed, and
 * one broken file never takes the others along. What's on a board is never changed but replaced, so a step back is just the list from before.
 */
final class Boards {
    enum Kind {NOTE, SHAPE, TEXT, PHOTO, INK}

    /** How far from the middle something can be, how large, how many there are, and how long words can get. */
    static final float FAR = 20_000, LARGEST = 2000, LEAST = 3;
    static final int MOST = 400, STROKES = 2500, WORDS = 600, NAME = 40, BOARDS = 200;
    private static final int STEPS = 80;

    static final class Item {
        String id = fresh();
        Kind kind;
        /** Where it is, and how large. For a line it's where that starts, and how far away it ends, which can be less than 0. */
        float x, y, wide, high;
        /** What a note, a shape or a line is made of, or what a text is written in. 0 is black on white paper and white on black paper. */
        int color;
        @Nullable Form form;
        String text = "";
        /** How large its letters are. */
        float size = 0.5F;
        boolean bold;
        /** The name of its file. */
        @Nullable String photo;
        List<Ink> ink = new ArrayList<>();
        /** How wide a drawing was when it was drawn, as it can be made larger. */
        float across;

        private transient float @Nullable [] outline;
        private transient int @Nullable [] fill;
        private transient @Nullable Words words;

        private Item() {
            kind = Kind.NOTE;
        }

        Item(Kind kind, float x, float y, float wide, float high) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.wide = wide;
            this.high = high;
        }

        /** To change something about it, before it's put in the place of this one. */
        Item copy() {
            Item copy = new Item(kind, x, y, wide, high);
            copy.id = id;
            copy.color = color;
            copy.form = form;
            copy.text = text;
            copy.size = size;
            copy.bold = bold;
            copy.photo = photo;
            copy.ink = ink;
            copy.across = across;
            return copy;
        }

        boolean line() {
            return kind == Kind.SHAPE && form != null && form.line();
        }

        /** Whether something can be written on it. */
        boolean writes() {
            return kind == Kind.NOTE || kind == Kind.TEXT || kind == Kind.SHAPE && !line();
        }

        float left() {
            return Math.min(x, x + wide);
        }

        float top() {
            return Math.min(y, y + high);
        }

        float right() {
            return Math.max(x, x + wide);
        }

        float bottom() {
            return Math.max(y, y + high);
        }

        /** How much larger a drawing is than it was drawn. */
        float grown() {
            return across <= 0 ? 1 : wide / across;
        }

        float[] outline() {
            if (outline == null) outline = (form == null ? Form.SQUARE : form).outline(wide, high);
            return outline;
        }

        int[] fill() {
            if (fill == null) fill = Form.fill(outline());
            return fill;
        }

        Words words() {
            if (words == null) words = Words.of(this);
            return words;
        }

        /** Whether that place on the board is on it. @param near how far next to it still counts */
        boolean has(float atX, float atY, float near) {
            if (line()) return Ink.far(atX, atY, x, y, x + wide, y + high) <= near + 0.8F;
            if (atX < left() - near || atX > right() + near || atY < top() - near || atY > bottom() + near) return false;
            if (kind == Kind.INK) {
                float grown = grown();
                for (Ink one : ink) if (one.touches((atX - x) / grown, (atY - y) / grown, near / grown)) return true;
                return false;
            }
            if (kind != Kind.SHAPE) return true;
            // On its inside, by how often a line to the right crosses its edge, or close to that.
            float[] at = outline();
            boolean in = false;
            for (int i = 0, j = at.length - 2; i < at.length; j = i, i += 2) {
                float x1 = x + at[i], y1 = y + at[i + 1], x2 = x + at[j], y2 = y + at[j + 1];
                if (Ink.far(atX, atY, x1, y1, x2, y2) <= near) return true;
                if (y1 > atY != y2 > atY && atX < (x2 - x1) * (atY - y1) / (y2 - y1) + x1) in = !in;
            }
            return in;
        }

        /** Whether it can be on a board at all, after it was read from a file or came from somebody else. */
        private boolean fine() {
            if (kind == null || id == null || !id.matches("[0-9a-f]{4,16}")) return false;
            for (float one : new float[]{x, y, wide, high, size, across}) if (!Float.isFinite(one)) return false;
            if (Math.abs(x) > FAR || Math.abs(y) > FAR || Math.abs(wide) > LARGEST || Math.abs(high) > LARGEST) return false;
            if (kind == Kind.SHAPE && form == null) return false;
            if (!line() && (wide < 0.1F || high < 0.1F)) return false;
            text = text == null ? "" : text.length() > WORDS ? text.substring(0, WORDS) : text;
            size = Within.of(size, 0.2F, 4);
            if (kind == Kind.PHOTO && (photo == null || !photo.matches("[0-9a-f]{12}\\.jpg"))) return false;
            if (kind == Kind.INK) {
                if (ink == null) return false;
                ink = new ArrayList<>(ink);
                ink.removeIf(one -> one == null || !one.fine());
                if (ink.isEmpty() || across <= 0) return false;
            } else ink = new ArrayList<>();
            return true;
        }
    }

    static final class Board {
        String id = fresh();
        String name = "";
        long changed = System.currentTimeMillis();
        boolean favorite, plain;
        /** The place at the top left of the glass, and how large everything is. */
        float x, y, zoom = 1;
        /** How wide the glass was then, or 0. */
        int glass;
        private List<Item> items = List.of();
        private transient final Deque<List<Item>> before = new ArrayDeque<>(), after = new ArrayDeque<>();
        /** Goes up with everything that happens, for pictures of it. */
        transient int version;
        private transient boolean unsaved, looked;

        List<Item> items() {
            return items;
        }

        String title() {
            return name.isBlank() ? Canvas.say("freeform.untitled") : name;
        }

        @Nullable Item find(@Nullable String id) {
            for (Item item : items) if (item.id.equals(id)) return item;
            return null;
        }

        // ---------------------------------------------------------------- changing it

        /** Whatever happens next is one step that can be taken back. */
        void step() {
            before.push(items);
            if (before.size() > STEPS) before.removeLast();
            after.clear();
        }

        private void set(List<Item> items) {
            this.items = List.copyOf(items);
            changed = System.currentTimeMillis();
            version++;
            unsaved = true;
        }

        /** It's looked at in another place now. That alone is only saved once nobody's looking at it anymore. */
        void look() {
            looked = true;
        }

        void rest() {
            unsaved |= looked;
            looked = false;
        }

        void name(String name) {
            this.name = name.length() > NAME ? name.substring(0, NAME) : name;
            unsaved = true;
        }

        void favorite(boolean favorite) {
            this.favorite = favorite;
            unsaved = true;
        }

        /** Whether there are no dots on it. */
        void plain(boolean plain) {
            this.plain = plain;
            unsaved = true;
        }

        boolean full() {
            return items.size() >= MOST;
        }

        /** On top of everything else. @return false if there's no room for more */
        boolean add(Item item) {
            if (full() || !item.fine() || strokes() + item.ink.size() > STROKES) return false;
            List<Item> next = new ArrayList<>(items);
            next.add(item);
            set(next);
            return true;
        }

        /** In the place of the one with the same id. */
        void put(Item item) {
            if (!item.fine()) return;
            List<Item> next = new ArrayList<>(items);
            next.replaceAll(one -> one.id.equals(item.id) ? item : one);
            set(next);
        }

        void remove(String id) {
            List<Item> next = new ArrayList<>(items);
            if (next.removeIf(one -> one.id.equals(id))) set(next);
        }

        /** Above or below everything else. */
        void lay(Item item, boolean above) {
            List<Item> next = new ArrayList<>(items);
            if (!next.remove(item)) return;
            next.add(above ? next.size() : 0, item);
            set(next);
        }

        boolean undoes() {
            return !before.isEmpty();
        }

        boolean redoes() {
            return !after.isEmpty();
        }

        void undo() {
            if (before.isEmpty()) return;
            after.push(items);
            set(before.pop());
        }

        void redo() {
            if (after.isEmpty()) return;
            before.push(items);
            set(after.pop());
        }

        /** Forgets the last step if nothing came of it. */
        void settle() {
            if (!before.isEmpty() && before.peek().equals(items)) before.pop();
        }

        /** How many lines there are in all drawings. */
        int strokes() {
            int all = 0;
            for (Item item : items) all += item.ink.size();
            return all;
        }

        /** Around everything: left, top, right and bottom, or null if there's nothing. */
        float @Nullable [] bounds() {
            if (items.isEmpty()) return null;
            float[] all = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (Item item : items) {
                all[0] = Math.min(all[0], item.left());
                all[1] = Math.min(all[1], item.top());
                all[2] = Math.max(all[2], item.right());
                all[3] = Math.max(all[3], item.bottom());
            }
            return all;
        }

        /** Takes out whatever can't be, as the file may be from another version or changed by hand. */
        private void mend() {
            if (name == null) name = "";
            name = name.length() > NAME ? name.substring(0, NAME) : name;
            if (!Float.isFinite(x) || !Float.isFinite(y) || Math.abs(x) > FAR || Math.abs(y) > FAR) x = y = 0;
            zoom = Float.isFinite(zoom) ? Within.of(zoom, 0.1F, 4) : 1;
            glass = Within.of(glass, 0, 1000);
            List<Item> good = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            int strokes = 0;
            if (items != null) for (Item item : items) {
                if (item == null || good.size() >= MOST || !item.fine() || !seen.add(item.id)) continue;
                strokes += item.ink.size();
                // An eraser makes two lines out of one, so there can be more than anybody could draw.
                if (strokes <= 4 * STROKES) good.add(item);
            }
            items = List.copyOf(good);
        }
    }

    private static final Random RANDOM = new Random();

    static String fresh() {
        return String.format(Locale.ROOT, "%012x", RANDOM.nextLong() & 0xFFFFFFFFFFFFL);
    }

    private final Path folder;
    private @Nullable List<Board> all;

    /** Nothing's read before somebody wants to see it. */
    Boards(Path folder) {
        this.folder = folder;
    }

    /** Where the pictures on boards are, which stay there when they're deleted in Photos. */
    Path photo(String name) {
        return folder.resolve("photos").resolve(name);
    }

    private List<Board> all() {
        if (all != null) return all;
        all = new ArrayList<>();
        boolean broken = false;
        if (Files.isDirectory(folder)) try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                broken |= name.endsWith(".broken");
                if (!name.matches("[0-9a-f]{12}\\.json")) continue;
                Board board = Kept.read(file, Board.class);
                broken |= board == null;
                if (board == null) continue;
                board.id = name.substring(0, 12);
                board.mend();
                all.add(board);
            }
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't look for boards", e);
            broken = true;
        }
        // The broken ones could still be mended by hand, and then their pictures have to be there.
        if (!broken) sweep();
        return all;
    }

    /** Pictures that aren't on any board anymore. A step back can only bring them back before the game ends, so they stay until the next time. */
    private void sweep() {
        Path photos = folder.resolve("photos");
        if (all == null || !Files.isDirectory(photos)) return;
        Set<String> used = new HashSet<>();
        for (Board board : all) for (Item item : board.items) if (item.photo != null) used.add(item.photo);
        try (Stream<Path> files = Files.list(photos)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (name.matches("[0-9a-f]{12}\\.jpg") && !used.contains(name)) Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't clean up the pictures of boards", e);
        }
    }

    /** The favorites first, and then by when they were changed. */
    List<Board> shown(String words) {
        String wanted = words.strip().toLowerCase(Locale.ROOT);
        return all().stream().filter(board -> wanted.isEmpty() || board.title().toLowerCase(Locale.ROOT).contains(wanted)
            || board.items.stream().anyMatch(item -> item.text.toLowerCase(Locale.ROOT).contains(wanted)))
            .sorted(Comparator.comparing((Board board) -> !board.favorite).thenComparing(board -> -board.changed)).toList();
    }

    boolean full() {
        return all().size() >= BOARDS;
    }

    Board add() {
        Board board = new Board();
        all().add(board);
        return board;
    }

    Board duplicate(Board from, String name) {
        Board board = add();
        board.name(name);
        board.plain = from.plain;
        board.x = from.x;
        board.y = from.y;
        board.zoom = from.zoom;
        board.glass = from.glass;
        board.set(from.items);
        return board;
    }

    void delete(Board board) {
        all().remove(board);
        try {
            Files.deleteIfExists(folder.resolve(board.id + ".json"));
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't delete a board", e);
        }
    }

    /** Whether it's worth a file: something's on it, or somebody gave it a name. */
    static boolean empty(Board board) {
        return board.items.isEmpty() && board.name.isBlank() && board.before.isEmpty();
    }

    /** When something was written the last time, and how long that took in milliseconds. */
    private long wrote, took;

    void save() {
        if (all == null) return;
        long now = Util.getMeasuringTimeMs();
        for (Board board : all) {
            if (!board.unsaved || empty(board)) continue;
            board.unsaved = false;
            Kept.write(folder.resolve(board.id + ".json"), board);
            wrote = Util.getMeasuringTimeMs();
            took = wrote - now;
        }
    }

    /** From time to time, in case the game stops. The larger the drawing, the longer that can wait, so nobody notices it. */
    void tick() {
        if (Util.getMeasuringTimeMs() - wrote >= 500 * took) save();
    }
}
