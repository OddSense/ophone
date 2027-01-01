package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Puts one montage together: its picture above, its lines below, and at the bottom whatever can be done with the part of it that's chosen. */
final class Cutting {
    static final int ACCENT = 0xFFFF375F;

    /** What the app around it does for this. */
    interface Host {
        void leave();

        /** Lets somebody choose some of the phone's photos and videos. */
        void choose(boolean onlySound, java.util.function.Consumer<List<Path>> then);
    }

    enum Panel { SPEED, VOLUME, FILTERS, ZOOM, CHANGE, FORMAT, WORDS, SONGS, EXPORT }

    private enum Grab { NOTHING, LINES, SLIDER, TOOLS, LOOKS, WORDS, SIZE, SEEK, PICTURE, PRESS }

    private record Tool(Canvas.Mark mark, String text, boolean on, Runnable action) {
    }

    private static final float ABOVE = 27, UNDER = 91.5F, KEYS = 96.6F, PANEL = 101, TOOLS = 138.5F, TOOL = 13.6F, LEFT = Canvas.X + 11, SLIDER = 127, LOOK = 12.6F;
    private static float ROOM;

    static {
        Canvas.fit(() -> ROOM = Canvas.WIDTH - 22);
    }

    private static final int PANE = 0xFF242427, LIT = 0xFF3A3A3E, KEPT = 80;
    static final int[] COLORS = {0xFFFFFFFF, 0xFF000000, 0xFFFF453A, 0xFFFF9F0A, 0xFFFFD60A, 0xFF30D158, 0xFF64D2FF, 0xFF0A84FF, 0xFFBF5AF2, 0xFFFF375F};
    private static final float[] SPEEDS = {0.25F, 0.5F, 1, 2, 4}, LOUDNESS = {0, 1, 2}, ZOOMS = {1, 2, 4, 8};

    final Phone phone;
    final Montage montage;
    private final Montages montages;
    private final Host host;
    private final Projector projector;
    private final Timeline lines;
    private final Playhead head;
    private @Nullable Mixer mixer;
    /** Every step so far, and which of them it's on. */
    private final List<Montage> history = new ArrayList<>();
    private int now;
    /** A piece, words, or a song, or null. */
    @Nullable Object chosen;
    /** Goes up with every change, so what's worked out from it can be kept until then. */
    int version;
    /** The second to look at while something is trimmed, or -1. */
    double looks = -1;

    private @Nullable Panel panel, before;
    private final Pull pull = new Pull();
    /** The piece whose change into the next one is on the panel. */
    private int changing;
    private final Songs songs;
    private final Field field = new Field(120);
    private Montage.@Nullable Words writing;
    private final Page.Scroll tools = new Page.Scroll(), filters = new Page.Scroll();
    private final Slate[] samples = new Slate[Grade.Filter.values().length];
    private String sampled = "";

    private boolean large;
    private Grab grab = Grab.NOTHING;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean moved, straightX, straightY;
    private float wordsX, wordsY, wordsSize;
    /** Where the picture is. */
    private float x, y, wide, high;

    Cutting(Phone phone, Montage montage, Montages montages, Host host) {
        this.phone = phone;
        this.montage = montage;
        this.montages = montages;
        this.host = host;
        projector = new Projector(phone);
        lines = new Timeline(phone, this);
        head = new Playhead(phone.music.speaker, phone.settings::volume);
        songs = new Songs(phone);
        history.add(montage.copy());
    }

    void close() {
        shut();
        pause();
        songs.quiet();
        projector.close();
        for (int i = 0; i < samples.length; i++) {
            if (samples[i] != null) samples[i].close();
            samples[i] = null;
        }
        sampled = "";
    }

    // ---------------------------------------------------------------- playing

    boolean playing() {
        return head.playing();
    }

    double position() {
        return head.position;
    }

    void seek(double second) {
        head.position = Within.of(second, 0, Math.max(0, montage.seconds()));
    }

    void play() {
        if (montage.pieces.isEmpty()) return;
        pause();
        songs.quiet();
        phone.still();
        if (head.position >= montage.seconds() - 0.02) head.position = 0;
        mixer = new Mixer(montage.copy(), phone.photos::named, phone.music.speaker::open);
        head.play(mixer, mixer.samples());
    }

    void pause() {
        head.pause();
        hush();
    }

    /** Its files are closed on another thread, as one of them could still be read right now. */
    private void hush() {
        Mixer done = mixer;
        mixer = null;
        if (done != null) Thread.startVirtualThread(() -> {
            try {
                done.close();
            } catch (IOException e) {
                OPhone.LOG.debug("oPhone couldn't close a sound", e);
            }
        });
    }

    private void toggle() {
        if (playing()) pause();
        else play();
    }

    // ---------------------------------------------------------------- changes

    /** After something was changed: it can be taken back from here on, and it's saved. */
    void done() {
        while (history.size() > now + 1) history.removeLast();
        history.add(montage.copy());
        if (history.size() > KEPT) history.removeFirst();
        now = history.size() - 1;
        changed();
    }

    private void changed() {
        version++;
        seek(head.position);
        montages.keep(montage);
    }

    private void step(int by) {
        int to = now + by;
        if (to < 0 || to >= history.size()) return;
        pause();
        shut();
        now = to;
        chosen = null;
        montage.take(history.get(now));
        changed();
    }

    void choose(@Nullable Object one) {
        chosen = one;
        tools.at = 0;
    }

    private void open(Panel to) {
        pause();
        if (panel == null) pull.part = 0;
        panel = before = to;
        if (to == Panel.FILTERS) filters.at = 0;
    }

    /** The change between a piece and the next one. */
    void change(int piece) {
        changing = piece;
        open(Panel.CHANGE);
    }

    private boolean shut() {
        if (panel == null) return false;
        if (panel == Panel.WORDS) written();
        if (panel == Panel.SONGS) songs.quiet();
        panel = null;
        field.focused = false;
        return true;
    }

    private void written() {
        Montage.Words words = writing;
        writing = null;
        if (words == null) return;
        words.text = field.text.strip();
        if (words.text.isEmpty()) {
            montage.words.remove(words);
            chosen = null;
        }
        if (!same()) done();
    }

    private boolean same() {
        return montage.same(history.get(now));
    }

    /** One for every photo and video. */
    static Montage.@Nullable Piece piece(Path file) {
        Montage.Piece piece = new Montage.Piece();
        piece.file = file.getFileName().toString();
        if (!Photos.video(file)) return piece;
        try (Reel reel = Reel.open(file)) {
            piece.whole = piece.to = reel.seconds();
            return piece.whole > 0.05 ? piece : null;
        } catch (IOException e) {
            OPhone.LOG.info("oPhone can't open {}: {}", piece.file, e.getMessage());
            return null;
        }
    }

