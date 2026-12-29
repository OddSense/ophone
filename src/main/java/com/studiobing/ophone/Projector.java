package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Draws a montage as it is at some second, on the phone or into a new video. Only the videos around that second are open. */
final class Projector implements AutoCloseable {
    /** What words can be written in: three of the phone's own, and the game's. */
    static final int FONTS = 4;
    private static final Letters[] LETTERS = {Letters.BOLD, Letters.SEMIBOLD, Letters.REGULAR};

    /** Something with a picture for every second. */
    private interface Reeling extends AutoCloseable {
        /** @return whether the right picture is there now */
        boolean show(double second, int ahead);

        void grade(Grade grade);

        @Nullable GpuTextureView view();

        float shape();

        @Override
        void close();
    }

    private static final class Moving implements Reeling {
        private final Reel reel;
        private final Strip strip;

        Moving(Path file) throws IOException {
            reel = Reel.open(file);
            strip = new Strip(reel);
        }

        @Override
        public boolean show(double second, int ahead) {
            return strip.show(reel.at(second), ahead);
        }

        @Override
        public void grade(Grade grade) {
            strip.grade(grade);
        }

        @Override
        public @Nullable GpuTextureView view() {
            return strip.view();
        }

        @Override
        public float shape() {
            return (float) reel.width / reel.height;
        }

        @Override
        public void close() {
            strip.close();
        }
    }

    /** A photo, with its colors changed on another thread. */
    private static final class Still implements Reeling {
        private final Photos photos;
        private final Path file;
        private final Slate slate = new Slate();
        private @Nullable Grade shown, asked;
        private boolean closed, failed;

        Still(Photos photos, Path file) {
            this.photos = photos;
            this.file = file;
        }

        @Override
        public boolean show(double second, int ahead) {
            return shown != null || failed;
        }

        @Override
        public void grade(Grade grade) {
            if (asked != null && asked.same(grade)) return;
            Grade want = asked = grade.copy();
            photos.now(file, 1080, want, image -> {
                if (closed || image == null) {
                    failed |= image == null;
                    if (image != null) image.close();
                    return;
                }
                slate.put(image);
                image.close();
                shown = want;
            });
        }

        @Override
        public @Nullable GpuTextureView view() {
            return slate.view();
        }

        @Override
        public float shape() {
            return slate.shape();
        }

        @Override
        public void close() {
            closed = true;
            slate.close();
        }
    }

    private final Phone phone;
    private final Map<Montage.Piece, Reeling> open = new IdentityHashMap<>();
    private final Map<String, Boolean> missing = new HashMap<>();

    Projector(Phone phone) {
        this.phone = phone;
    }

    private @Nullable Reeling reeling(Montage montage, Montage.Piece piece) {
        Reeling one = open.get(piece);
        if (one != null) return one;
        if (missing.containsKey(piece.file)) return null;
        // After something was taken back, the pieces are others with the same videos, and nothing should blink then.
        for (Montage.Piece other : open.keySet()) {
            if (!other.file.equals(piece.file) || other.still() != piece.still() || montage.pieces.contains(other)) continue;
            one = open.remove(other);
            open.put(piece, one);
            return one;
        }
        Path file = phone.photos.named(piece.file);
        try {
            if (file == null || !java.nio.file.Files.isRegularFile(file)) throw new IOException("It's gone");
            one = piece.still() ? new Still(phone.photos, file) : new Moving(file);
        } catch (IOException e) {
            missing.put(piece.file, true);
            OPhone.LOG.info("oPhone can't show {}: {}", piece.file, e.getMessage());
            return null;
        }
        open.put(piece, one);
        return one;
    }

    /** Whether something it needs isn't there anymore. */
    boolean misses(Montage.Piece piece) {
        return missing.containsKey(piece.file);
    }

    /** Only the pieces around it stay open. */
    private void tidy(Montage montage, int at) {
        if (open.size() <= 3) return;
        List<Montage.Piece> keep = new ArrayList<>();
        for (int i = at - 1; i <= at + 1; i++) if (i >= 0 && i < montage.pieces.size()) keep.add(montage.pieces.get(i));
        open.entrySet().removeIf(one -> {
            if (keep.contains(one.getKey())) return false;
            one.getValue().close();
            return true;
        });
    }

    /**
     * Gets everything ready for some second.
     *
     * @return whether every picture is the right one, and not just one from close to it
     */
    boolean show(Montage montage, double second, boolean plays) {
        int at = montage.piece(second);
        if (at < 0) return true;
        double start = montage.start(at), end = start + montage.pieces.get(at).seconds();
        double before = montage.change(at - 1) / 2, after = montage.change(at) / 2;
        boolean ready = one(montage, at, second - start, plays);
        if (second < start + before) ready &= one(montage, at - 1, second - start + montage.pieces.get(at - 1).seconds(), plays);
        // The next one is opened a little early, so nothing stops when it comes.
        else if (at + 1 < montage.pieces.size() && (second > end - after || plays && second > end - 0.6)) {
            boolean next = one(montage, at + 1, Math.max(second - end, -after), plays);
            if (second > end - after) ready &= next;
        }
        tidy(montage, at);
        return ready;
    }

    private boolean one(Montage montage, int at, double into, boolean plays) {
        Montage.Piece piece = montage.pieces.get(at);
        Reeling reeling = reeling(montage, piece);
        if (reeling == null) return true;
        reeling.grade(piece.grade);
        return reeling.show(piece.source(into), plays ? piece.reversed ? -Strip.AHEAD : Strip.AHEAD : 0);
    }

