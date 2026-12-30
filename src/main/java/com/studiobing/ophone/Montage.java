package com.studiobing.ophone;

import com.google.gson.Gson;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A video that's put together from others: which parts of them, one after the other, with words and songs over it. It's only a list, so the videos
 * themselves never change, and everything can be taken back.
 */
final class Montage {
    /** How long a photo stays when it's added, and the shortest anything can be, in seconds. */
    static final double STILL = 3, SHORTEST = 0.1;
    /** How long two pieces are on top of each other when one turns into the next. */
    static final double CHANGE = 0.5;

    enum Shape {
        TALL(640, 1136, "9:16"), PHOTO(720, 960, "3:4"), SQUARE(800, 800, "1:1"), WIDE(1136, 640, "16:9");

        final int width, height;
        final String title;

        Shape(int width, int height, String title) {
            this.width = width;
            this.height = height;
            this.title = title;
        }

        float shape() {
            return (float) width / height;
        }
    }

    /** How one piece turns into the next. */
    enum Change { NONE, FADE, SLIDE, ZOOM, BLACK }

    /** Part of a video, or a photo for a while. */
    static final class Piece {
        String file = "";
        /** Which part of it, in seconds. For a photo it's just how long. */
        double from, to = STILL;
        /** How long the whole video is, or 0 for a photo. */
        double whole;
        float speed = 1, volume = 1;
        boolean reversed;
        /** Fills the picture, or all of it can be seen. */
        boolean fills = true;
        Grade grade = new Grade();
        /** On the way to the next one. */
        Change change = Change.NONE;
        /** How close it is at its end, and which place of the picture is in the middle then, from 0 to 1. */
        float zoom = 1, atX = 0.5F, atY = 0.5F;
        /** The same for its start, or 0 if it doesn't get any closer on the way. */
        float first, firstX = 0.5F, firstY = 0.5F;

        boolean still() {
            return whole == 0;
        }

        double seconds() {
            return (to - from) / speed;
        }

        /** Which second of the video is there after so many seconds of the piece. */
        double source(double after) {
            double at = reversed ? to - after * speed : from + after * speed;
            return Math.clamp(at, 0, Math.max(0, whole));
        }

        Piece copy() {
            Piece copy = new Piece();
            copy.file = file;
            copy.from = from;
            copy.to = to;
            copy.whole = whole;
            copy.speed = speed;
            copy.volume = volume;
            copy.reversed = reversed;
            copy.fills = fills;
            copy.grade = grade.copy();
            copy.change = change;
            copy.zoom = zoom;
            copy.atX = atX;
            copy.atY = atY;
            copy.first = first;
            copy.firstX = firstX;
            copy.firstY = firstY;
            return copy;
        }

        /**
         * How close it is, and what's in the middle, after some part of it. On the way from one to the other it goes straight for that place, and always
         * looks equally fast.
         */
        float[] look(float part) {
            if (first <= 0) return new float[]{zoom, atX, atY};
            float now = (float) (first * Math.pow(zoom / first, Math.clamp(part, 0, 1)));
            float way = Math.abs(1 / first - 1 / zoom) < 1e-5F ? part : (1 / first - 1 / now) / (1 / first - 1 / zoom);
            return new float[]{now, firstX + (atX - firstX) * way, firstY + (atY - firstY) * way};
        }

        /** It's cut in two after some part of it, and this is the start or the rest. */
        void cut(float part, boolean rest) {
            if (first <= 0) return;
            float[] there = look(part);
            if (rest) {
                first = there[0];
                firstX = there[1];
                firstY = there[2];
            } else {
                zoom = there[0];
                atX = there[1];
                atY = there[2];
            }
        }

        private boolean mended() {
            if (file == null || !Double.isFinite(from) || !Double.isFinite(to) || !Double.isFinite(whole) || !(to - from >= SHORTEST / 2)) return false;
            speed = Float.isFinite(speed) ? Math.clamp(speed, 0.25F, 4) : 1;
            volume = Float.isFinite(volume) ? Math.clamp(volume, 0, 2) : 1;
            grade = grade == null ? new Grade() : grade.mended();
            if (change == null) change = Change.NONE;
            zoom = closer(zoom);
            first = first == 0 ? 0 : closer(first);
            atX = place(atX);
            atY = place(atY);
            firstX = place(firstX);
            firstY = place(firstY);
            return true;
        }
    }

    /** The closest anything can be. */
    static final float CLOSEST = 8;

    private static float closer(float zoom) {
        return Float.isFinite(zoom) ? Math.clamp(zoom, 1, CLOSEST) : 1;
    }

    private static float place(float at) {
        return Float.isFinite(at) ? Math.clamp(at, 0, 1) : 0.5F;
    }

