package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A montage from its start to its end: the pictures and the sound of its pieces, and the words and songs over them. It moves under a mark that stays in
 * the middle. A finger moves it, takes the end of something, or carries something somewhere else.
 */
final class Timeline {
    static final float TOP = 101, BOTTOM = 137.5F;
    private static final float CLIPS = 107, PICTURES = 10, WAVE = 3.8F, HIGH = PICTURES + WAVE, LANES = 123.2F, ROW = 6.4F, GAP = 0.3F, HANDLE = 2.6F, SQUARE = 12.5F, STEP = SQUARE + 1.3F;
    private static final float CLOSEST = 60, FARTHEST = 1.2F;
    private static final int HOLD = 330, YELLOW = 0xFFFFD60A;
    /** The colors of songs and words, and of the sound in them. */
    private static final int SONG = 0xFF14584C, SOUND = 0xFF5FE0BD, WORDS = 0xFF7A48C8;
    /** How long a photo or words can stay, in seconds. */
    private static final double LONGEST = 120, LEAST = 0.2;

    private enum Grab { NOTHING, TIME, START, END, MOVE, CARRY }

    private final Phone phone;
    private final Cutting cutting;
    private float scale = 9;
    /** The second that's under the mark, which follows softly after a jump. */
    private double shown;
    private Grab grab = Grab.NOTHING;
    private boolean down, moved;
    private long pressed;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private double from, to, startOf, view;
    private @Nullable Object hit;
    /** For carrying: which one, where it would go, and where the others are right now. */
    private Montage.@Nullable Piece carried;
    private int slot;
    private float base;
    private final Map<Montage.Piece, Float> places = new IdentityHashMap<>();
    /** Which line each of the words and songs is on, and how many lines there are. */
    private final Map<Montage.Over, Integer> lanes = new IdentityHashMap<>();
    private int words, songs, version = -1;

    Timeline(Phone phone, Cutting cutting) {
        this.phone = phone;
        this.cutting = cutting;
    }

    private float x(double second) {
        return Canvas.MIDDLE + (float) ((second - shown) * scale);
    }

    // ---------------------------------------------------------------- the finger

    void zoom(float times) {
        scale = Math.clamp(scale * times, FARTHEST, CLOSEST);
    }

    private static boolean onClips(float y) {
        return y > CLIPS - 2 && y < CLIPS + HIGH + 1;
    }

    /** What's there: a piece, words, a song, or the number of the change between two pieces. */
    private @Nullable Object at(Vector2f place) {
        Montage montage = cutting.montage;
        if (onClips(place.y)) {
            double at = 0;
            for (int i = 0; i < montage.pieces.size(); i++) {
                Montage.Piece piece = montage.pieces.get(i);
                float left = x(at), right = x(at + piece.seconds());
                at += piece.seconds();
                if (i < montage.pieces.size() - 1 && cutting.chosen == null && Math.abs(place.x - right) < 3) return i;
                if (place.x >= left && place.x < right) return piece;
            }
            return null;
        }
        for (Map.Entry<Montage.Over, Integer> one : lanes.entrySet()) {
            float y = y(one.getValue());
            if (place.y >= y - 0.4F && place.y < y + row() && place.x >= x(one.getKey().from) && place.x < x(one.getKey().to)) return one.getKey();
        }
        return null;
    }

    /** Which end of the chosen one the finger is on. */
    private Grab end(Vector2f place) {
        Object chosen = cutting.chosen;
        float left, right;
        if (chosen instanceof Montage.Piece piece && onClips(place.y)) {
            left = x(cutting.montage.start(cutting.montage.pieces.indexOf(piece)));
            right = left + (float) piece.seconds() * scale;
        } else if (chosen instanceof Montage.Over over && lanes.containsKey(over) && Math.abs(place.y - y(lanes.get(over)) - row() / 2) < row() / 2 + 1) {
            left = x(over.from);
            right = x(over.to);
        } else return Grab.NOTHING;
        float inside = Math.min(1.6F, (right - left) / 4);
        if (place.x > right - inside && place.x < right + HANDLE + 2.4F) return Grab.END;
        return place.x < left + inside && place.x > left - HANDLE - 2.4F ? Grab.START : Grab.NOTHING;
    }