    /** Puts them after the piece that's being looked at, or before it at its start. */
    void add(List<Path> files) {
        int at = montage.piece(head.position), to = at < 0 ? 0 : head.position - montage.start(at) < montage.pieces.get(at).seconds() / 2 && at > 0 ? at : at + 1;
        if (at == 0 && head.position < 0.05 && montage.pieces.size() > 1) to = montage.pieces.size();
        double second = montage.start(to), more = 0;
        List<Montage.Piece> all = new ArrayList<>();
        for (Path file : files) {
            Montage.Piece piece = piece(file);
            if (piece == null) continue;
            all.add(piece);
            more += piece.seconds();
        }
        if (all.isEmpty()) return;
        // The first video says what shape everything has.
        if (montage.pieces.isEmpty()) montage.shape = shape(files.getFirst());
        else if (to < montage.pieces.size()) montage.shift(second, more);
        montage.pieces.addAll(to, all);
        chosen = null;
        done();
        seek(second);
    }

    private Montage.Shape shape(Path file) {
        Facts.Fact fact = phone.photos.facts.of(file);
        int width = fact.width, height = fact.height;
        if (Photos.video(file) && width == 0) try (Reel reel = Reel.open(file)) {
            width = reel.width;
            height = reel.height;
        } catch (IOException e) {
            // It's upright then, like the phone.
        }
        float shape = width == 0 || height == 0 ? 0.5625F : (float) width / height;
        return shape < 0.66F ? Montage.Shape.TALL : shape < 0.9F ? Montage.Shape.PHOTO : shape < 1.2F ? Montage.Shape.SQUARE : Montage.Shape.WIDE;
    }

    /** Cuts whatever is chosen where the mark is, or else the piece that's there. */
    private void split() {
        double at = head.position;
        if (chosen instanceof Montage.Words words) {
            if (at < words.from + 0.1 || at > words.to - 0.1) return;
            Montage.Words rest = words.copy();
            words.to = rest.from = at;
            montage.words.add(rest);
            done();
            return;
        }
        if (chosen instanceof Montage.Song song) {
            if (at < song.from + 0.1 || at > song.to - 0.1) return;
            Montage.Song rest = song.copy();
            rest.start += at - song.from;
            song.to = rest.from = at;
            montage.songs.add(rest);
            done();
            return;
        }
        int on = chosen instanceof Montage.Piece piece ? montage.pieces.indexOf(piece) : montage.piece(at);
        if (on < 0) return;
        Montage.Piece piece = montage.pieces.get(on);
        double in = at - montage.start(on);
        if (in < Montage.SHORTEST || in > piece.seconds() - Montage.SHORTEST) return;
        Montage.Piece rest = piece.copy();
        double source = in * piece.speed;
        float part = (float) (in / piece.seconds());
        piece.cut(part, false);
        rest.cut(part, true);
        if (piece.reversed) {
            rest.to = piece.to - source;
            piece.from = rest.to;
        } else {
            rest.from = piece.from + source;
            piece.to = rest.from;
        }
        // The change that came after all of it comes after the rest now.
        piece.change = Montage.Change.NONE;
        montage.pieces.add(on + 1, rest);
        if (rest.still()) {
            rest.to -= rest.from;
            rest.from = 0;
        }
        done();
    }

    private void delete() {
        Object one = chosen;
        chosen = null;
        if (one instanceof Montage.Piece piece) {
            int at = montage.pieces.indexOf(piece);
            if (at < 0) return;
            double begins = montage.start(at), gone = piece.seconds();
            montage.pieces.remove(at);
            montage.shift(begins + gone, -gone);
            if (at == montage.pieces.size() && at > 0) montage.pieces.get(at - 1).change = Montage.Change.NONE;
            done();
            seek(begins);
        } else if (one instanceof Montage.Words words) {
            montage.words.remove(words);
            done();
        } else if (one instanceof Montage.Song song) {
            montage.songs.remove(song);
            done();
        }
    }

    private void duplicate() {
        if (chosen instanceof Montage.Piece piece) {
            int at = montage.pieces.indexOf(piece);
            Montage.Piece copy = piece.copy();
            piece.change = Montage.Change.NONE;
            montage.shift(montage.start(at) + piece.seconds(), piece.seconds());
            montage.pieces.add(at + 1, copy);
            done();
            seek(montage.start(at + 1));
            choose(copy);
        } else if (chosen instanceof Montage.Words words) {
            Montage.Words copy = words.copy();
            copy.y = Math.min(0.92F, copy.y + 0.12F);
            montage.words.add(copy);
            done();
            choose(copy);
        }
    }

    private void write(Montage.@Nullable Words words) {
        if (words == null) {
            words = new Montage.Words();
            words.from = Math.min(head.position, Math.max(0, montage.seconds() - 1));
            words.to = Math.min(words.from + 3, Math.max(words.from + 1, montage.seconds()));
            words.size = 1.3F;
            montage.words.add(words);
            version++;
        }
        chosen = writing = words;
        field.set(words.text, false);
        field.focused = true;
        // They have to be seen while they're written.
        if (!words.at(head.position)) seek(words.from + 0.01);
        open(Panel.WORDS);
        field.focused = true;
    }

    private void song(Music.Song song) {
        Montage.Song one = new Montage.Song();
        one.path = song.path();
        one.title = song.title();
        one.whole = song.seconds();
        lay(one);
    }

    /** From where the mark is up to the end of everything. */
    private void lay(Montage.Song one) {
        double end = montage.seconds();
        one.from = head.position > end - 0.5 ? 0 : head.position;
        one.to = Math.max(one.from + Math.min(one.whole, 1), Math.min(end, one.from + one.whole));
        montage.songs.add(one);
        shut();
        done();
        choose(one);
    }

    private void sound() {
        shut();
        host.choose(true, files -> {
            if (files.isEmpty()) return;
            Montage.Piece piece = piece(files.getFirst());
            if (piece == null) return;
            Montage.Song one = new Montage.Song();
            one.path = piece.file;
            one.video = true;
            one.title = Canvas.say("clips.video_sound");
            one.whole = piece.whole;
            one.volume = 1;
            lay(one);
        });
    }

    private void export() {
        if (montage.pieces.isEmpty()) return;
        choose(null);
        open(Panel.EXPORT);
        if (!phone.films.exporter.works()) phone.films.exporter.start(montage);
    }

    // ---------------------------------------------------------------- the finger

    /** What a finger does there, or nothing for what's just pressed. */
    private Grab what(Vector2f at) {
        if (montage.pieces.isEmpty()) return Grab.NOTHING;
        if (large) return at.y > 141 && at.y < 153 && at.x > Canvas.X + 14 && at.x < Canvas.RIGHT - 14 ? Grab.SEEK : Grab.PRESS;
        if (panel == Panel.SONGS || panel == Panel.EXPORT) return Grab.NOTHING;
        if (at.y > ABOVE - 1 && at.y < UNDER + 1) return size(at) ? Grab.SIZE : words(at) != null ? Grab.WORDS : zooms() != null ? Grab.PICTURE : Grab.PRESS;
        if (panel != null) {
            if ((panel == Panel.SPEED || panel == Panel.VOLUME || panel == Panel.ZOOM) && Math.abs(at.y - SLIDER) < 6) return Grab.SLIDER;
            return panel == Panel.FILTERS && at.y > PANEL + 13 && at.y < PANEL + 36 ? Grab.LOOKS : Grab.NOTHING;
        }
        if (at.y >= Timeline.TOP && at.y < TOOLS) return Grab.LINES;
        return at.y >= TOOLS && at.y < Canvas.END ? Grab.TOOLS : Grab.NOTHING;
    }

