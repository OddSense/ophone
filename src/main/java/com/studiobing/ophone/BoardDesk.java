package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One board that's open, with everything to put on it. The finger moves the paper, or whatever it takes, and with a pen it draws. All of the board is one
 * picture that's only made again when something on it has changed. Lines on their way, frames and the caret are drawn on top of that.
 */
final class BoardDesk {
    private enum Does {
        NOTHING,
        /** Down, but it hasn't gone anywhere yet. */
        WAITS, PAPER, MOVES, SIZES, DRAWS, ERASES, CHOOSES
    }

    /** What's open above the bar or next to something. */
    private enum Over {NONE, SHAPES, COLORS, LETTERS}

    /** The colors for notes, and for everything else. */
    static final int[] PAPERS = {0xFFFFD84F, 0xFFFFB366, 0xFFFF9DB6, 0xFFCDAEFF, 0xFF93C9FF, 0xFF82E0DB, 0xFFA3E08F, 0xFFD9D9DE};
    static final int[] INKS = {0, 0xFF8E8E93, 0xFFFF3B30, 0xFFFF9500, 0xFFFFCC00, 0xFF34C759, 0xFF30B0C7, 0xFF007AFF, 0xFF5856D6, 0xFFAF52DE, 0xFFFF2D55, 0xFFA2845E};
    private static final float[] SIZES = {0.3F, 0.4F, 0.5F, 0.65F, 0.85F, 1.1F, 1.5F, 2, 3};
    private static final float BUTTON = 9.5F, BAR = Canvas.END - 13.5F, PILL = 11, STEP = 10, SIDE = 4;
    /** How much of a stroke's neighborhood belongs to the same drawing. */
    private static final float CLOSE = 7;
    private static final int TOGETHER = 300;

    private final FreeformPage page;
    private final Phone phone;
    private final Boards boards;
    final Boards.Board board;
    private final BoardArt art;
    private final Popup popup = new Popup();
    private final Bloom forms = new Bloom(), paints = new Bloom(), fonts = new Bloom();
    private final PhotoPicker picker;
    private Draft picked;
    final PenTray pens;

    /** Whether there's a pen in the hand, and the drawings that were made since then. */
    boolean draws;
    private final Set<String> drawn = new HashSet<>(), erased = new HashSet<>();
    private @Nullable String chosen;
    private @Nullable Jotting jotting;
    private Over over = Over.NONE;

    private Does does = Does.NOTHING;
    private final Vector2f start = new Vector2f(), last = new Vector2f(), speed = new Vector2f();
    private long moved, tapped, frame;
    private final Vector2f tappedAt = new Vector2f(-99, -99);
    /** What's being moved, as it was, and which of its corners. */
    private Boards.@Nullable Item was;
    private int corner;
    private boolean stepped;
    /** Lines to show that it's in line with something else: x or y, and from where to where. */
    private final float[][] guides = new float[2][];

    /** The line that's being drawn, in the board's own pixels. */
    private float[] way = new float[256];
    private int places;

    /** Where the wheel wants to go, and what stays where it is meanwhile: a place on the glass and the same one on the board. */
    private float aim;
    private final float[] anchor = new float[4];
    private long zoomed = -9999;

    BoardDesk(FreeformPage page, Boards.Board board) {
        this.page = page;
        this.board = board;
        phone = page.phone;
        boards = phone.boards;
        pens = page.pens;
        art = new BoardArt(phone.photos, boards);
        aim = board.zoom;
        picked = new Draft(1, false);
        picker = new PhotoPicker(phone, picked);
    }

    static int tint() {
        return Canvas.isDark() ? 0xFF22C7DE : 0xFF0CAFC8;
    }