    void down(Vector2f place) {
        start.set(place);
        last.set(place);
        down = true;
        moved = false;
        pressed = Util.getMeasuringTimeMs();
        view = shown;
        grab = end(place);
        hit = at(place);
        cutting.pause();
        if (grab != Grab.NOTHING) hold(cutting.chosen);
        else if (hit instanceof Montage.Over && hit == cutting.chosen) {
            grab = Grab.MOVE;
            hold(hit);
        } else grab = Grab.TIME;
    }

    private void hold(@Nullable Object one) {
        if (one instanceof Montage.Piece piece) {
            from = piece.from;
            to = piece.to;
        } else if (one instanceof Montage.Over over) {
            from = over.from;
            to = over.to;
            startOf = over instanceof Montage.Song song ? song.start : 0;
        }
    }

    /** A finger that rests on something takes it along. */
    private void rest() {
        if (!down || moved || grab != Grab.TIME || Util.getMeasuringTimeMs() - pressed < HOLD) return;
        if (hit instanceof Montage.Over over) {
            cutting.choose(over);
            grab = Grab.MOVE;
            moved = true;
            hold(over);
        } else if (hit instanceof Montage.Piece piece && cutting.montage.pieces.size() > 1) {
            cutting.choose(null);
            grab = Grab.CARRY;
            moved = true;
            carried = piece;
            slot = cutting.montage.pieces.indexOf(piece);
            base = start.x - slot * STEP;
            places.clear();
        }
    }

    void drag(Vector2f place) {
        last.set(place);
        if (!moved && place.distance(start) < 1.2F) return;
        moved = true;
        double by = (place.x - start.x) / scale;
        switch (grab) {
            case TIME -> cutting.seek(view - by);
            case START, END -> {
                if (cutting.chosen instanceof Montage.Piece piece) trim(piece, by);
                else if (cutting.chosen instanceof Montage.Over over) trim(over, by);
            }
            case MOVE -> {
                if (cutting.chosen instanceof Montage.Over over) move(over, by);
            }
            default -> {
            }
        }
    }

    private void trim(Montage.Piece piece, double by) {
        double least = Math.min(Montage.SHORTEST * piece.speed, to - from), far = by * piece.speed;
        boolean first = grab == Grab.START;
        if (piece.still()) piece.to = Math.clamp(to + (first ? -far : far), LEAST, LONGEST);
        // Backwards, it starts with its end.
        else if (first != piece.reversed) piece.from = Math.clamp(from + (first ? far : -far), 0, to - least);
        else piece.to = Math.clamp(to + (first ? -far : far), from + least, piece.whole);
        double begins = cutting.montage.start(cutting.montage.pieces.indexOf(piece));
        if (first) {
            // What comes after it stays where it is on the glass, so the finger stays on the edge.
            shown = view - ((to - from) / piece.speed - piece.seconds());
            cutting.looks = begins;
        } else cutting.looks = begins + piece.seconds() - 0.02;
    }

    /** Close to something else, it ends or starts right there. */
    private double snap(double second) {
        double near = 1.3 / scale, best = second;
        double[] to = {0, cutting.position(), cutting.montage.seconds()};
        for (double one : to) if (Math.abs(one - second) < near) {
            near = Math.abs(one - second);
            best = one;
        }
        double at = 0;
        for (Montage.Piece piece : cutting.montage.pieces) {
            at += piece.seconds();
            if (Math.abs(at - second) >= near) continue;
            near = Math.abs(at - second);
            best = at;
        }
        return best;
    }