    /** Draws what was made ready into a place of the glass, and nothing next to it. */
    void draw(Canvas c, Montage montage, double second, float x, float y, float wide, float high) {
        c.clip(y, y + high);
        c.sides(x, x + wide);
        c.rect(x, y, wide, high, 0xFF000000);
        int at = montage.piece(second);
        if (at >= 0) {
            double start = montage.start(at), end = start + montage.pieces.get(at).seconds(), before = montage.change(at - 1) / 2, after = montage.change(at) / 2;
            if (second < start + before) change(c, montage, at - 1, (float) ((second - start) / before / 2 + 0.5), x, y, wide, high);
            else if (second > end - after) change(c, montage, at, (float) ((second - end) / after / 2 + 0.5), x, y, wide, high);
            else piece(c, montage.pieces.get(at), x, y, wide, high, 1, 1);
        }
        for (Montage.Words words : montage.words) if (words.at(second)) words(c, words, x, y, wide, high);
        c.sides(Canvas.X, Canvas.RIGHT);
        c.clip();
    }

    /** @param part how much of the way from one piece to the next is done */
    private void change(Canvas c, Montage montage, int at, float part, float x, float y, float wide, float high) {
        Montage.Piece from = montage.pieces.get(at), to = montage.pieces.get(at + 1);
        float soft = part * part * (3 - 2 * part);
        switch (from.change) {
            case FADE -> {
                piece(c, from, x, y, wide, high, 1, 1);
                piece(c, to, x, y, wide, high, 1, soft);
            }
            case SLIDE -> {
                piece(c, from, x - wide * soft, y, wide, high, 1, 1);
                piece(c, to, x + wide * (1 - soft), y, wide, high, 1, 1);
            }
            case ZOOM -> {
                piece(c, from, x, y, wide, high, 1 + soft * 0.9F, 1);
                piece(c, to, x, y, wide, high, 1.6F - 0.6F * soft, soft);
            }
            case BLACK -> {
                piece(c, part < 0.5F ? from : to, x, y, wide, high, 1, 1);
                c.rect(x, y, wide, high, Math.round(255 * (1 - Math.abs(2 * part - 1))) << 24);
            }
            default -> piece(c, part < 0.5F ? from : to, x, y, wide, high, 1, 1);
        }
    }

    private void piece(Canvas c, Montage.Piece piece, float x, float y, float wide, float high, float closer, float light) {
        Reeling reeling = open.get(piece);
        GpuTextureView view = reeling == null ? null : reeling.view();
        if (view == null) return;
        float shape = reeling.shape(), room = wide / high, w = shape > room == piece.fills ? high * shape : wide, h = w / shape;
        w *= closer;
        h *= closer;
        // A little over the edge, as they're drawn soft.
        float over = piece.fills || closer > 1 ? 0.15F : 0;
        c.image(view, FilterMode.LINEAR, x + (wide - w) / 2 - over, y + (high - h) / 2 - over, w + 2 * over, h + 2 * over, 0, 0, 0, 1, 1, Math.round(255 * light) << 24 | 0xFFFFFF);
    }

    // ---------------------------------------------------------------- words

    static OrderedText text(int font, String text) {
        return font < LETTERS.length ? LETTERS[Math.max(0, font)].of(text) : Text.literal(text).asOrderedText();
    }

    private static List<OrderedText> lines(Montage.Words words) {
        List<OrderedText> all = new ArrayList<>();
        // About as many letters as fit next to each other at the usual size.
        for (String line : words.text.split("\n")) {
            if (words.font < LETTERS.length) all.addAll(LETTERS[Math.max(0, words.font)].wrap(line, 118));
            else all.addAll(MinecraftClient.getInstance().textRenderer.wrapLines(Text.literal(line), 118));
        }
        return all;
    }

    /** How large the words are: half their width and half their height, for a picture that's this wide. */
    static float[] room(Montage.Words words, float wide) {
        float size = words.size * wide / 140, most = 0;
        List<OrderedText> lines = lines(words);
        for (OrderedText line : lines) most = Math.max(most, Letters.width(line));
        return new float[]{most * size / 2 + 3 * size, lines.size() * 9.4F * size / 2 + 1.5F * size};
    }

    static void words(Canvas c, Montage.Words words, float x, float y, float wide, float high) {
        float size = words.size * wide / 140, middle = x + words.x * wide, line = 9.4F * size;
        List<OrderedText> lines = lines(words);
        float top = y + words.y * high - lines.size() * line / 2 + 1.2F * size;
        for (OrderedText one : lines) {
            float half = Letters.width(one) * size / 2;
            if (words.box) c.box(middle - half - 4 * size, top - 2.6F * size, 2 * half + 8 * size, line + 2.8F * size, 2.6F * size, Canvas.on(words.color) == Canvas.WHITE ? 0xF2FFFFFF : 0xB8000000);
            else c.text(one, middle - half + 0.55F * size, top + 0.55F * size, size, 0x73000000);
            c.text(one, middle - half, top, size, words.color);
            top += line;
        }
    }

    /** Some file that wasn't there may have come back. */
    void look() {
        missing.clear();
    }

    @Override
    public void close() {
        open.values().forEach(Reeling::close);
        open.clear();
    }
}