    boolean touches(Vector2f at) {
        return what(at) != Grab.NOTHING;
    }

    private Montage.@Nullable Words words(Vector2f at) {
        for (int i = montage.words.size() - 1; i >= 0; i--) {
            Montage.Words one = montage.words.get(i);
            if (!one.at(second())) continue;
            float[] half = Projector.room(one, wide);
            if (Math.abs(at.x - x - one.x * wide) < Math.max(3, half[0] + 1) && Math.abs(at.y - y - one.y * high) < Math.max(3, half[1] + 1)) return one;
        }
        return null;
    }

    /** The piece that's chosen, if it's the one in the picture. */
    private Montage.@Nullable Piece zooms() {
        if (large || !(chosen instanceof Montage.Piece piece)) return null;
        int at = montage.piece(second());
        return at >= 0 && montage.pieces.get(at) == piece ? piece : null;
    }

    /** Whether it's on the handle that makes the chosen words larger. */
    private boolean size(Vector2f at) {
        if (!(chosen instanceof Montage.Words one) || !one.at(second())) return false;
        float[] half = Projector.room(one, wide);
        return at.distance(x + one.x * wide + half[0] + 0.5F, y + one.y * high + half[1] + 0.5F) < 3.4F;
    }

    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        moved = false;
        grab = what(at);
        switch (grab) {
            case LINES -> lines.down(at);
            case WORDS, SIZE -> {
                Montage.Words one = grab == Grab.SIZE ? (Montage.Words) chosen : words(at);
                wordsX = one.x;
                wordsY = one.y;
                wordsSize = one.size;
            }
            case SLIDER -> slide(at.x);
            case SEEK -> {
                pause();
                seek((at.x - Canvas.X - 17) / (Canvas.WIDTH - 34) * montage.seconds());
            }
            default -> {
            }
        }
    }

    void drag(Vector2f at) {
        if (!moved && at.distance(start) > 1.2F) {
            moved = true;
            if (grab == Grab.PICTURE) pause();
            if (grab == Grab.WORDS) {
                pause();
                Montage.Words one = words(start);
                if (writing == null) choose(one);
                else if (one != writing) grab = Grab.NOTHING;
            }
        }
        if (grab == Grab.LINES) lines.drag(at);
        if (moved) switch (grab) {
            case TOOLS -> tools.by(last.x - at.x);
            case LOOKS -> filters.by(last.x - at.x);
            case SLIDER -> slide(at.x);
            case SEEK -> seek((at.x - Canvas.X - 17) / (Canvas.WIDTH - 34) * montage.seconds());
            case PICTURE -> {
                if (zooms() instanceof Montage.Piece piece) projector.move(piece, piece.zoom, 0, 0, at.x - last.x, at.y - last.y, wide, high);
            }
            case WORDS -> {
                if (!(chosen instanceof Montage.Words one)) break;
                one.x = Math.clamp(wordsX + (at.x - start.x) / wide, 0.02F, 0.98F);
                one.y = Math.clamp(wordsY + (at.y - start.y) / high, 0.02F, 0.98F);
                straightX = Math.abs(one.x - 0.5F) * wide < 1;
                straightY = Math.abs(one.y - 0.5F) * high < 1;
                if (straightX) one.x = 0.5F;
                if (straightY) one.y = 0.5F;
            }
            case SIZE -> {
                if (!(chosen instanceof Montage.Words one)) break;
                float middleX = x + one.x * wide, middleY = y + one.y * high;
                one.size = Math.clamp(wordsSize * at.distance(middleX, middleY) / Math.max(1, start.distance(middleX, middleY)), 0.4F, 6);
            }
            default -> {
            }
        }
        last.set(at);
    }

    void up(Vector2f at) {
        Grab was = grab;
        grab = Grab.NOTHING;
        straightX = straightY = false;
        switch (was) {
            case LINES -> {
                int empty = moved ? -1 : lines.empty(at);
                lines.up(at);
                if (empty == 0) write(null);
                else if (empty == 1) open(Panel.SONGS);
            }
            case TOOLS -> {
                if (!moved && tool(at) instanceof Tool one) one.action.run();
            }
            case LOOKS -> {
                int on = (int) Math.floor((at.x - Canvas.X - 4 + filters.at) / (LOOK + 1.4F));
                if (!moved && on >= 0 && on < samples.length) filter(Grade.Filter.values()[on], false);
            }
            case SLIDER -> {
                if (!same()) done();
            }
            case WORDS, SIZE -> {
                if (moved) {
                    if (writing == null && !same()) done();
                } else if (was == Grab.WORDS) {
                    Montage.Words one = words(at);
                    if (one != null && one == chosen && panel == null) write(one);
                    else if (one != null && writing == null) {
                        pause();
                        choose(one);
                    }
                }
            }
            case PRESS, PICTURE -> {
                if (moved && was == Grab.PICTURE && !same()) done();
                if (moved || panel != null) break;
                if (chosen != null && !large) choose(null);
                else toggle();
            }
            default -> {
            }
        }
    }

    /** The panel's slider was put there. */
    private void slide(float x) {
        float part = Math.clamp((x - LEFT) / ROOM, 0, 1);
        if (panel == Panel.SPEED && chosen instanceof Montage.Piece piece) {
            float speed = (float) Math.pow(2, part * 4 - 2);
            for (float one : new float[]{0.25F, 0.5F, 0.75F, 1, 1.5F, 2, 3, 4}) if (Math.abs(Math.log(one / speed)) < 0.05) speed = one;
            speed(piece, Math.round(speed * 100) / 100F);
        } else if (panel == Panel.ZOOM && chosen instanceof Montage.Piece piece) {
            float zoom = (float) Math.pow(2, part * 3);
            for (float one : ZOOMS) if (Math.abs(Math.log(one / zoom)) < 0.05) zoom = one;
            projector.move(piece, zoom, 0, 0, 0, 0, wide, high);
        } else if (panel == Panel.VOLUME) {
            float volume = Math.round(part * 40) / 20F;
            if (chosen instanceof Montage.Piece piece) piece.volume = volume;
            else if (chosen instanceof Montage.Song song) song.volume = volume;
        }
    }

    private void speed(Montage.Piece piece, float speed) {
        double begins = montage.start(montage.pieces.indexOf(piece)), was = piece.seconds(), in = Math.clamp((head.position - begins) / was, 0, 1);
        piece.speed = speed;
        montage.shift(begins + was, piece.seconds() - was);
        version++;
        // The mark stays on the same picture.
        if (head.position >= begins && head.position <= begins + was) seek(begins + in * piece.seconds());
    }

    /** Opens the zoom with the chosen piece in the picture. */
    private void zoom() {
        if (!(chosen instanceof Montage.Piece piece)) return;
        if (zooms() == null) seek(montage.start(montage.pieces.indexOf(piece)) + 0.01);
        open(Panel.ZOOM);
    }

    private void filter(Grade.Filter filter, boolean all) {
        for (Montage.Piece piece : montage.pieces) if (all || !(chosen instanceof Montage.Piece) || piece == chosen) piece.grade.filter = filter;
        if (!same()) done();
    }

    private void change(Montage.Change change, boolean all) {
        for (int i = 0; i < montage.pieces.size() - 1; i++) if (all || i == changing) montage.pieces.get(i).change = change;
        if (!same()) done();
        // It's shown right away.
        double middle = montage.start(changing + 1);
        seek(Math.max(0, middle - 0.7));
        if (change != Montage.Change.NONE) play();
        else seek(middle);
    }

    void wheel(Vector2f at, double down) {
        if (panel == Panel.SONGS) {
            songs.scroll.by((float) down * 14);
            return;
        }
        if (montage.pieces.isEmpty() || panel == Panel.EXPORT) return;
        if (at.y < UNDER && chosen instanceof Montage.Words one && one.at(second())) {
            one.size = Math.clamp(one.size * (float) Math.pow(1.06, -down), 0.4F, 6);
            if (writing == null) done();
        } else if (at.y > ABOVE && at.y < UNDER && zooms() instanceof Montage.Piece piece && (panel == null || panel == Panel.ZOOM)) {
            pause();
            projector.move(piece, piece.zoom * (float) Math.pow(1.1, -down), at.x - x - wide / 2, at.y - y - high / 2, 0, 0, wide, high);
            if (!same()) done();
        } else if (panel == null && net.minecraft.client.MinecraftClient.getInstance().isShiftPressed()) lines.zoom((float) Math.pow(1.15, -down));
        else if (panel == null) {
            pause();
            seek(head.position + down * 0.25);
        }
    }

    void across(double right) {
        if (montage.pieces.isEmpty() || panel != null) return;
        // Macs turn the wheel to the side while Shift is held.
        if (net.minecraft.client.MinecraftClient.getInstance().isShiftPressed()) lines.zoom((float) Math.pow(1.15, -right));
        else {
            pause();
            seek(head.position + right * 0.15);
        }
    }

    void slide(float by, boolean list) {
        if (panel == Panel.SONGS && list) songs.scroll.by(by);
    }

    boolean typing() {
        return panel == Panel.WORDS && field.focused;
    }

    void type(String text) {
        field.type(text);
        if (writing != null) writing.text = field.text;
    }

    boolean hears(String text) {
        if (panel != null) return false;
        switch (text) {
            case " " -> toggle();
            case "+", "=" -> lines.zoom(1.3F);
            case "-" -> lines.zoom(1 / 1.3F);
            default -> {
                return false;
            }
        }
        return true;
    }

    boolean key(KeyInput input) {
        if (typing()) {
            if (input.isEnter()) shut();
            else if (field.key(input) && writing != null) writing.text = field.text;
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_Z && input.hasCtrlOrCmd()) step(input.hasShift() ? 1 : -1);
        else if (panel != null) return false;
        else if (input.key() == GLFW.GLFW_KEY_BACKSPACE || input.key() == GLFW.GLFW_KEY_DELETE) {
            if (chosen == null) return false;
            delete();
        } else if (input.key() == GLFW.GLFW_KEY_LEFT || input.key() == GLFW.GLFW_KEY_RIGHT) {
            pause();
            seek((Math.round(head.position * 30) + (input.key() == GLFW.GLFW_KEY_LEFT ? -1 : 1)) / 30.0);
        } else return false;
        return true;
    }

    boolean back() {
        if (shut()) return true;
        if (large) {
            large = false;
            return true;
        }
        if (chosen != null) {
            choose(null);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- drawing

    static String times(float speed) {
        return (speed == Math.round(speed) ? String.valueOf(Math.round(speed)) : String.valueOf(Math.round(speed * 100) / 100F)) + "x";
    }

    private double second() {
        return looks >= 0 ? looks : head.position;
    }

    private static void pane(Canvas c, float x, float y, float wide, float high, int color) {
        c.box(x, y, wide, high, Math.min(wide, high) / 2, color);
        c.rim(x, y, wide, high, Math.min(wide, high) / 2, 0.5F);
    }

    void draw(Canvas c, float seconds) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        head.go(montage.seconds());
        if (!head.playing()) hush();
        if (large) {
            large(c);
            return;
        }
        above(c);
        picture(c, Canvas.X + 2, ABOVE, Canvas.WIDTH - 4, UNDER - ABOVE);
        keys(c);
        lines.draw(c, seconds);
        if (!lines.busy()) plus(c);
        tools(c);
        pull.go(panel != null, seconds * 17);
        if (pull.part < 0.01F || before == null) return;
        float top = before == Panel.SONGS ? 34 : PANEL;
        c.lower((1 - pull.part) * (Canvas.BOTTOM - top), () -> panel(c, before, top, seconds));
    }

    private void above(Canvas c) {
        float y = Canvas.TOP + 5.6F;
        boolean lit = c.lit(c.spot(Canvas.X + 2.5F, y - 5.5F, 11, 11, host::leave));
        pane(c, Canvas.X + 3.3F, y - 4.7F, 9.4F, 9.4F, lit ? LIT : PANE);
        c.mark(Canvas.Mark.BACK, Canvas.X + 8 - 2.7F, y - 2.5F, 5, Canvas.WHITE);
        if (montage.pieces.isEmpty()) return;
        // The shape, with a small picture of it.
        String title = montage.shape.title;
        float room = c.boldWidth(title) * 0.4F + 13, left = Canvas.MIDDLE - room / 2;
        lit = c.lit(c.spot(left, y - 5.5F, room, 11, () -> open(Panel.FORMAT)));
        pane(c, left, y - 4.7F, room, 9.4F, lit ? LIT : PANE);
        outline(c, montage.shape.shape(), left + 5.6F, y, 4.6F, 0.45F, Canvas.WHITE, lit ? LIT : PANE);
        c.bold(title, left + 9.6F, y - 3.5F * 0.4F, 0.4F, Canvas.WHITE);
        String text = Canvas.say("clips.export");
        float wide = c.boldWidth(text) * 0.42F + 7.4F, right = Canvas.RIGHT - 3.3F;
        lit = c.lit(c.spot(right - wide, y - 5.5F, wide, 11, this::export));
        c.box(right - wide, y - 4.7F, wide, 9.4F, 4.7F, lit ? 0xFFFF6482 : ACCENT);
        c.boldCentered(text, right - wide / 2, y - 3.5F * 0.42F, 0.42F, Canvas.WHITE);
    }

    private static void outline(Canvas c, float shape, float middle, float y, float size, float thick, int color, int inside) {
        float wide = shape > 1 ? size : size * shape, high = shape > 1 ? size / shape : size;
        c.box(middle - wide / 2, y - high / 2, wide, high, size * 0.17F, color);
        c.box(middle - wide / 2 + thick, y - high / 2 + thick, wide - 2 * thick, high - 2 * thick, size * 0.17F - thick * 0.5F, inside);
    }

    private void picture(Canvas c, float left, float top, float room, float tall) {
        if (montage.pieces.isEmpty()) {
            float middle = 74;
            boolean lit = c.lit(c.spot(Canvas.X + 8, middle - 24, Canvas.WIDTH - 16, 42, () -> host.choose(false, this::add)));
            c.box(Canvas.X + 8, middle - 24, Canvas.WIDTH - 16, 42, 6, lit ? LIT : 0xFF1C1C1E);
            c.disc(Canvas.MIDDLE, middle - 8, 7, ACCENT);
            c.mark(Canvas.Mark.PLUS, Canvas.MIDDLE - 3.6F, middle - 11.6F, 7.2F, Canvas.WHITE);
            c.boldCentered(Canvas.say("photos_videos"), Canvas.MIDDLE, middle + 5, 0.46F, Canvas.WHITE);
            return;
        }
        float shape = montage.shape.shape();
        wide = Math.min(room, tall * shape);
        high = wide / shape;
        x = left + (room - wide) / 2;
        y = top + (tall - high) / 2;
        double second = second();
        projector.zooms = panel == Panel.ZOOM && !head.playing() ? zooms() : null;
        projector.show(montage, second, head.playing());
        projector.draw(c, montage, second, x, y, wide, high);
        int at = montage.piece(second);
        if (at >= 0 && projector.misses(montage.pieces.get(at))) c.boldCentered(Canvas.say("clips.missing"), x + wide / 2, y + high / 2 - 1.5F, 0.4F, 0xFF8E8E93);
        if (large) return;
        if (straightX && moved) c.rect(x + wide / 2 - 0.12F, y, 0.24F, high, 0xFFFFD60A);
        if (straightY && moved) c.rect(x, y + high / 2 - 0.12F, wide, 0.24F, 0xFFFFD60A);
        if (!(chosen instanceof Montage.Words one) || !one.at(second)) return;
        float[] half = Projector.room(one, wide);
        float middle = x + one.x * wide, line = y + one.y * high, a = middle - half[0], b = line - half[1], w = 2 * half[0], h = 2 * half[1], thin = 0.25F;
        c.rect(a, b, w, thin, Canvas.WHITE);
        c.rect(a, b + h - thin, w, thin, Canvas.WHITE);
        c.rect(a, b, thin, h, Canvas.WHITE);
        c.rect(a + w - thin, b, thin, h, Canvas.WHITE);
        c.disc(a + w, b + h, 1.9F, 0x59000000);
        c.disc(a + w, b + h, 1.7F, Canvas.WHITE);
        c.mark(Canvas.Mark.EXPAND, a + w - 1.05F, b + h - 1.05F, 2.1F, Canvas.BLACK);
    }

    private void keys(Canvas c) {
        if (montage.pieces.isEmpty()) return;
        String time = Grid.time(second(), true), all = " / " + Grid.time(montage.seconds(), false);
        time = time.substring(0, time.length() - 1);
        c.bold(time, Canvas.X + 4, KEYS - 3.5F * 0.34F, 0.34F, Canvas.WHITE);
        c.text(all, Canvas.X + 4 + c.boldWidth(time) * 0.34F, KEYS - 3.5F * 0.34F, 0.34F, 0xFF8E8E93);
        key(c, playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, Canvas.MIDDLE, 6.4F, true, this::toggle);
        key(c, Canvas.Mark.UNDO, Canvas.RIGHT - 24, 4.8F, now > 0, () -> step(-1));
        key(c, Canvas.Mark.REDO, Canvas.RIGHT - 15.5F, 4.8F, now < history.size() - 1, () -> step(1));
        key(c, Canvas.Mark.EXPAND, Canvas.RIGHT - 7, 4.4F, true, () -> {
            choose(null);
            shut();
            large = true;
        });
    }

    private static void key(Canvas c, Canvas.Mark mark, float middle, float size, boolean on, Runnable action) {
        boolean lit = on && c.lit(c.spot(middle - 4.2F, KEYS - 4, 8.4F, 8, action));
        c.mark(mark, middle - size / 2, KEYS - size / 2, size, on ? lit ? 0xFFC8C8CC : Canvas.WHITE : 0xFF4E4E53);
    }

    private void plus(Canvas c) {
        if (montage.pieces.isEmpty()) return;
        float middle = Canvas.RIGHT - 7.4F, y = 113.9F, half = 4.2F;
        boolean lit = panel == null && c.lit(c.spot(middle - half - 0.8F, y - half - 0.8F, 2 * half + 1.6F, 2 * half + 1.6F, () -> host.choose(false, this::add)));
        c.box(middle - half - 0.5F, y - half - 0.3F, 2 * half + 1, 2 * half + 1.2F, 2.8F, 0x59000000);
        c.box(middle - half, y - half, 2 * half, 2 * half, 2.5F, lit ? 0xFFDADADF : Canvas.WHITE);
        c.mark(Canvas.Mark.PLUS, middle - 2.7F, y - 2.7F, 5.4F, Canvas.BLACK);
    }

    // ---------------------------------------------------------------- the row at the bottom

    private List<Tool> tools() {
        List<Tool> all = new ArrayList<>();
        if (chosen instanceof Montage.Piece piece) {
            all.add(new Tool(Canvas.Mark.CUT, "clips.split", false, this::split));
            if (!piece.still()) {
                all.add(new Tool(Canvas.Mark.SPEED, "clips.speed", piece.speed != 1, () -> open(Panel.SPEED)));
                all.add(new Tool(piece.volume == 0 ? Canvas.Mark.MUTED : Canvas.Mark.SOUND, "clips.volume", false, () -> open(Panel.VOLUME)));
            }
            all.add(new Tool(Canvas.Mark.FILTER, "edit.filters", piece.grade.filter != Grade.Filter.ORIGINAL, () -> open(Panel.FILTERS)));
            all.add(new Tool(Canvas.Mark.SEARCH, "clips.zoom", piece.zoom > 1.001F || piece.first > 0, this::zoom));
            all.add(new Tool(Canvas.Mark.LAYERS, "duplicate", false, this::duplicate));
            all.add(new Tool(Canvas.Mark.TRASH, "delete", false, this::delete));
            if (!piece.still()) all.add(new Tool(Canvas.Mark.REWIND, "clips.reverse", piece.reversed, () -> {
                pause();
                piece.reversed = !piece.reversed;
                done();
            }));
            all.add(new Tool(piece.fills ? Canvas.Mark.CONTRACT : Canvas.Mark.EXPAND, piece.fills ? "clips.fit" : "clips.fill", false, () -> {
                piece.fills = !piece.fills;
                done();
            }));
        } else if (chosen instanceof Montage.Words words) {
            all.add(new Tool(Canvas.Mark.PENCIL, "edit", false, () -> write(words)));
            all.add(new Tool(Canvas.Mark.CUT, "clips.split", false, this::split));
            all.add(new Tool(Canvas.Mark.LAYERS, "duplicate", false, this::duplicate));
            all.add(new Tool(Canvas.Mark.TRASH, "delete", false, this::delete));
        } else if (chosen instanceof Montage.Song) {
            all.add(new Tool(Canvas.Mark.SOUND, "clips.volume", false, () -> open(Panel.VOLUME)));
            all.add(new Tool(Canvas.Mark.CUT, "clips.split", false, this::split));
            all.add(new Tool(Canvas.Mark.TRASH, "delete", false, this::delete));
        } else {
            all.add(new Tool(Canvas.Mark.CUT, "clips.split", false, this::split));
            all.add(new Tool(Canvas.Mark.LETTERS, "clips.text", false, () -> write(null)));
            all.add(new Tool(Canvas.Mark.NOTE, "clips.music", false, () -> open(Panel.SONGS)));
            all.add(new Tool(Canvas.Mark.FILTER, "edit.filters", false, () -> open(Panel.FILTERS)));
            all.add(new Tool(Canvas.Mark.CROP, "clips.format", false, () -> open(Panel.FORMAT)));
        }
        return all;
    }

    /** Where the first one starts. */
    private float first(int count) {
        float all = count * TOOL;
        tools.fit(all + 4, Canvas.WIDTH);
        return all <= Canvas.WIDTH ? Canvas.MIDDLE - all / 2 : Canvas.X + 2 - tools.at;
    }

    private @Nullable Tool tool(Vector2f at) {
        List<Tool> all = tools();
        int on = (int) Math.floor((at.x - first(all.size())) / TOOL);
        return on < 0 || on >= all.size() ? null : all.get(on);
    }

    private void tools(Canvas c) {
        if (montage.pieces.isEmpty()) return;
        List<Tool> all = tools();
        float left = first(all.size());
        for (int i = 0; i < all.size(); i++) {
            Tool one = all.get(i);
            float x = left + i * TOOL, middle = x + TOOL / 2;
            if (x > Canvas.RIGHT || x + TOOL < Canvas.X) continue;
            boolean lit = panel == null && c.mouse != null && c.mouse.x >= x && c.mouse.x < x + TOOL && c.mouse.y >= TOOLS && c.mouse.y < Canvas.END;
            if (lit) c.box(x + 0.6F, TOOLS + 1.3F, TOOL - 1.2F, 13, 3, 0xFF1F1F22);
            int color = one.text.equals("delete") ? 0xFFFF453A : one.on ? ACCENT : Canvas.WHITE;
            c.mark(one.mark, middle - 2.8F, TOOLS + 2.6F, 5.6F, color);
            c.boldCentered(c.boldFit(Canvas.say(one.text), 0.29F, TOOL - 0.4F), middle, TOOLS + 10, 0.29F, one.on ? ACCENT : 0xFFB8B8BD);
        }
        if (tools.at > 0.5F) c.across(Canvas.X, TOOLS, 6, 15, 0, 0xFF000000, 0);
        if (tools.at < tools.most - 0.5F) c.across(Canvas.RIGHT - 6, TOOLS, 6, 15, 0, 0, 0xFF000000);
    }

    // ---------------------------------------------------------------- the panels

    private void panel(Canvas c, Panel which, float top, float seconds) {
        c.fade(Canvas.X, top - 4, Canvas.WIDTH, 5, 0, 0, 0x59000000);
        c.box(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top + 8, 7, 0xFF1C1C1E);
        String title = switch (which) {
            case SPEED -> "clips.speed";
            case VOLUME -> "clips.volume";
            case FILTERS -> "edit.filters";
            case ZOOM -> "clips.zoom";
            case CHANGE -> "clips.change";
            case FORMAT -> "clips.format";
            case WORDS -> "clips.text";
            case SONGS -> "clips.music";
            case EXPORT -> "clips.export";
        };
        if (which != Panel.EXPORT) {
            c.bold(Canvas.say(title), Canvas.X + 5, top + 5.2F, 0.5F, Canvas.WHITE);
            boolean lit = c.lit(c.spot(Canvas.RIGHT - 14, top + 1, 13, 12, this::shut));
            c.disc(Canvas.RIGHT - 8, top + 7, 4, lit ? 0xFF48484C : 0xFF343438);
            c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 8 - 2.3F, top + 4.7F, 4.6F, Canvas.WHITE);
        }
        switch (which) {
            case SPEED -> {
                float speed = chosen instanceof Montage.Piece piece ? piece.speed : 1;
                slider(c, (float) (Math.log(speed) / Math.log(2) + 2) / 4, times(speed), SPEEDS, one -> (float) (Math.log(one) / Math.log(2) + 2) / 4, Cutting::times);
                if (chosen instanceof Montage.Piece piece) c.centered(String.format(Locale.ROOT, "%.1fs", piece.seconds()), Canvas.MIDDLE, SLIDER + 15, 0.38F, 0xFF8E8E93);
            }
            case VOLUME -> {
                float volume = chosen instanceof Montage.Piece piece ? piece.volume : chosen instanceof Montage.Song song ? song.volume : 1;
                slider(c, volume / 2, Math.round(volume * 100) + "%", LOUDNESS, one -> one / 2, one -> Math.round(one * 100) + "%");
                pill(c, Canvas.say(volume == 0 ? "clips.unmute" : "mute"), Canvas.MIDDLE, SLIDER + 12, () -> {
                    float to = volume == 0 ? 1 : 0;
                    if (chosen instanceof Montage.Piece piece) piece.volume = to;
                    else if (chosen instanceof Montage.Song song) song.volume = to;
                    done();
                });
            }
            case FILTERS -> filters(c, top);
            case ZOOM -> {
                if (!(chosen instanceof Montage.Piece piece)) break;
                slider(c, (float) (Math.log(piece.zoom) / Math.log(2)) / 3, times(Math.round(piece.zoom * 10) / 10F), ZOOMS, one -> (float) (Math.log(one) / Math.log(2)) / 3, Cutting::times);
                boolean slow = piece.first > 0;
                pill(c, Canvas.say("clips.slowly"), Canvas.MIDDLE, SLIDER + 12, slow, () -> {
                    piece.first = slow ? 0 : 1;
                    piece.firstX = piece.firstY = 0.5F;
                    done();
                    if (slow || piece.zoom < 1.01F) return;
                    // It's shown right away.
                    seek(montage.start(montage.pieces.indexOf(piece)));
                    play();
                });
            }
            case CHANGE -> changes(c, top);
            case FORMAT -> formats(c, top);
            case WORDS -> style(c, top);
            case SONGS -> songs.draw(c, top + 13, seconds, this::song, this::sound);
            case EXPORT -> exporting(c, top);
        }
    }

    private interface Place {
        float of(float value);
    }

    private interface Name {
        String of(float value);
    }

    private void slider(Canvas c, float part, String value, float[] ticks, Place place, Name name) {
        float x = LEFT + ROOM * Math.clamp(part, 0, 1);
        c.boldCentered(value, x, SLIDER - 9, 0.46F, Canvas.WHITE);
        c.box(LEFT, SLIDER - 0.6F, ROOM, 1.2F, 0.6F, 0xFF48484C);
        float from = LEFT + ROOM * place.of(1);
        c.box(Math.min(from, x), SLIDER - 0.6F, Math.abs(x - from), 1.2F, 0.6F, ACCENT);
        for (float tick : ticks) {
            float at = LEFT + ROOM * place.of(tick);
            c.box(at - 0.2F, SLIDER - 1.5F, 0.4F, 3, 0.2F, 0xFF8E8E93);
            c.centered(name.of(tick), at, SLIDER + 4.6F, 0.3F, 0xFF8E8E93);
        }
        c.disc(x, SLIDER + 0.4F, 3.3F, 0x40000000);
        c.disc(x, SLIDER, 3, Canvas.WHITE);
    }

    private static void pill(Canvas c, String text, float middle, float y, Runnable action) {
        pill(c, text, middle, y, false, action);
    }

    private static void pill(Canvas c, String text, float middle, float y, boolean on, Runnable action) {
        float wide = c.boldWidth(text) * 0.38F + 9;
        boolean lit = c.lit(c.spot(middle - wide / 2, y, wide, 8.6F, action));
        c.box(middle - wide / 2, y, wide, 8.6F, 4.3F, on ? ACCENT : lit ? 0xFF48484C : 0xFF343438);
        c.boldCentered(text, middle, y + 4.3F - 3.5F * 0.38F, 0.38F, Canvas.WHITE);
    }

    /** Every filter on a small picture of what it's for. */
    private void filters(Canvas c, float top) {
        Montage.Piece piece = chosen instanceof Montage.Piece one ? one : montage.pieces.isEmpty() ? null : montage.pieces.get(Math.max(0, montage.piece(head.position)));
        if (piece == null) return;
        sample(piece.file);
        Grade.Filter[] all = Grade.Filter.values();
        filters.fit(all.length * (LOOK + 1.4F) + 6.6F, Canvas.WIDTH);
        for (int i = 0; i < all.length; i++) {
            float x = Canvas.X + 4 + i * (LOOK + 1.4F) - filters.at, y = top + 17;
            if (x > Canvas.RIGHT || x + LOOK < Canvas.X) continue;
            boolean on = piece.grade.filter == all[i];
            if (on) c.box(x - 0.7F, y - 0.7F, LOOK + 1.4F, LOOK + 1.4F, 2.7F, ACCENT);
            var view = samples[i] == null ? null : samples[i].view();
            if (view == null) c.box(x, y, LOOK, LOOK, 2.1F, 0xFF2C2C2E);
            else {
                float shape = samples[i].shape(), u = Math.min(1, 1 / shape) / 2, v = Math.min(1, shape) / 2;
                c.image(view, FilterMode.LINEAR, x, y, LOOK, LOOK, 2.1F, 0.5F - u, 0.5F - v, 0.5F + u, 0.5F + v);
            }
            c.boldCentered(c.boldFit(all[i].title(), 0.29F, LOOK + 1), x + LOOK / 2, y + LOOK + 2, 0.29F, on ? ACCENT : 0xFFB8B8BD);
        }
        if (chosen instanceof Montage.Piece && montage.pieces.size() > 1) pill(c, Canvas.say("clips.apply_all"), Canvas.MIDDLE, top + 39, () -> filter(piece.grade.filter, true));
    }

    private void sample(String file) {
        if (sampled.equals(file)) return;
        sampled = file;
        Path path = phone.photos.named(file);
        if (path == null) return;
        Grade.Filter[] all = Grade.Filter.values();
        for (int i = 0; i < all.length; i++) {
            int number = i;
            Grade grade = new Grade();
            grade.filter = all[i];
            phone.photos.now(path, 90, grade, image -> {
                if (image == null) return;
                if (sampled.equals(file)) {
                    if (samples[number] == null) samples[number] = new Slate();
                    samples[number].put(image);
                }
                image.close();
            });
        }
    }

    private void changes(Canvas c, float top) {
        Montage.Change[] all = Montage.Change.values();
        if (changing >= montage.pieces.size() - 1) return;
        Montage.Change now = montage.pieces.get(changing).change;
        float size = 11.6F, step = (Canvas.WIDTH - 10 - size) / (all.length - 1), y = top + 17;
        for (int i = 0; i < all.length; i++) {
            Montage.Change one = all[i];
            float x = Canvas.X + 5 + i * step, middle = x + size / 2, line = y + size / 2;
            boolean on = one == now, lit = c.lit(c.spot(x - 0.6F, y - 1, size + 1.2F, size + 7, () -> change(one, false)));
            c.box(x, y, size, size, 2.6F, on ? ACCENT : lit ? 0xFF48484C : 0xFF343438);
            switch (one) {
                case NONE -> {
                    c.disc(middle, line, 2.9F, Canvas.WHITE);
                    c.disc(middle, line, 2.4F, on ? ACCENT : lit ? 0xFF48484C : 0xFF343438);
                    c.line(middle - 1.9F, line + 1.9F, middle + 1.9F, line - 1.9F, 0.55F, Canvas.WHITE);
                }
                case FADE -> c.across(middle - 3.4F, line - 2.6F, 6.8F, 5.2F, 1, Canvas.WHITE, 0x1AFFFFFF);
                case SLIDE -> {
                    c.box(middle - 3.4F, line - 2.6F, 3, 5.2F, 0.8F, 0x66FFFFFF);
                    c.box(middle + 0.2F, line - 2.6F, 3.4F, 5.2F, 0.8F, Canvas.WHITE);
                }
                case ZOOM -> {
                    outline(c, 1.25F, middle, line, 7, 0.5F, 0x99FFFFFF, on ? ACCENT : lit ? 0xFF48484C : 0xFF343438);
                    c.box(middle - 1.5F, line - 1.2F, 3, 2.4F, 0.6F, Canvas.WHITE);
                }
                case BLACK -> {
                    c.box(middle - 3.4F, line - 2.6F, 6.8F, 5.2F, 1, Canvas.WHITE);
                    c.across(middle - 2.9F, line - 2.1F, 2.9F, 4.2F, 0, 0, Canvas.BLACK);
                    c.across(middle, line - 2.1F, 2.9F, 4.2F, 0, Canvas.BLACK, 0);
                }
            }
            c.boldCentered(Canvas.say("change." + one.name().toLowerCase(Locale.ROOT)), middle, y + size + 2, 0.29F, on ? ACCENT : 0xFFB8B8BD);
        }
        if (montage.pieces.size() > 2) pill(c, Canvas.say("clips.apply_all"), Canvas.MIDDLE, top + 39, () -> change(now, true));
    }

    private void formats(Canvas c, float top) {
        Montage.Shape[] all = Montage.Shape.values();
        float size = 14, step = (Canvas.WIDTH - 12 - size) / (all.length - 1), y = top + 18;
        for (int i = 0; i < all.length; i++) {
            Montage.Shape one = all[i];
            float x = Canvas.X + 6 + i * step, middle = x + size / 2;
            boolean on = one == montage.shape, lit = c.lit(c.spot(x - 0.6F, y - 1, size + 1.2F, size + 8, () -> {
                if (one == montage.shape) return;
                montage.shape = one;
                done();
            }));
            int back = on ? ACCENT : lit ? 0xFF48484C : 0xFF343438;
            c.box(x, y, size, size, 3, back);
            outline(c, one.shape(), middle, y + size / 2, 8.4F, 0.6F, Canvas.WHITE, back);
            c.boldCentered(one.title, middle, y + size + 2.4F, 0.36F, on ? ACCENT : 0xFFB8B8BD);
        }
    }

    private void style(Canvas c, float top) {
        Montage.Words words = writing;
        if (words == null) return;
        c.spot(Canvas.X + 4, top + 13, Canvas.WIDTH - 8, 9.4F, () -> field.focused = true);
        field.accent = ACCENT;
        field.draw(c, Canvas.X + 4, top + 13, Canvas.WIDTH - 8, 9.4F, Canvas.say("clips.write"), 0xFF343438);
        float y = top + 25, part = 12.6F, x = Canvas.X + 4;
        for (int i = 0; i < Projector.FONTS; i++) {
            int font = i;
            boolean on = words.font == i, lit = c.lit(c.spot(x, y, part, 9, () -> words.font = font));
            c.box(x, y, part - 0.8F, 9, 2.6F, on ? Canvas.WHITE : lit ? 0xFF48484C : 0xFF343438);
            c.centered(Projector.text(i, "Aa"), x + part / 2 - 0.4F, y + 4.5F - 3.5F * 0.5F, 0.5F, on ? Canvas.BLACK : Canvas.WHITE);
            x += part;
        }
        // A box behind the words, for busy pictures.
        boolean lit = c.lit(c.spot(x, y, Canvas.RIGHT - 4 - x, 9, () -> words.box = !words.box));
        int back = words.box ? Canvas.WHITE : lit ? 0xFF48484C : 0xFF343438;
        c.box(x, y, Canvas.RIGHT - 4 - x, 9, 2.6F, back);
        float middle = (x + Canvas.RIGHT - 4) / 2;
        c.box(middle - 4.4F, y + 1.9F, 8.8F, 5.2F, 1.4F, words.box ? Canvas.BLACK : Canvas.WHITE);
        c.boldCentered("Aa", middle, y + 4.5F - 3.5F * 0.4F, 0.4F, back);
        float step = (Canvas.WIDTH - 8 - 5) / (COLORS.length - 1F), line = top + 42;
        for (int i = 0; i < COLORS.length; i++) {
            int color = COLORS[i];
            float at = Canvas.X + 6.5F + i * step;
            c.spot(at - step / 2, line - 4, step, 8, () -> words.color = color);
            if (words.color == color) c.disc(at, line, 3.1F, Canvas.WHITE);
            else c.disc(at, line, 2.6F, 0xFF5A5A5F);
            if (words.color == color) c.disc(at, line, 2.6F, 0xFF1C1C1E);
            c.disc(at, line, 2.2F, color);
        }
    }

    private void exporting(Canvas c, float top) {
        Exporter exporter = phone.films.exporter;
        exporter.watched = Util.getMeasuringTimeMs();
        boolean mine = exporter.makes(montage), over = !exporter.works();
        float line = top + 19, middle = Canvas.MIDDLE;
        if (over && exporter.made != null) {
            c.disc(middle, line, 9, 0xFF30D158);
            c.mark(Canvas.Mark.CHECK, middle - 5, line - 5, 10, Canvas.WHITE);
            c.boldCentered(Canvas.say("video_saved"), middle, top + 32, 0.48F, Canvas.WHITE);
            Path made = exporter.made;
            float half = (Canvas.WIDTH - 10) / 2F;
            c.button(Canvas.say("done"), Canvas.X + 4, top + 41, half, 10, 0xFF343438, this::shut);
            c.button(Canvas.say("clips.open"), Canvas.X + 6 + half, top + 41, half, 10, ACCENT, () -> {
                shut();
                phone.photo(made);
            });
            return;
        }
        if (over) {
            c.boldCentered(Canvas.say(exporter.failed ? "clips.failed" : "clips.export"), middle, top + 18, 0.48F, Canvas.WHITE);
            c.button(Canvas.say("done"), middle - 17, top + 41, 34, 10, 0xFF343438, this::shut);
            return;
        }
        float part = mine ? exporter.part() : 0;
        c.ring(middle, line, 9, 1.5F, part, ACCENT);
        c.boldCentered(Math.round(part * 100) + "%", middle, line - 3.5F * 0.44F, 0.44F, Canvas.WHITE);
        c.boldCentered(Canvas.say(mine ? "clips.exporting" : "clips.busy"), middle, top + 32, 0.44F, 0xFFD0D0D5);
        c.button(Canvas.say("cancel"), middle - 17, top + 41, 34, 10, 0xFF343438, () -> {
            if (mine) exporter.cancel();
            shut();
        });
    }

    // ---------------------------------------------------------------- the whole glass

    private void large(Canvas c) {
        picture(c, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT);
        c.fade(Canvas.X, 128, Canvas.WIDTH, Canvas.BOTTOM - 128, 0, 0, 0xB3000000);
        float y = 147, left = Canvas.X + 17, room = Canvas.WIDTH - 34;
        boolean lit = c.lit(c.spot(Canvas.X + 2, y - 6, 12, 12, this::toggle));
        c.mark(playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, Canvas.X + 5, y - 3, 6, lit ? 0xFFC8C8CC : Canvas.WHITE);
        lit = c.lit(c.spot(Canvas.RIGHT - 14, y - 6, 12, 12, () -> large = false));
        c.mark(Canvas.Mark.CONTRACT, Canvas.RIGHT - 10.4F, y - 2.7F, 5.4F, lit ? 0xFFC8C8CC : Canvas.WHITE);
        float part = (float) (head.position / Math.max(0.01, montage.seconds()));
        c.box(left, y - 0.5F, room, 1, 0.5F, 0x59FFFFFF);
        c.box(left, y - 0.5F, room * part, 1, 0.5F, Canvas.WHITE);
        c.disc(left + room * part, y, 1.8F, Canvas.WHITE);
        c.text(Grid.time(head.position, false), left, y - 6, 0.32F, Canvas.WHITE);
        c.right(Grid.time(montage.seconds(), false), left + room, y - 6, 0.32F, 0xD9FFFFFF);
    }
}