    private void trim(Montage.Over over, double by) {
        if (grab == Grab.START) {
            over.from = Math.clamp(snap(from + by), over instanceof Montage.Song ? Math.max(0, from - startOf) : 0, to - LEAST);
            if (over instanceof Montage.Song song) song.start = startOf + over.from - from;
        } else over.to = Math.clamp(snap(to + by), from + LEAST, over instanceof Montage.Song song ? from + Math.max(LEAST, song.whole - song.start) : from + LONGEST);
    }

    private void move(Montage.Over over, double by) {
        double long_ = to - from, first = snap(from + by), end = snap(to + by);
        // Whichever end of it is close to something.
        if (first == from + by && end != to + by) first = end - long_;
        over.from = Math.max(0, first);
        over.to = over.from + long_;
    }

    void up(Vector2f place) {
        Grab was = grab;
        boolean tapped = !moved;
        down = moved = false;
        grab = Grab.NOTHING;
        if (was == Grab.CARRY) {
            drop();
            return;
        }
        if (tapped) {
            if (was == Grab.TIME && hit instanceof Integer piece) cutting.change(piece);
            else if (was == Grab.TIME) cutting.choose(hit == cutting.chosen ? null : hit);
            return;
        }
        if (was == Grab.START || was == Grab.END) {
            if (cutting.chosen instanceof Montage.Piece piece) {
                double begins = cutting.montage.start(cutting.montage.pieces.indexOf(piece)), before = (to - from) / piece.speed;
                cutting.montage.shift(begins + before, piece.seconds() - before);
                cutting.seek(was == Grab.START ? begins : begins + piece.seconds() - 0.02);
            }
        }
        cutting.looks = -1;
        if (was != Grab.TIME) cutting.done();
    }

    private void drop() {
        Montage.Piece piece = carried;
        carried = null;
        places.clear();
        if (piece == null) return;
        List<Montage.Piece> all = cutting.montage.pieces;
        if (all.indexOf(piece) != slot) {
            all.remove(piece);
            all.add(slot, piece);
            cutting.done();
        }
        cutting.seek(cutting.montage.start(slot));
        shown = cutting.position();
    }

    /** Whether something is being changed by the finger right now. */
    boolean busy() {
        return grab != Grab.NOTHING && grab != Grab.TIME;
    }

    // ---------------------------------------------------------------- drawing

    private int rows() {
        return Math.max(1, words) + Math.max(1, songs);
    }

    private float row() {
        return Math.min(ROW, (BOTTOM - LANES) / rows());
    }

    private float y(int lane) {
        return LANES + lane * row();
    }

    /** Nothing's on top of something else, so there are as many lines as that takes. */
    private int lay(List<? extends Montage.Over> some, int first) {
        List<Double> ends = new ArrayList<>();
        for (Montage.Over one : some.stream().sorted(Comparator.comparingDouble((Montage.Over over) -> over.from)).toList()) {
            int lane = 0;
            while (lane < ends.size() && ends.get(lane) > one.from + 0.01) lane++;
            if (lane == ends.size()) ends.add(one.to);
            else ends.set(lane, one.to);
            lanes.put(one, first + lane);
        }
        return ends.size();
    }

    void draw(Canvas c, float seconds) {
        rest();
        if (grab == Grab.TIME || cutting.playing()) shown = cutting.position();
        else if (!busy()) {
            shown += (cutting.position() - shown) * Math.min(1, seconds * 16);
            if (Math.abs(shown - cutting.position()) * scale < 0.05) shown = cutting.position();
        }
        if (version != cutting.version || busy()) {
            version = cutting.version;
            lanes.clear();
            words = lay(cutting.montage.words, 0);
            songs = lay(cutting.montage.songs, Math.max(1, words));
        }
        if (grab == Grab.CARRY) {
            carry(c, seconds);
            return;
        }
        ruler(c);
        pieces(c);
        overs(c);
        c.box(Canvas.MIDDLE - 0.6F, TOP + 4, 1.2F, BOTTOM - TOP - 4, 0.6F, 0x66000000);
        c.box(Canvas.MIDDLE - 0.3F, TOP + 4, 0.6F, BOTTOM - TOP - 4, 0.3F, Canvas.WHITE);
    }