    private static boolean shift() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client.getWindow().getHandle() != 0 && client.isShiftPressed();
    }

    // ---------------------------------------------------------------- where things are

    BoardArt.View view() {
        return new BoardArt.View(board.x, board.y, board.zoom);
    }

    private void look(BoardArt.View view) {
        float zoom = Within.of(view.zoom(), 0.1F, 4), midX = view.x() + Canvas.WIDTH / 2F / view.zoom(), midY = view.y() + Canvas.HEIGHT / 2F / view.zoom();
        place(midX - Canvas.WIDTH / 2F / zoom, midY - Canvas.HEIGHT / 2F / zoom, zoom);
        aim = zoom;
    }

    private void place(float x, float y, float zoom) {
        board.x = Within.of(x, -Boards.FAR, Boards.FAR);
        board.y = Within.of(y, -Boards.FAR, Boards.FAR);
        board.zoom = zoom;
        board.glass = Canvas.WIDTH;
        board.look();
    }

    /** All of it, but not larger than it is. */
    void fit() {
        float top = Canvas.TOP - Canvas.Y + 13, bottom = Canvas.BOTTOM - BAR + 3;
        BoardArt.View all = BoardArt.View.around(BoardArt.all(board), Canvas.WIDTH, Canvas.HEIGHT - top - bottom, 5, 1);
        look(new BoardArt.View(all.x(), all.y() - top / all.zoom(), all.zoom()));
        zoomed = Util.getMeasuringTimeMs();
    }

    private void zoom(float to, float glassX, float glassY) {
        aim = Within.of(to, 0.1F, 4);
        // Exactly the right size is easy to find again.
        if (Math.abs(aim - 1) < 0.035F) aim = 1;
        BoardArt.View view = view();
        anchor[0] = glassX;
        anchor[1] = glassY;
        anchor[2] = view.boardX(glassX);
        anchor[3] = view.boardY(glassY);
        zoomed = Util.getMeasuringTimeMs();
        speed.set(0, 0);
    }

    private void glide(float seconds) {
        if (aim != board.zoom) {
            float zoom = board.zoom * (float) Math.exp(Math.log(aim / board.zoom) * (1 - Math.exp(-seconds * 18)));
            if (Math.abs(zoom / aim - 1) < 0.002F) zoom = aim;
            place(anchor[2] - (anchor[0] - Canvas.X) / zoom, anchor[3] - (anchor[1] - Canvas.Y) / zoom, zoom);
        }
        if (does == Does.NOTHING && speed.lengthSquared() > 0) {
            place(board.x - speed.x * seconds * 1000 / board.zoom, board.y - speed.y * seconds * 1000 / board.zoom, board.zoom);
            speed.mul((float) Math.exp(-seconds * 4.5));
            if (speed.length() < 0.004F) speed.set(0, 0);
        }
    }

    private float[] middle() {
        BoardArt.View view = view();
        return new float[]{view.boardX(Canvas.MIDDLE), view.boardY((Canvas.TOP + 13 + BAR) / 2)};
    }

    private Boards.@Nullable Item chosen() {
        return board.find(chosen);
    }

    private Boards.@Nullable Item under(Vector2f at) {
        BoardArt.View view = view();
        float x = view.boardX(at.x), y = view.boardY(at.y), near = 1.1F / board.zoom;
        for (int i = board.items().size() - 1; i >= 0; i--) if (board.items().get(i).has(x, y, near)) return board.items().get(i);
        return null;
    }

    // ---------------------------------------------------------------- putting things on it

    private void choose(@Nullable String id) {
        finish();
        chosen = id;
        over = Over.NONE;
    }

    /** Puts something new into the middle of what can be seen, but not exactly on top of the last one. */
    private void insert(Boards.Item item) {
        finish();
        float[] middle = middle();
        item.x = middle[0] - item.wide / 2;
        item.y = middle[1] - item.high / 2;
        for (int tries = 0; tries < 12; tries++) {
            boolean free = true;
            for (Boards.Item one : board.items()) free &= Math.abs(one.x - item.x) > 1 || Math.abs(one.y - item.y) > 1;
            if (free) break;
            item.x += 4;
            item.y += 4;
        }
        board.step();
        if (!board.add(item)) {
            board.settle();
            full();
            return;
        }
        chosen = item.id;
        over = Over.NONE;
    }

    private void full() {
        phone.island.tell(Canvas.Mark.WARNING, Canvas.YELLOW, Canvas.say("freeform.full"));
    }

    private void note() {
        Boards.Item item = new Boards.Item(Boards.Kind.NOTE, 0, 0, 26, 26);
        item.color = page.paper;
        insert(item);
        write();
    }

    private void form(Form form) {
        float[] size = form.fresh();
        Boards.Item item = new Boards.Item(Boards.Kind.SHAPE, 0, 0, size[0], size[1]);
        item.form = form;
        item.color = form.line() ? 0 : page.form;
        insert(item);
    }

    private void text() {
        Boards.Item item = new Boards.Item(Boards.Kind.TEXT, 0, 0, 40, Words.LINE * 0.65F);
        item.size = 0.65F;
        insert(item);
        write();
    }

    /** A picture that's a file of its own now. */
    void photo(String name, float shape) {
        float wide = shape > 1 ? 40 : 30;
        Boards.Item item = new Boards.Item(Boards.Kind.PHOTO, 0, 0, wide, wide / shape);
        item.photo = name;
        insert(item);
    }

    /** Whether words can go onto what's chosen. */
    private void write() {
        Boards.Item item = chosen();
        if (item == null || !item.writes()) return;
        jotting = new Jotting(item.text);
        over = Over.NONE;
        stepped = false;
    }

    /** Nothing's being written anymore. A text without words was never there. */
    void finish() {
        if (jotting == null) return;
        jotting = null;
        Boards.Item item = chosen();
        if (item != null && item.kind == Boards.Kind.TEXT && item.text.isBlank()) {
            board.remove(item.id);
            board.settle();
            chosen = null;
        }
    }

    /** All that's written in one go is one step, and so is everything that's done with one press. */
    private void change(Boards.Item item) {
        board.put(item);
    }

    private static void grow(Boards.Item item) {
        if (item.kind == Boards.Kind.TEXT) item.high = Math.max(Words.LINE * item.size, item.words().high());
    }

    private void written() {
        Boards.Item item = chosen();
        if (item == null || jotting == null) return;
        String text = jotting.real();
        if (text.equals(item.text)) return;
        if (!stepped) board.step();
        stepped = true;
        Boards.Item next = item.copy();
        next.text = text;
        grow(next);
        change(next);
    }

    private void with(java.util.function.Consumer<Boards.Item> what) {
        Boards.Item item = chosen();
        if (item == null) return;
        Boards.Item next = item.copy();
        what.accept(next);
        grow(next);
        board.step();
        change(next);
    }

    private void duplicate() {
        Boards.Item item = chosen();
        if (item == null) return;
        finish();
        Boards.Item copy = item.copy();
        copy.id = Boards.fresh();
        copy.x += 4;
        copy.y += 4;
        board.step();
        if (board.add(copy)) chosen = copy.id;
        else {
            board.settle();
            full();
        }
    }

    private void delete() {
        Boards.Item item = chosen();
        if (item == null) return;
        jotting = null;
        board.step();
        board.remove(item.id);
        choose(null);
    }

    private void lay(boolean above) {
        Boards.Item item = chosen();
        if (item == null) return;
        board.step();
        board.lay(item, above);
        board.settle();
    }

    private void undo() {
        jotting = null;
        board.undo();
    }

    private void redo() {
        jotting = null;
        board.redo();
    }

    // ---------------------------------------------------------------- the pens

    void pens(boolean out) {
        choose(null);
        draws = out;
        drawn.clear();
        pens.close();
    }

    private void draws(Vector2f at) {
        BoardArt.View view = view();
        float x = view.boardX(at.x), y = view.boardY(at.y);
        if (places > 0 && Math.hypot(x - way[2 * places - 2], y - way[2 * places - 1]) < 0.3F / board.zoom) return;
        if (2 * places + 2 > way.length) way = Arrays.copyOf(way, way.length * 2);
        way[2 * places] = x;
        way[2 * places + 1] = y;
        places++;
        if (places < Ink.MOST) return;
        // One can't be longer, so it goes on with another one.
        drawn();
        way[0] = x;
        way[1] = y;
        places = 1;
    }

    /** The line is done and goes onto the board, together with others that are close to it. */
    private void drawn() {
        if (places == 0) return;
        float[] at = Ink.thin(Arrays.copyOf(way, 2 * places), 0.05F / board.zoom);
        places = 0;
        if (board.strokes() >= Boards.STROKES) {
            full();
            return;
        }
        Ink ink = new Ink(pens.color(), pens.wide() / board.zoom, pens.tool == PenTray.Tool.MARKER, at);
        if (!ink.fine()) return;
        Boards.Item into = null;
        for (Boards.Item item : board.items()) if (drawn.contains(item.id) && item.kind == Boards.Kind.INK && item.ink.size() < TOGETHER
            && ink.left() < item.right() + CLOSE && ink.right() > item.left() - CLOSE && ink.top() < item.bottom() + CLOSE && ink.bottom() > item.top() - CLOSE) into = item;
        board.step();
        if (into != null) {
            List<Ink> all = new java.util.ArrayList<>(into.ink);
            all.add(ink.moved(-into.x, -into.y));
            change(drawing(into, all));
            return;
        }
        Boards.Item item = drawing(new Boards.Item(Boards.Kind.INK, 0, 0, 1, 1), List.of(ink));
        if (board.add(item)) drawn.add(item.id);
        else {
            board.settle();
            full();
        }
    }

    /** The frame of a drawing goes exactly around what's in it. Those that were made larger or smaller keep that. */
    private static Boards.Item drawing(Boards.Item from, List<Ink> ink) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE, grown = from.grown();
        for (Ink one : ink) {
            left = Math.min(left, one.left());
            top = Math.min(top, one.top());
            right = Math.max(right, one.right());
            bottom = Math.max(bottom, one.bottom());
        }
        // By whole steps of what's saved, so nothing gets less exact however often this happens.
        float byX = (float) Math.floor(left * Ink.FINE) / Ink.FINE, byY = (float) Math.floor(top * Ink.FINE) / Ink.FINE;
        Boards.Item item = from.copy();
        item.ink = byX == 0 && byY == 0 ? List.copyOf(ink) : ink.stream().map(one -> one.moved(-byX, -byY)).toList();
        item.x = from.x + byX * grown;
        item.y = from.y + byY * grown;
        item.across = Math.max(0.2F, right - byX);
        item.wide = item.across * grown;
        item.high = Math.max(0.2F, bottom - byY) * grown;
        return item;
    }

    private void erase(Vector2f from, Vector2f to) {
        BoardArt.View view = view();
        float radius = pens.wide() / 2 / board.zoom, far = from.distance(to);
        int steps = Math.max(1, (int) Math.ceil(far / Math.max(0.3F, pens.wide() / 4)));
        for (int i = 1; i <= steps; i++) {
            Vector2f at = new Vector2f(from).lerp(to, (float) i / steps);
            float x = view.boardX(at.x), y = view.boardY(at.y);
            for (Boards.Item item : board.items()) {
                if (item.kind != Boards.Kind.INK || !item.has(x, y, radius)) continue;
                float grown = item.grown();
                List<Ink> rest = new java.util.ArrayList<>();
                for (Ink one : item.ink) rest.addAll(one.without((x - item.x) / grown, (y - item.y) / grown, radius / grown));
                if (rest.equals(item.ink)) continue;
                if (rest.isEmpty()) board.remove(item.id);
                else {
                    Boards.Item next = item.copy();
                    next.ink = rest;
                    change(next);
                }
                erased.add(item.id);
            }
        }
    }

    private void erased() {
        for (Boards.Item item : board.items()) if (item.kind == Boards.Kind.INK && erased.contains(item.id)) {
            Boards.Item next = drawing(item, item.ink);
            if (next.x != item.x || next.y != item.y || next.wide != item.wide || next.high != item.high) change(next);
        }
        erased.clear();
        board.settle();
    }

    // ---------------------------------------------------------------- the finger

    boolean touches(Vector2f at) {
        return !popup.isOpen() && !picker.isOpen();
    }

    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        speed.set(0, 0);
        moved = Util.getMeasuringTimeMs();
        guides[0] = guides[1] = null;
        was = null;
        aim = board.zoom;
        if (draws) {
            if (pens.close()) {
                does = Does.PAPER;
                return;
            }
            // With Shift the paper can be moved without putting the pen away.
            if (pens.tool == PenTray.Tool.HAND || shift()) does = Does.PAPER;
            else if (pens.tool == PenTray.Tool.ERASER) {
                does = Does.ERASES;
                board.step();
                erase(at, at);
            } else {
                does = Does.DRAWS;
                places = 0;
                draws(at);
            }
            return;
        }
        Boards.Item item = chosen();
        if (item != null && jotting != null && item.has(view().boardX(at.x), view().boardY(at.y), 0)) {
            does = Does.CHOOSES;
            long now = Util.getMeasuringTimeMs();
            boolean twice = now - tapped < 350 && at.distance(tappedAt) < 3;
            tapped = twice ? 0 : now;
            tappedAt.set(at);
            if (twice) jotting.word(letter(item, at));
            else jotting.put(letter(item, at), shift());
            return;
        }
        corner = item == null ? -1 : corner(item, at);
        does = corner >= 0 ? Does.SIZES : Does.WAITS;
        if (corner >= 0) {
            finish();
            was = chosen();
            stepped = false;
        }
    }

    private int letter(Boards.Item item, Vector2f at) {
        return item.words().at(view().boardX(at.x) - item.x, view().boardY(at.y) - item.y);
    }

    void drag(Vector2f at) {
        long now = Util.getMeasuringTimeMs();
        if (does == Does.WAITS && at.distance(start) > 1.3F) {
            Boards.Item item = under(start);
            // Something that's larger than the glass would never let anybody get to the rest of the board.
            boolean wall = item != null && !item.id.equals(chosen) && item.wide * board.zoom > Canvas.WIDTH * 0.95F && item.high * board.zoom > Canvas.HEIGHT * 0.6F;
            if (item == null || wall) does = Does.PAPER;
            else {
                if (!item.id.equals(chosen)) choose(item.id);
                finish();
                over = Over.NONE;
                was = chosen();
                stepped = false;
                does = was == null ? Does.PAPER : Does.MOVES;
            }
        }
        switch (does) {
            case PAPER -> {
                place(board.x - (at.x - last.x) / board.zoom, board.y - (at.y - last.y) / board.zoom, board.zoom);
                if (now > moved) speed.lerp(new Vector2f(at).sub(last).div(Math.max(1, now - moved)), 0.4F);
            }
            case MOVES -> move(at);
            case SIZES -> size(at);
            case DRAWS -> draws(at);
            case ERASES -> erase(last, at);
            case CHOOSES -> {
                Boards.Item item = chosen();
                if (item != null && jotting != null && at.distance(start) > 1) jotting.put(letter(item, at), true);
            }
            default -> {
            }
        }
        if (at.distance(last) > 0) moved = now;
        last.set(at);
    }

    void up(Vector2f at) {
        Does did = does;
        does = Does.NOTHING;
        guides[0] = guides[1] = null;
        if (did != Does.PAPER || Util.getMeasuringTimeMs() - moved > 60) speed.set(0, 0);
        switch (did) {
            case DRAWS -> drawn();
            case ERASES -> erased();
            case MOVES, SIZES -> {
                if (stepped) board.settle();
            }
            case WAITS -> {
                // Gone without having pressed anything.
                if (at.x < -900) return;
                tap(start);
            }
            default -> {
            }
        }
        was = null;
    }

    private void tap(Vector2f at) {
        Boards.Item item = under(at);
        if (item == null) {
            choose(null);
            return;
        }
        if (!item.id.equals(chosen)) {
            choose(item.id);
            return;
        }
        if (over != Over.NONE) over = Over.NONE;
        else if (jotting == null && item.writes()) {
            write();
            jotting.put(letter(item, at), false);
        }
    }

    private void begin() {
        if (!stepped) board.step();
        stepped = true;
    }

    private void move(Vector2f at) {
        if (was == null) return;
        begin();
        Boards.Item next = was.copy();
        next.x = Within.of(was.x + (at.x - start.x) / board.zoom, -Boards.FAR, Boards.FAR);
        next.y = Within.of(was.y + (at.y - start.y) / board.zoom, -Boards.FAR, Boards.FAR);
        guides[0] = guides[1] = null;
        if (!shift()) {
            next.x += line(next, true);
            next.y += line(next, false);
        }
        change(next);
    }

    /** How far it still is until one of its sides or its middle is in line with something close to it. */
    private float line(Boards.Item item, boolean across) {
        BoardArt.View view = view();
        float best = 0.9F / board.zoom, by = 0, where = 0;
        Boards.Item with = null;
        for (Boards.Item one : board.items()) {
            if (one.id.equals(item.id) || view.glassX(one.right()) < Canvas.X || view.glassX(one.left()) > Canvas.RIGHT || view.glassY(one.bottom()) < Canvas.Y || view.glassY(one.top()) > Canvas.BOTTOM) continue;
            float from = across ? item.left() : item.top(), to = across ? item.right() : item.bottom(), oneFrom = across ? one.left() : one.top(), oneTo = across ? one.right() : one.bottom();
            float[] mine = {from, (from + to) / 2, to}, theirs = {oneFrom, (oneFrom + oneTo) / 2, oneTo};
            for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) {
                // Middles only go with middles.
                if (i == 1 != (k == 1) || Math.abs(theirs[k] - mine[i]) >= best) continue;
                by = theirs[k] - mine[i];
                best = Math.abs(by);
                where = theirs[k];
                with = one;
            }
        }
        if (with != null) guides[across ? 0 : 1] = across ? new float[]{where, Math.min(item.top(), with.top()), Math.max(item.bottom(), with.bottom())}
            : new float[]{where, Math.min(item.left(), with.left()), Math.max(item.right(), with.right())};
        return with == null ? 0 : by;
    }

    /** Where the frame of something can be taken, in the glass's own pixels. */
    private float[][] corners(Boards.Item item) {
        BoardArt.View view = view();
        float x1 = view.glassX(item.left()), y1 = view.glassY(item.top()), x2 = view.glassX(item.right()), y2 = view.glassY(item.bottom());
        if (item.line()) return new float[][]{{view.glassX(item.x), view.glassY(item.y)}, {view.glassX(item.x + item.wide), view.glassY(item.y + item.high)}};
        if (item.kind == Boards.Kind.TEXT) return new float[][]{{x1, (y1 + y2) / 2}, {x2, (y1 + y2) / 2}};
        return new float[][]{{x1, y1}, {x2, y1}, {x2, y2}, {x1, y2}};
    }

    private int corner(Boards.Item item, Vector2f at) {
        float[][] all = corners(item);
        float near = 3;
        int best = -1;
        for (int i = 0; i < all.length; i++) {
            float far = (float) Math.hypot(all[i][0] - at.x, all[i][1] - at.y);
            if (far >= near) continue;
            near = far;
            best = i;
        }
        return best;
    }

    private void size(Vector2f at) {
        if (was == null || at.distance(start) < 0.4F && !stepped) return;
        begin();
        float byX = (at.x - start.x) / board.zoom, byY = (at.y - start.y) / board.zoom;
        Boards.Item next = was.copy();
        if (was.line()) {
            if (corner == 0) {
                next.x += byX;
                next.y += byY;
                next.wide -= byX;
                next.high -= byY;
            } else {
                next.wide += byX;
                next.high += byY;
            }
            // Nearly straight is meant to be straight.
            if (Math.abs(next.high) < 1 / board.zoom && Math.abs(next.wide) > 4) {
                if (corner == 0) next.y += next.high;
                next.high = 0;
            }
            if (Math.abs(next.wide) < 1 / board.zoom && Math.abs(next.high) > 4) {
                if (corner == 0) next.x += next.wide;
                next.wide = 0;
            }
            if (Math.hypot(next.wide, next.high) < 1) return;
        } else if (was.kind == Boards.Kind.TEXT) {
            next.wide = Within.of(was.wide + (corner == 0 ? -byX : byX), 6 * was.size, Boards.LARGEST);
            if (corner == 0) next.x = was.x + was.wide - next.wide;
            grow(next);
        } else {
            boolean right = corner == 1 || corner == 2, low = corner >= 2;
            float wide = Math.max(Boards.LEAST, was.wide + (right ? byX : -byX)), high = Math.max(Boards.LEAST, was.high + (low ? byY : -byY));
            if (was.kind != Boards.Kind.SHAPE || shift()) {
                float grown = Math.max(wide / was.wide, high / was.high);
                grown = Within.of(grown, Boards.LEAST / Math.min(was.wide, was.high), Boards.LARGEST / Math.max(was.wide, was.high));
                wide = was.wide * grown;
                high = was.high * grown;
            }
            next.wide = Math.min(wide, Boards.LARGEST);
            next.high = Math.min(high, Boards.LARGEST);
            if (!right) next.x = was.x + was.wide - next.wide;
            if (!low) next.y = was.y + was.high - next.high;
        }
        change(next);
    }

    void wheel(Vector2f at, double down) {
        if (picker.isOpen()) picker.slide((float) down * 14);
        else if (!popup.isOpen()) zoom(aim * (float) Math.pow(1.13, -down), at.x, at.y);
    }

    void slide(float by) {
        if (picker.isOpen()) picker.slide(by);
    }

    void across(double right) {
        if (!picker.isOpen() && !popup.isOpen()) place(board.x + (float) right * 7 / board.zoom, board.y, board.zoom);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return picker.isOpen() ? picker.sheet(from, down) : null;
    }

    // ---------------------------------------------------------------- the keys

    boolean typing() {
        return jotting != null && !picker.isOpen() && !popup.isOpen();
    }

    void type(String text) {
        if (jotting == null) return;
        jotting.type(text);
        written();
    }

    boolean key(KeyInput input) {
        Boards.Item item = chosen();
        if (jotting != null) {
            if (item == null) return false;
            if (step(input)) return true;
            boolean used = jotting.key(input, item.words());
            written();
            return used;
        }
        if (step(input)) return true;
        if (item == null) return false;
        if (input.key() == GLFW.GLFW_KEY_BACKSPACE || input.key() == GLFW.GLFW_KEY_DELETE) delete();
        else if (input.hasCtrlOrCmd() && input.key() == GLFW.GLFW_KEY_D) duplicate();
        else if (input.isEnter() && item.writes()) write();
        else return false;
        return true;
    }

    /** One step back or on again, like everywhere on a computer. */
    private boolean step(KeyInput input) {
        if (!input.hasCtrlOrCmd() || input.key() != GLFW.GLFW_KEY_Z && input.key() != GLFW.GLFW_KEY_Y) return false;
        if (input.key() == GLFW.GLFW_KEY_Y || (input.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0) redo();
        else undo();
        return true;
    }

    boolean hears(String text) {
        if (picker.isOpen() || popup.isOpen() || !text.equals("+") && !text.equals("-") && !text.equals("=")) return false;
        zoom(aim * (text.equals("-") ? 0.8F : 1.25F), Canvas.MIDDLE, 85);
        return true;
    }

    /** @return whether there was something to close before the board itself */
    boolean back() {
        if (popup.close() || picker.close()) return true;
        if (over != Over.NONE) over = Over.NONE;
        else if (jotting != null) finish();
        else if (draws) {
            if (!pens.close()) pens(false);
        } else if (chosen != null) choose(null);
        else return false;
        return true;
    }

    /** The app goes away, with everything still where it is. */
    void rest() {
        if (does == Does.DRAWS) drawn();
        if (does == Does.ERASES) erased();
        does = Does.NOTHING;
        finish();
        popup.close();
        picker.close();
        pens.close();
        over = Over.NONE;
        speed.set(0, 0);
        board.rest();
    }

    // ---------------------------------------------------------------- the picture of the board

    private record Seen(int version, BoardArt.View view, boolean dark, boolean plain) {
    }

    private @Nullable Easel easel;
    private @Nullable Seen seen;
    /** How large it should be, and since when. */
    private int wished;
    private long since, made;
    /** How long it took to draw it the last time in milliseconds, or 0 if that was nothing. */
    long cost;

    /** Only what's really looked at, and never while the page is drawn for something else, like what's behind glass. */
    private void refresh() {
        int wide = Within.of(Math.round(Canvas.WIDTH * phone.scale()), 64, 2600);
        long now = Util.getMeasuringTimeMs();
        if (wide != wished) {
            wished = wide;
            since = now;
        }
        // On its way in or out, the phone has another size in every picture.
        if (easel == null || easel.width != wide && now - since > 130) {
            if (easel != null) easel.close();
            easel = new Easel(wide, Math.round((float) wide * Canvas.HEIGHT / Canvas.WIDTH));
            seen = null;
        }
        Seen next = new Seen(board.version, view(), Canvas.isDark(), board.plain);
        // A board with thousands of lines isn't drawn again for every step on the way, and until then the picture from before moves along.
        if (next.equals(seen) ? !art.waits || now - made < 80 : seen != null && now - made < rests(next.version != seen.version)) return;
        seen = next;
        long from = System.nanoTime();
        easel.draw(c -> art.draw(c, board.items(), view(), Canvas.HEIGHT, !board.plain));
        long took = (System.nanoTime() - from) / 1_000_000;
        cost = took < 5 ? 0 : took;
        made = now + took;
    }

    /** For how long the picture from before is good enough. @param changed whether something on the board is another one now */
    private long rests(boolean changed) {
        boolean takes = does == Does.MOVES || does == Does.SIZES || does == Does.ERASES, goes = does == Does.PAPER || speed.lengthSquared() > 0 || aim != board.zoom;
        return changed && !takes ? 0 : goes && cost > 25 ? 1000 : 3 * cost;
    }

    void close() {
        if (easel != null) easel.close();
        easel = null;
        seen = null;
    }

    // ---------------------------------------------------------------- drawing it

    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - frame) / 1000F, 0.1F);
        boolean real = !Canvas.bare && !phone.again;
        if (real) {
            frame = now;
            // Next to another app or unfolded, the middle stays the middle.
            if (board.glass != 0 && board.glass != Canvas.WIDTH) place(board.x + (board.glass - Canvas.WIDTH) / 2F / board.zoom, board.y, board.zoom);
            board.glass = Canvas.WIDTH;
            glide(seconds);
            refresh();
            picked();
        } else seconds = 0;
        c.back(BoardArt.paper());
        if (easel != null && easel.view() != null && seen != null) {
            BoardArt.View view = view(), then = seen.view;
            float size = view.zoom() / then.zoom();
            c.still(easel.view(), view.glassX(then.x()), view.glassY(then.y()), Canvas.WIDTH * size, Canvas.HEIGHT * size, 0, Canvas.WHITE);
        }
        if (does == Does.DRAWS && places > 0) line(c);
        Boards.Item item = draws ? null : chosen();
        if (item == null && chosen != null) {
            // Taken back, or gone in another way.
            jotting = null;
            chosen = null;
        }
        if (item != null) frame(c, item);
        if (does == Does.ERASES) c.ring(last.x, last.y, pens.wide() / 2, 0.35F, 1, Canvas.isDark() ? 0xC0FFFFFF : 0x90000000);
        guides(c);
        // The clock and the buttons can be read on anything.
        int paper = BoardArt.paper() & 0xFFFFFF;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.TOP - Canvas.Y + 6, 0, 0xE0000000 | paper, 0xA0000000 | paper, paper);
        top(c);
        if (draws) pens.draw(c, seconds);
        else bar(c);
        percent(c, now);
        if (item != null && does != Does.MOVES && does != Does.SIZES) tools(c, item);
        popup.draw(c, seconds, true);
        picker.draw(c, seconds);
    }

    /** What's on its way onto the paper. */
    private void line(Canvas c) {
        BoardArt.View view = view();
        float[] at = new float[2 * places];
        for (int i = 0; i < places; i++) {
            at[2 * i] = view.glassX(way[2 * i]);
            at[2 * i + 1] = view.glassY(way[2 * i + 1]);
        }
        BoardArt.stroke(c.paint, Ink.soften(at), pens.wide(), pens.tool == PenTray.Tool.MARKER, pens.color(), new Paint.Room(Canvas.X, Canvas.Y, Canvas.RIGHT, Canvas.BOTTOM));
    }

    private void frame(Canvas c, Boards.Item item) {
        BoardArt.View view = view();
        float x1 = view.glassX(item.left()), y1 = view.glassY(item.top()), x2 = view.glassX(item.right()), y2 = view.glassY(item.bottom());
        int tint = tint();
        if (!item.line()) {
            c.rect(x1 - 0.25F, y1 - 0.25F, x2 - x1 + 0.5F, 0.5F, tint);
            c.rect(x1 - 0.25F, y2 - 0.25F, x2 - x1 + 0.5F, 0.5F, tint);
            c.rect(x1 - 0.25F, y1, 0.5F, y2 - y1, tint);
            c.rect(x2 - 0.25F, y1, 0.5F, y2 - y1, tint);
        }
        if (jotting != null) caret(c, item, view);
        else for (float[] at : corners(item)) {
            c.disc(at[0], at[1], 1.55F, Canvas.WHITE);
            c.disc(at[0], at[1], 1.15F, tint);
        }
    }

    private void caret(Canvas c, Boards.Item item, BoardArt.View view) {
        Words words = item.words();
        float line = Words.LINE * words.size() * view.zoom(), x = view.glassX(item.x), y = view.glassY(item.y);
        if (jotting.chosen()) for (int i = 0; i < words.rows().size(); i++) {
            int from = Math.max(jotting.from(), words.rows().get(i)[0]), to = Math.min(jotting.to(), words.rows().get(i)[1]);
            if (from >= to) continue;
            String before = words.text().substring(words.rows().get(i)[0], from), these = words.text().substring(from, to);
            c.rect(x + (words.left(i) + words.letters().width(before) * words.size()) * view.zoom(), y + (words.y() + i * Words.LINE * words.size()) * view.zoom(),
                Math.max(0.8F, words.letters().width(these) * words.size() * view.zoom()), line, tint() & 0xFFFFFF | 0x50000000);
        }
        if (jotting.chosen() || Util.getMeasuringTimeMs() / 500 % 2 != 0) return;
        float[] at = words.place(jotting.caret());
        c.rect(x + at[0] * view.zoom() - 0.25F, y + at[1] * view.zoom(), 0.5F, line, item.kind == Boards.Kind.TEXT ? tint() : 0xFF0A7C8E);
    }

    private void guides(Canvas c) {
        BoardArt.View view = view();
        if (guides[0] != null) c.rect(view.glassX(guides[0][0]) - 0.12F, view.glassY(guides[0][1]) - 2, 0.25F, (guides[0][2] - guides[0][1]) * board.zoom + 4, 0xFFFFB300);
        if (guides[1] != null) c.rect(view.glassX(guides[1][1]) - 2, view.glassY(guides[1][0]) - 0.12F, (guides[1][2] - guides[1][1]) * board.zoom + 4, 0.25F, 0xFFFFB300);
    }

    // ---------------------------------------------------------------- the buttons

    /** One symbol on a longer piece of glass. */
    private static void on(Canvas c, Canvas.Mark mark, float middle, float y, float size, boolean can, Runnable action) {
        if (can && c.lit(c.spot(middle - STEP / 2, y - 1, STEP, size + 2, action))) c.disc(middle, y + size / 2, size / 2 - 0.8F, Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
        float inside = 5.6F;
        c.mark(mark, middle - inside / 2, y + (size - inside) / 2, inside, can ? Canvas.INK : Canvas.FAINT);
    }

    private void top(Canvas c) {
        float y = Canvas.TOP + 0.5F, right = Canvas.RIGHT - SIDE;
        c.glassMark(Canvas.Mark.BACK, Canvas.X + SIDE + BUTTON / 2, y + BUTTON / 2, BUTTON, page::leave);
        if (draws) {
            boolean lit = c.lit(c.spot(right - BUTTON - 1, y - 1, BUTTON + 2, BUTTON + 2, () -> pens(false)));
            c.disc(right - BUTTON / 2, y + BUTTON / 2, BUTTON / 2, lit ? Canvas.mix(tint(), Canvas.WHITE, 0.2F) : tint());
            c.mark(Canvas.Mark.CHECK, right - BUTTON / 2 - 2.7F, y + BUTTON / 2 - 2.7F, 5.4F, Canvas.WHITE);
            right -= BUTTON + 2;
        }
        int count = board.redoes() ? 4 : 3;
        float wide = count * STEP - 1;
        c.glass(right - wide, y, wide, BUTTON, BUTTON / 2, Canvas.bar(false));
        float at = right - wide + STEP / 2 - 0.5F;
        on(c, Canvas.Mark.UNDO, at, y, BUTTON, board.undoes(), this::undo);
        if (count == 4) on(c, Canvas.Mark.REDO, at += STEP, y, BUTTON, true, this::redo);
        float share = at + STEP, more = share + STEP, below = y + BUTTON + 2;
        on(c, Canvas.Mark.SHARE, share, y, BUTTON, !board.items().isEmpty(), () -> popup.open(share + 4, below, false, page.shares(board)));
        on(c, Canvas.Mark.MORE, more, y, BUTTON, true, () -> {
            finish();
            popup.open(more + 4, below, false, page.choices(board, true));
        });
    }

    private void bar(Canvas c) {
        float wide = 5 * STEP + 3, x = Canvas.MIDDLE - wide / 2, at = x + 1.5F + STEP / 2, y = BAR + PILL / 2;
        c.glass(x, BAR, wide, PILL, PILL / 2, Canvas.bar(false));
        float shapes = at + 2 * STEP;
        on(c, Canvas.Mark.PENCIL, at, BAR, PILL, true, () -> pens(true));
        press(c, at += STEP, () -> {
            over = Over.NONE;
            note();
        });
        // A note with one corner that comes off.
        c.path(new float[]{at - 2.3F, y - 2.3F, at + 2.3F, y - 2.3F, at + 2.3F, y + 0.8F, at + 0.8F, y + 2.3F, at - 2.3F, y + 2.3F}, 0.5F, true, Canvas.INK);
        c.path(new float[]{at + 0.8F, y + 2.2F, at + 0.8F, y + 0.8F, at + 2.2F, y + 0.8F}, 0.5F, false, Canvas.INK);
        press(c, at += STEP, () -> {
            boolean was = over == Over.SHAPES;
            choose(null);
            over = was ? Over.NONE : Over.SHAPES;
        });
        c.path(circle(at + 0.9F, y - 0.9F, 1.9F), 0.5F, true, Canvas.INK);
        c.path(new float[]{at - 1.3F, y - 0.9F, at - 2.7F, y - 0.9F, at - 2.7F, y + 2.7F, at + 0.9F, y + 2.7F, at + 0.9F, y + 1.3F}, 0.5F, false, Canvas.INK);
        press(c, at += STEP, this::text);
        c.path(moved(Form.ROUNDED.outline(6, 5), at - 3, y - 2.5F), 0.5F, true, Canvas.INK);
        c.boldCentered("A", at, y - 1.5F, 0.42F, Canvas.INK);
        on(c, Canvas.Mark.IMAGE, at + STEP, BAR, PILL, true, () -> {
            choose(null);
            picker.open();
        });
        if (forms.go(over == Over.SHAPES)) shapes(c, shapes);
    }

    private static void press(Canvas c, float middle, Runnable action) {
        if (c.lit(c.spot(middle - STEP / 2, BAR - 1, STEP, PILL + 2, action))) c.disc(middle, BAR + PILL / 2, PILL / 2 - 0.8F, Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
    }

    private static float[] circle(float x, float y, float radius) {
        return moved(Form.CIRCLE.outline(2 * radius, 2 * radius), x - radius, y - radius);
    }

    private static float[] moved(float[] at, float x, float y) {
        for (int i = 0; i + 1 < at.length; i += 2) {
            at[i] += x;
            at[i + 1] += y;
        }
        return at;
    }

    /** Everything that's pressed on it stays on it. */
    static void plate(Canvas c, float x, float y, float wide, float high, float round) {
        c.spot(x, y, wide, high, () -> {
        });
        for (float soft = 0.5F; soft < 3; soft += 0.6F) c.box(x - soft, y - soft + 0.6F, wide + 2 * soft, high + 2 * soft, round + soft, 0x08000000);
        c.glass(x, y, wide, high, round, Canvas.sheet());
    }

    private void shapes(Canvas c, float middle) {
        int across = 5, down = (Form.values().length + across - 1) / across;
        float one = 11, wide = across * one + 4, high = down * one + 4, x = Within.of(middle - wide / 2, Canvas.X + 3, Canvas.RIGHT - 3 - wide), y = BAR - high - 3;
        forms.draw(c, Bloom.Plate.disc(middle, BAR + PILL / 2, PILL - 1.6F), new Bloom.Plate(x, y, wide, high, 6), Canvas.sheet(), true, null, on -> shapes(on, x, y, one, across));
    }

    private void shapes(Canvas c, float x, float y, float one, int across) {
        for (Form form : Form.values()) {
            float left = x + 2 + form.ordinal() % across * one, top = y + 2 + form.ordinal() / across * one;
            if (c.lit(c.spot(left, top, one, one, () -> form(form)))) c.box(left + 0.5F, top + 0.5F, one - 1, one - 1, 3.5F, Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
            float midX = left + one / 2, midY = top + one / 2, size = 6;
            if (form.line()) {
                c.path(new float[]{midX - 2.8F, midY + 2.8F, midX + 2.8F, midY - 2.8F}, 0.7F, false, Canvas.INK);
                if (form == Form.POINTER) c.path(new float[]{midX - 0.4F, midY - 2.8F, midX + 2.8F, midY - 2.8F, midX + 2.8F, midY + 0.4F}, 0.7F, false, Canvas.INK);
                continue;
            }
            float tall = form == Form.BLOCK || form == Form.BUBBLE ? 5.2F : size;
            float[] at = moved(form.outline(size, tall), midX - size / 2, midY - tall / 2);
            c.mesh(at, Form.fill(at), Canvas.INK);
        }
    }

    /** How large everything is, for as long as that matters. */
    private void percent(Canvas c, long now) {
        if (aim == 1 && now - zoomed > 1400) return;
        String text = Math.round(board.zoom * 100) + "%";
        float high = 7, wide = Math.max(14, c.boldWidth(text) * 0.4F + 6), x = Canvas.X + SIDE, y = (draws ? PenTray.top() : BAR) - high - 3;
        // Not on top of something that's open.
        if (over == Over.SHAPES || draws && pens.isOpen()) return;
        boolean lit = c.lit(c.spot(x, y, wide, high, () -> popup.open(x, y - 2, true, List.of(new Popup.Choice(Canvas.Mark.EXPAND, "freeform.whole", () -> zoom(1, Canvas.MIDDLE, 85)),
            new Popup.Choice(Canvas.Mark.CONTRACT, "freeform.fit", this::fit)))));
        c.glass(x, y, wide, high, high / 2, Canvas.bar(lit));
        c.boldCentered(text, x + wide / 2, y + high / 2 - 1.4F, 0.4F, Canvas.INK);
    }

    /** What can be done with whatever's chosen, above it or below it. */
    private void tools(Canvas c, Boards.Item item) {
        BoardArt.View view = view();
        boolean colors = item.kind != Boards.Kind.PHOTO, letters = item.writes() && (item.kind != Boards.Kind.SHAPE || !item.text.isEmpty() || jotting != null);
        int count = 2 + (colors ? 1 : 0) + (letters ? 1 : 0);
        float high = 9, step = 9.4F, wide = count * step + 1, top = view.glassY(item.top()), bottom = view.glassY(item.bottom()), least = Canvas.TOP + 13;
        float x = Within.of(view.glassX((item.left() + item.right()) / 2) - wide / 2, Canvas.X + 3, Canvas.RIGHT - 3 - wide), y = top - high - 4.5F;
        boolean above = y >= least;
        if (!above) y = bottom + 4.5F;
        // Neither fits next to something that's larger than the glass.
        y = Within.of(y, least, BAR - high - 3);
        plate(c, x, y, wide, high, high / 2);
        float at = x + 0.5F + step / 2, middle = y + high / 2, paint = at, font = at;
        if (colors) {
            if (c.lit(c.spot(at - step / 2, y, step, high, () -> over = over == Over.COLORS ? Over.NONE : Over.COLORS))) c.disc(at, middle, high / 2 - 0.6F, Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
            disc(c, at, middle, 2.6F, item.kind == Boards.Kind.INK ? item.ink.getFirst().color : item.color, false);
            at += step;
        }
        if (letters) {
            if (c.lit(c.spot(at - step / 2, y, step, high, () -> over = over == Over.LETTERS ? Over.NONE : Over.LETTERS))) c.disc(at, middle, high / 2 - 0.6F, Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
            c.bold("Aa", at - c.boldWidth("Aa") * 0.23F, middle - 1.6F, 0.46F, Canvas.INK);
            font = at;
            at += step;
        }
        float more = at, from = y;
        for (int i = 0; i < 2; i++) {
            boolean trash = i == 1;
            if (c.lit(c.spot(at - step / 2, y, step, high, trash ? this::delete : () -> {
                over = Over.NONE;
                popup.open(more, from + high + 2, false, List.of(new Popup.Choice(Canvas.Mark.COPY, "duplicate", this::duplicate),
                    new Popup.Choice(Canvas.Mark.UP, "freeform.front", () -> lay(true)), new Popup.Choice(Canvas.Mark.DOWN, "freeform.behind", () -> lay(false))));
            }))) c.disc(at, middle, high / 2 - 0.6F, Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
            c.mark(trash ? Canvas.Mark.TRASH : Canvas.Mark.MORE, at - 2.6F, middle - 2.6F, 5.2F, trash ? Canvas.RED : Canvas.INK);
            at += step;
        }
        // What opens goes on in the same direction if there's room for two rows of colors, or it would cover what opened it.
        boolean up = above && y - 2 - 20 >= Canvas.TOP + 11;
        float next = up ? y - 2 : y + high + 2;
        if (paints.go(over == Over.COLORS)) colors(c, item, Bloom.Plate.disc(paint, middle, high - 1.2F), x + wide / 2, next, up);
        if (fonts.go(over == Over.LETTERS)) letters(c, item, Bloom.Plate.disc(font, middle, high - 1.2F), x + wide / 2, next, up);
    }

    /** One color. The one that's black or white is both. */
    static void disc(Canvas c, float x, float y, float radius, int color, boolean on) {
        if (on) c.disc(x, y, radius + 1, tint());
        if (on) c.disc(x, y, radius + 0.55F, Canvas.isDark() ? 0xFF2A2A30 : 0xFFFBFBFE);
        c.disc(x, y, radius + 0.15F, Canvas.isDark() ? 0x50FFFFFF : 0x30000000);
        c.disc(x, y, radius, BoardArt.color(color));
    }

    /** All colors next to each other, on as many rows as it takes. */
    static void palette(Canvas c, Bloom bloom, Bloom.Plate button, int[] colors, int now, float middle, float edge, boolean above, java.util.function.IntConsumer then) {
        int across = colors.length > 8 ? 6 : colors.length / 2, down = (colors.length + across - 1) / across;
        float one = 8.4F, wide = across * one + 3, high = down * one + 3, x = Within.of(middle - wide / 2, Canvas.X + 3, Canvas.RIGHT - 3 - wide);
        float y = Within.of(above ? edge - high : edge, Canvas.TOP + 11, BAR - high);
        bloom.draw(c, button, new Bloom.Plate(x, y, wide, high, 5.5F), Canvas.sheet(), true, null, on -> palette(on, colors, now, x, y, one, across, then));
    }

    private static void palette(Canvas c, int[] colors, int now, float x, float y, float one, int across, java.util.function.IntConsumer then) {
        for (int i = 0; i < colors.length; i++) {
            int color = colors[i];
            float left = x + 1.5F + i % across * one, top = y + 1.5F + i / across * one;
            boolean lit = c.lit(c.spot(left, top, one, one, () -> then.accept(color)));
            disc(c, left + one / 2, top + one / 2, lit ? 3.1F : 2.8F, color, color == now);
        }
    }

    private void colors(Canvas c, Boards.Item item, Bloom.Plate button, float middle, float edge, boolean above) {
        boolean note = item.kind == Boards.Kind.NOTE;
        palette(c, paints, button, note ? PAPERS : INKS, item.kind == Boards.Kind.INK ? item.ink.getFirst().color : item.color, middle, edge, above, color -> {
            // The next one is the same.
            if (note) page.paper = color;
            if (item.kind == Boards.Kind.SHAPE && !item.line()) page.form = color;
            with(one -> {
                one.color = color;
                if (one.kind == Boards.Kind.INK) one.ink = one.ink.stream().map(ink -> ink.colored(color)).toList();
            });
        });
    }

    private void letters(Canvas c, Boards.Item item, Bloom.Plate button, float middle, float edge, boolean above) {
        float one = 10, high = 9, wide = 3 * one + 2, x = Within.of(middle - wide / 2, Canvas.X + 3, Canvas.RIGHT - 3 - wide), y = Within.of(above ? edge - high : edge, Canvas.TOP + 11, BAR - high);
        fonts.draw(c, button, new Bloom.Plate(x, y, wide, high, high / 2), Canvas.sheet(), true, null, on -> letters(on, item, x, y, one, high));
    }

    private void letters(Canvas c, Boards.Item item, float x, float y, float one, float high) {
        for (int i = 0; i < 3; i++) {
            float at = x + 1 + one * (i + 0.5F);
            int by = i == 0 ? -1 : 1;
            boolean bold = i == 2, lit = c.lit(c.spot(at - one / 2, y, one, high, () -> with(next -> {
                if (bold) next.bold = !next.bold;
                else next.size = beside(next.size, by);
            })));
            if (lit || bold && item.bold) c.disc(at, y + high / 2, high / 2 - 0.6F, bold && item.bold ? tint() : Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
            float size = i == 0 ? 0.36F : i == 1 ? 0.6F : 0.5F;
            String text = bold ? "B" : "A";
            if (bold) c.boldCentered(text, at, y + high / 2 - 3.5F * size, size, item.bold ? Canvas.WHITE : Canvas.INK);
            else c.centered(text, at, y + high / 2 - 3.5F * size, size, Canvas.INK);
        }
    }

    private static float beside(float size, int by) {
        int at = 0;
        while (at + 1 < SIZES.length && SIZES[at] < size - 0.01F) at++;
        return SIZES[Within.of((long) at + by, 0, SIZES.length - 1)];
    }

    // ---------------------------------------------------------------- pictures from Photos

    private boolean picks;

    /** Once the sheet with all photos is on its way down, the chosen ones come onto the board. */
    private void picked() {
        if (picker.isOpen()) {
            picks = true;
            return;
        }
        if (!picks) return;
        picks = false;
        List<java.nio.file.Path> all = List.copyOf(picked.photos);
        picked.clear();
        if (!picker.dropped) for (java.nio.file.Path photo : all) page.bring(this, photo);
    }
}