    /** Something that lies over the pieces for a while. */
    abstract static class Over {
        double from, to;

        double seconds() {
            return to - from;
        }

        boolean at(double second) {
            return second >= from && second < to;
        }
    }

    static final class Words extends Over {
        String text = "";
        /** One of {@link Projector#FONTS}. */
        int font;
        int color = Canvas.WHITE;
        boolean box;
        /** Where its middle is, from 0 to 1, and how large it is. */
        float x = 0.5F, y = 0.5F, size = 1;

        Words copy() {
            Words copy = new Words();
            copy.text = text;
            copy.font = font;
            copy.color = color;
            copy.box = box;
            copy.x = x;
            copy.y = y;
            copy.size = size;
            copy.from = from;
            copy.to = to;
            return copy;
        }
    }

    /** A song from the phone's music, or what a video sounds like. */
    static final class Song extends Over {
        String path = "", title = "";
        /** Whether it's one of the phone's videos. */
        boolean video;
        /** Where in the song it starts, and how long all of that is. */
        double start, whole;
        float volume = 0.7F;

        Song copy() {
            Song copy = new Song();
            copy.path = path;
            copy.title = title;
            copy.video = video;
            copy.start = start;
            copy.whole = whole;
            copy.volume = volume;
            copy.from = from;
            copy.to = to;
            return copy;
        }
    }

    String id = "", name = "";
    long changed;
    Shape shape = Shape.TALL;
    List<Piece> pieces = new ArrayList<>();
    List<Words> words = new ArrayList<>();
    List<Song> songs = new ArrayList<>();

    double seconds() {
        double all = 0;
        for (Piece piece : pieces) all += piece.seconds();
        return all;
    }

    /** Where a piece starts. */
    double start(int piece) {
        double at = 0;
        for (int i = 0; i < piece && i < pieces.size(); i++) at += pieces.get(i).seconds();
        return at;
    }

    /** Which piece is there, or -1 for none. */
    int piece(double second) {
        double at = 0;
        for (int i = 0; i < pieces.size(); i++) {
            at += pieces.get(i).seconds();
            if (second < at) return i;
        }
        return pieces.size() - 1;
    }

    /** How long the change after a piece takes, as short pieces have no room for a long one. */
    double change(int piece) {
        if (piece < 0 || piece >= pieces.size() - 1 || pieces.get(piece).change == Change.NONE) return 0;
        return Math.min(CHANGE, Math.min(pieces.get(piece).seconds(), pieces.get(piece + 1).seconds()) * 0.8);
    }

    /** Words belong to what's below them, so those after some second go along when it moves. */
    void shift(double after, double by) {
        if (Math.abs(by) < 1e-6) return;
        for (Words one : words) {
            if (one.from < after - 0.01) continue;
            double far = Math.max(by, -one.from);
            one.from += far;
            one.to += far;
        }
    }

    Montage copy() {
        Montage copy = new Montage();
        copy.id = id;
        copy.name = name;
        copy.changed = changed;
        copy.take(this);
        return copy;
    }

    /** Whether they'd look and sound the same. */
    boolean same(Montage other) {
        Gson gson = new Gson();
        return shape == other.shape && gson.toJson(pieces).equals(gson.toJson(other.pieces)) && gson.toJson(words).equals(gson.toJson(other.words)) && gson.toJson(songs).equals(gson.toJson(other.songs));
    }

    /** Becomes what the other one is, but stays the same project. */
    void take(Montage other) {
        shape = other.shape;
        pieces = new ArrayList<>(other.pieces.stream().map(Piece::copy).toList());
        words = new ArrayList<>(other.words.stream().map(Words::copy).toList());
        songs = new ArrayList<>(other.songs.stream().map(Song::copy).toList());
    }

    /** Whatever was in the file, it can be used after this. */
    Montage mended(String id) {
        this.id = id;
        if (name == null) name = "";
        if (shape == null) shape = Shape.TALL;
        pieces = pieces == null ? new ArrayList<>() : new ArrayList<>(pieces);
        words = words == null ? new ArrayList<>() : new ArrayList<>(words);
        songs = songs == null ? new ArrayList<>() : new ArrayList<>(songs);
        pieces.removeIf(piece -> piece == null || !piece.mended());
        words.removeIf(one -> one == null || one.text == null || bad(one));
        songs.removeIf(one -> one == null || one.path == null || one.title == null || bad(one));
        return this;
    }

    private static boolean bad(Over over) {
        return !Double.isFinite(over.from) || !Double.isFinite(over.to) || over.to <= over.from;
    }

    @Nullable String cover() {
        return pieces.stream().map(piece -> piece.file).filter(Objects::nonNull).findFirst().orElse(null);
    }
}