    private void ruler(Canvas c) {
        double step = 1;
        for (double one : new double[]{1, 2, 5, 10, 15, 30, 60, 120}) {
            step = one;
            if (one * scale >= 11) break;
        }
        int parts = step * scale > 34 ? 10 : step * scale > 20 ? 4 : 2;
        double end = Math.max(cutting.montage.seconds(), 1);
        for (int i = Math.max(0, (int) Math.floor((shown - 40 / scale) / step * parts)); ; i++) {
            double second = i * step / parts;
            float x = x(second);
            if (x > Canvas.RIGHT + 4 || second > end + step) break;
            if (i % parts == 0) c.centered(Grid.time(second, false), x, TOP + 1, 0.27F, 0xFF8E8E93);
            else c.disc(x, TOP + 2, 0.22F, 0xFF5A5A5F);
        }
    }

    private void pieces(Canvas c) {
        Montage montage = cutting.montage;
        double at = 0;
        for (Montage.Piece piece : montage.pieces) {
            float left = x(at) + GAP, right = x(at + piece.seconds()) - GAP;
            at += piece.seconds();
            if (right > Canvas.X && left < Canvas.RIGHT) piece(c, piece, left, Math.max(left + 0.4F, right));
        }
        at = 0;
        for (int i = 0; i < montage.pieces.size() - 1; i++) {
            at += montage.pieces.get(i).seconds();
            float x = x(at);
            if (cutting.chosen != null || x < Canvas.X - 3 || x > Canvas.RIGHT + 3) continue;
            boolean set = montage.pieces.get(i).change != Montage.Change.NONE;
            float y = CLIPS + PICTURES / 2;
            c.box(x - 2.3F, y - 2.3F, 4.6F, 4.6F, 1.3F, 0x59000000);
            c.box(x - 2, y - 2, 4, 4, 1.1F, set ? Cutting.ACCENT : Canvas.WHITE);
            int ink = set ? Canvas.WHITE : Canvas.BLACK;
            if (set) {
                c.shape(new float[]{x - 1.3F, x, x - 1.3F}, new float[]{y - 1.1F, y, y + 1.1F}, ink);
                c.shape(new float[]{x + 1.3F, x + 1.3F, x}, new float[]{y - 1.1F, y + 1.1F, y}, ink);
            } else c.box(x - 0.2F, y - 1.1F, 0.4F, 2.2F, 0.2F, ink);
        }
        if (cutting.chosen instanceof Montage.Piece piece && montage.pieces.contains(piece)) {
            float left = x(montage.start(montage.pieces.indexOf(piece))) + GAP, right = left + (float) piece.seconds() * scale - 2 * GAP;
            frame(c, left, CLIPS, right, HIGH);
            String time = String.format(java.util.Locale.ROOT, "%.1fs", piece.seconds());
            float wide = c.boldWidth(time) * 0.28F + 2, place = Math.max(left, Canvas.X) + 1;
            if (right - place > wide + 1) {
                c.box(place, CLIPS + 1, wide, 3.6F, 0.9F, 0x99000000);
                c.bold(time, place + 1, CLIPS + 1.9F, 0.28F, Canvas.WHITE);
            }
        }
    }

