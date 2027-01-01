package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.texture.NativeImage;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.function.Consumer;

/** Picks a picture for what somebody or a group looks like: first which one, and then which part of it goes into the circle. */
final class FaceChoice {
    private static final float TOP = Canvas.TOP + 2, FROM = TOP + 14, ROUND = 31, MIDDLE = 75, CLOSEST = 8;
    private final Phone phone;
    private final Grid grid;
    private final Consumer<NativeImage> then;
    private final boolean computer;
    private boolean open;
    private final Pull pull = new Pull(), frame = new Pull();
    /** The one that's being moved into the circle, and what's in the middle of that. */
    private @Nullable Path picked, shown;
    private float zoom = 1, x = 0.5F, y = 0.5F;
    private final Vector2f last = new Vector2f();
    private boolean working;

    FaceChoice(Phone phone, Consumer<NativeImage> then) {
        this(phone, true, then);
    }

    /** @param computer whether there's a way to bring some from the computer
     *  @param then gets the square around the circle, and closes it */
    FaceChoice(Phone phone, boolean computer, Consumer<NativeImage> then) {
        this.phone = phone;
        this.computer = computer;
        this.then = then;
        grid = new Grid(phone, FROM, Pose.HOME + 2);
    }

    void open() {
        phone.photos.refresh();
        open = true;
        picked = null;
        working = false;
    }

    boolean close() {
        if (picked != null) {
            picked = null;
            return true;
        }
        boolean was = open;
        open = false;
        return was;
    }

    void shut() {
        open = false;
        picked = null;
    }

    boolean covers() {
        return open || pull.part > 0;
    }

    // ---------------------------------------------------------------- the finger

    boolean touches() {
        return picked != null;
    }

    void down(Vector2f at) {
        last.set(at);
    }

    void drag(Vector2f at) {
        Photos.Shown photo = picked == null ? null : phone.photos.large(picked);
        if (photo != null) {
            float[] size = size(photo);
            x -= (at.x - last.x) / size[0];
            y -= (at.y - last.y) / size[1];
            inside(size);
        }
        last.set(at);
    }

    void slide(float by) {
        if (picked == null) {
            grid.slide(by);
            return;
        }
        Photos.Shown photo = phone.photos.large(picked);
        if (photo == null) return;
        zoom = Within.of(zoom * (float) Math.pow(1.1, -by / 14), 1, CLOSEST);
        inside(size(photo));
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (picked != null || down < 0 || from.y < TOP || from.y > FROM && grid.scroll.at > 0) return null;
        return Page.sheet(pull, Canvas.BOTTOM - TOP, stays -> open = stays);
    }

    /** How large all of it is on the glass. */
    private float[] size(Photos.Shown photo) {
        float by = 2 * ROUND * zoom / Math.min(photo.width(), photo.height());
        return new float[]{photo.width() * by, photo.height() * by};
    }

    /** The circle is always full. */
    private void inside(float[] size) {
        x = Within.of(x, ROUND / size[0], 1 - ROUND / size[0]);
        y = Within.of(y, ROUND / size[1], 1 - ROUND / size[1]);
    }

    private void done() {
        Path from = picked;
        if (from == null || working) return;
        working = true;
        float close = zoom, atX = x, atY = y;
        phone.photos.now(from, 2048, new Grade(), image -> {
            working = false;
            if (image == null) return;
            try (image) {
                int wide = image.getWidth(), high = image.getHeight(), side = Math.max(1, Math.round(Math.min(wide, high) / close));
                NativeImage face = new NativeImage(Faces.PHOTO, Faces.PHOTO, false);
                image.resizeSubRectTo(Within.of(Math.round(atX * wide - side / 2F), 0, wide - side), Within.of(Math.round(atY * high - side / 2F), 0, high - side), side, side, face);
                then.accept(face);
            }
            shut();
        });
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        frame.go(picked != null, seconds * 18);
        if (picked != null) shown = picked;
        if (pull.part <= 0) return;
        Sheets.draw(c, pull.part, TOP, this::shut, () -> {
            c.clip(FROM, Canvas.BOTTOM);
            grid.show(phone.photos.pictures());
            grid.draw(c, null, false, photo -> {
                picked = photo;
                zoom = 1;
                x = y = 0.5F;
            });
            c.clip();
            if (grid.all().isEmpty()) c.lines(Canvas.say("no_photos"), 80, 0.5F, Canvas.SOFT);
            float line = TOP + 7;
            c.boldCentered(Canvas.say("choose_photo"), Canvas.MIDDLE, line - 1.7F, 0.5F, Canvas.INK);
            c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8.4F, line, 9, this::shut);
            if (computer) c.glassMark(Canvas.Mark.PLUS, Canvas.RIGHT - 8.4F, line, 9, phone.photos::choose);
        });
        if (frame.part > 0.01F && shown != null) frame(c, shown);
    }

    private void frame(Canvas c, Path which) {
        int light = Math.round(255 * frame.part) << 24;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, light);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> {
        });
        Photos.Shown photo = phone.photos.large(which);
        if (photo != null) {
            float[] size = size(photo);
            float left = Canvas.MIDDLE - x * size[0], top = MIDDLE - y * size[1];
            var view = PhotosPage.view(photo);
            var smooth = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
            c.tile(view, smooth, light | 0x5A5A5A, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, left, top, left + size[0], top + size[1], 0, 0, 1, 1);
            c.tile(view, smooth, light | 0xFFFFFF, Canvas.MIDDLE - ROUND, MIDDLE - ROUND, 2 * ROUND, 2 * ROUND, ROUND, left, top, left + size[0], top + size[1], 0, 0, 1, 1);
        }
        c.boldCentered(Canvas.say("move_and_scale"), Canvas.MIDDLE, Canvas.TOP + 5, 0.5F, light | 0xFFFFFF);
        float y = Canvas.END - 13, wide = (Canvas.WIDTH - 11) / 2F;
        c.button(Canvas.say("cancel"), Canvas.X + 4, y, wide, 11, 0xFF343438, () -> picked = null);
        c.button(Canvas.say("choose"), Canvas.X + 7 + wide, y, wide, 11, Canvas.BLUE, this::done);
    }
}