    private void piece(Canvas c, Montage.Piece piece, float left, float right) {
        c.box(left, CLIPS, right - left, HIGH, 1.5F, 0xFF2C2C2E);
        Path file = phone.photos.named(piece.file);
        if (file == null) return;
        c.sides(Math.max(Canvas.X, left), Math.min(Canvas.RIGHT, right));
        strip(c, piece, file, left, right);
        if (!piece.still()) {
            c.part(left, CLIPS, right - left, HIGH, 1.5F, left, CLIPS + PICTURES, right, CLIPS + HIGH, 0xFF1C2A3E);
            float[] peaks = phone.films.peaks.video(file);
            wave(c, peaks, left, right, CLIPS + PICTURES, WAVE, x -> piece.source((x - left) / scale), piece.speed, piece.volume, piece.volume == 0 ? 0xFF5A5A5F : 0xFF6FA8FF);
        }
        c.sides(Canvas.X, Canvas.RIGHT);
        // What's special about it.
        float x = Math.max(left, Canvas.X) + 1;
        String speed = piece.speed == 1 ? "" : Cutting.times(piece.speed);
        if (cutting.chosen == piece || right - x < 9) return;
        if (!speed.isEmpty()) {
            float wide = c.boldWidth(speed) * 0.26F + 1.8F;
            c.box(x, CLIPS + 1, wide, 3.3F, 0.8F, 0x99000000);
            c.bold(speed, x + 0.9F, CLIPS + 1.8F, 0.26F, Canvas.WHITE);
            x += wide + 0.7F;
        }
        if (piece.reversed) x = small(c, Canvas.Mark.REWIND, x);
        if (piece.volume == 0 && !piece.still()) x = small(c, Canvas.Mark.MUTED, x);
        if (piece.grade.filter != Grade.Filter.ORIGINAL) small(c, Canvas.Mark.FILTER, x);
    }

    private static float small(Canvas c, Canvas.Mark mark, float x) {
        c.box(x, CLIPS + 1, 3.3F, 3.3F, 0.8F, 0x99000000);
        c.mark(mark, x + 0.5F, CLIPS + 1.5F, 2.3F, Canvas.WHITE);
        return x + 4;
    }

    /** Pictures of it next to each other. They stay on their second while it's cut, and are asked for in steps, so not every zoom needs others. */
    private void strip(Canvas c, Montage.Piece piece, Path file, float left, float right) {
        var sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
        Photos.Shown first = phone.photos.small(file);
        float shape = first == null ? 0.6F : Math.clamp((float) first.width() / first.height(), 0.5F, 1.8F), cell = PICTURES * shape;
        double step = cell / scale * piece.speed, grid = Math.pow(2, Math.floor(Math.log(step) / Math.log(2)));
        double one = piece.still() ? 0 : piece.source((Math.max(left, Canvas.X) - left) / scale), other = piece.source((Math.min(right, Canvas.RIGHT) - left) / scale);
        int low = piece.still() ? (int) ((Math.max(left, Canvas.X) - left) / cell) : (int) Math.floor(Math.min(one, other) / step), high = piece.still() ? (int) ((Math.min(right, Canvas.RIGHT) - left) / cell) : (int) Math.floor(Math.max(one, other) / step);
        for (int i = low; i <= Math.min(high, low + 30); i++) {
            float x = piece.still() ? left + i * cell : left + (float) ((piece.reversed ? piece.to - (i + 1) * step : i * step - piece.from) / piece.speed) * scale;
            Photos.Shown picture = piece.still() ? first : phone.photos.frame(file, (int) Math.round(Math.floor((i + 0.4) * step / grid) * grid * 30));
            if (picture == null) picture = first;
            if (picture == null) continue;
            float wide = (float) picture.width() / picture.height() / shape, u = Math.min(1, 1 / wide) / 2, v = Math.min(1, wide) / 2;
            c.tile(PhotosPage.view(picture), sampler, Canvas.WHITE, left, CLIPS, right - left, HIGH, 1.5F, x, CLIPS, x + cell + 0.05F, CLIPS + (piece.still() ? HIGH : PICTURES), 0.5F - u, 0.5F - v, 0.5F + u, 0.5F + v);
        }
    }

    private interface Where {
        double second(float x);
    }

    private void wave(Canvas c, float[] peaks, float left, float right, float y, float high, Where where, float speed, float volume, int color) {
        float step = 0.9F, from = left + 0.6F + Math.max(0, (float) Math.ceil((Canvas.X - left) / step) * step);
        int each = Math.max(1, (int) Math.ceil(step / scale * speed * Peaks.RATE));
        for (float x = from; x < Math.min(right, Canvas.RIGHT) - 0.3F; x += step) {
            int at = (int) (where.second(x) * Peaks.RATE);
            float most = 0;
            for (int i = at; i < at + each; i++) if (i >= 0 && i < peaks.length) most = Math.max(most, peaks[i]);
            // Quiet things can still be seen, as ears hear them too.
            float tall = Math.clamp((float) Math.sqrt(most * Math.max(volume, 0.05F)), 0.06F, 1) * (high - 0.8F);
            c.rect(x, y + (high - tall) / 2, 0.5F, tall, color);
        }
    }

    private void overs(Canvas c) {
        float row = row(), high = row - 0.7F, end = x(cutting.montage.seconds());
        if (words == 0) empty(c, Canvas.Mark.LETTERS, "clips.add_text", y(0), high, end);
        if (songs == 0) empty(c, Canvas.Mark.NOTE, "clips.add_music", y(Math.max(1, words)), high, end);
        for (Montage.Words one : cutting.montage.words) {
            Integer lane = lanes.get(one);
            float left = x(one.from) + GAP, right = x(one.to) - GAP;
            if (lane == null || right < Canvas.X || left > Canvas.RIGHT) continue;
            float y = y(lane), size = Math.min(0.32F, high / 13);
            c.box(left, y, right - left, high, 1.3F, WORDS);
            c.sides(Math.max(Canvas.X, left), Math.min(Canvas.RIGHT, right - 0.6F));
            c.bold(one.text.replace('\n', ' '), Math.max(left, Canvas.X) + 1.4F, y + high / 2 - 3.5F * size, size, Canvas.WHITE);
            c.sides(Canvas.X, Canvas.RIGHT);
            if (cutting.chosen == one) frame(c, left, y, right, high);
        }
        for (Montage.Song one : cutting.montage.songs) {
            Integer lane = lanes.get(one);
            float left = x(one.from) + GAP, right = x(one.to) - GAP;
            if (lane == null || right < Canvas.X || left > Canvas.RIGHT) continue;
            float y = y(lane), size = Math.min(0.27F, high / 14);
            c.box(left, y, right - left, high, 1.3F, SONG);
            Path file = one.video ? phone.photos.named(one.path) : null;
            float[] peaks = file != null ? phone.films.peaks.video(file) : phone.films.peaks.song(one.path, phone.music.speaker::open);
            c.sides(Math.max(Canvas.X, left), Math.min(Canvas.RIGHT, right - 0.4F));
            wave(c, peaks, left, right, y, high, x -> one.start + (x - left) / scale, 1, one.volume, SOUND);
            float wide = c.boldWidth(one.title) * size + 1.6F, x = Math.max(left, Canvas.X) + 0.7F;
            c.box(x, y + high / 2 - 5.6F * size, wide, 11.2F * size, 0.8F, 0xB30B3A31);
            c.bold(one.title, x + 0.8F, y + high / 2 - 3.5F * size, size, Canvas.WHITE);
            c.sides(Canvas.X, Canvas.RIGHT);
            if (cutting.chosen == one) frame(c, left, y, right, high);
        }
    }

    /** A line with nothing on it says what could be there. */
    private void empty(Canvas c, Canvas.Mark mark, String key, float y, float high, float end) {
        float left = x(0) + GAP, right = Math.max(left + 24, end - GAP);
        if (right < Canvas.X || cutting.montage.pieces.isEmpty()) return;
        c.box(left, y, right - left, high, 1.3F, 0xFF1C1C1E);
        float x = Math.max(left, Canvas.X) + 1.6F;
        if (x + 20 > right) return;
        c.mark(mark, x, y + high / 2 - 1.7F, 3.4F, 0xFF8E8E93);
        c.text(Canvas.say(key), x + 4.4F, y + high / 2 - 3.5F * 0.32F, 0.32F, 0xFF8E8E93);
    }

    /** Which of the empty lines is there: 0 for words, 1 for songs, or -1. */
    int empty(Vector2f place) {
        if (cutting.montage.pieces.isEmpty() || place.x < x(0) || place.x > Math.max(x(0) + 24, x(cutting.montage.seconds()))) return -1;
        if (words == 0 && place.y >= y(0) && place.y < y(0) + row()) return 0;
        float y = y(Math.max(1, words));
        return songs == 0 && place.y >= y && place.y < y + row() ? 1 : -1;
    }

    /** What's chosen has an end on each side to take. */
    private void frame(Canvas c, float left, float y, float right, float high) {
        float thick = 0.6F, handle = Math.min(HANDLE, high * 0.55F);
        c.rect(left, y - thick, right - left, thick, YELLOW);
        c.rect(left, y + high, right - left, thick, YELLOW);
        end(c, left - handle, y - thick, handle, high + 2 * thick);
        end(c, right, y - thick, handle, high + 2 * thick);
    }

    private static void end(Canvas c, float x, float y, float wide, float high) {
        c.box(x, y, wide, high, wide * 0.42F, YELLOW);
        c.box(x + wide / 2 - 0.22F, y + high * 0.32F, 0.44F, high * 0.36F, 0.22F, 0xCC000000);
    }

    /** All pieces are equally large while one of them is carried around. */
    private void carry(Canvas c, float seconds) {
        List<Montage.Piece> all = cutting.montage.pieces;
        float edge = 9;
        if (last.x < Canvas.X + edge) base = Math.min(base + seconds * 45, Canvas.X + 4 + SQUARE / 2);
        if (last.x > Canvas.RIGHT - edge) base = Math.max(base - seconds * 45, Math.min(base, Canvas.RIGHT - 4 - SQUARE / 2 - (all.size() - 1) * STEP));
        slot = Math.clamp(Math.round((last.x - base) / STEP), 0, all.size() - 1);
        int at = 0;
        float y = CLIPS + HIGH / 2;
        for (Montage.Piece piece : all) {
            if (piece == carried) continue;
            if (at == slot) at++;
            float want = base + at++ * STEP, now = places.getOrDefault(piece, want);
            now = Phone.toward(now, want, seconds * 18);
            places.put(piece, now);
            square(c, piece, now, y, SQUARE);
        }
        if (carried == null) return;
        c.box(last.x - SQUARE / 2 - 1, y - SQUARE / 2 - 2, SQUARE + 2, SQUARE + 3, 2.6F, 0x73000000);
        square(c, carried, last.x, y - 1.4F, SQUARE + 1.4F);
    }

    private void square(Canvas c, Montage.Piece piece, float x, float y, float size) {
        if (x + size < Canvas.X || x - size > Canvas.RIGHT) return;
        c.box(x - size / 2, y - size / 2, size, size, 1.8F, 0xFF2C2C2E);
        Path file = phone.photos.named(piece.file);
        Photos.Shown shown = file == null ? null : piece.still() ? phone.photos.small(file) : phone.photos.frame(file, (int) Math.round(piece.from * 30));
        if (shown != null) PhotosPage.picture(c, shown, x - size / 2, y - size / 2, size, size, 1.8F);
        String time = String.format(java.util.Locale.ROOT, "%.1fs", piece.seconds());
        c.fade(x - size / 2, y + size / 2 - 5, size, 5, 1.8F, 0, 0x99000000);
        c.boldRight(time, x + size / 2 - 1, y + size / 2 - 3.2F, 0.27F, Canvas.WHITE);
    }
}
