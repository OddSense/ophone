package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.NativeImage;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Changes a photo: its light and colors, ready-made looks, and what's cut off. A smaller copy is worked out again on another thread with every change,
 * and the photo itself only once somebody's done.
 */
final class Retouch {
    enum Mode {
        /** Only for a portrait. */
        PORTRAIT(Canvas.Mark.CUBE), ADJUST(Canvas.Mark.OPTIONS), FILTERS(Canvas.Mark.FILTER), CROP(Canvas.Mark.CROP);

        final Canvas.Mark mark;

        Mode(Canvas.Mark mark) {
            this.mark = mark;
        }
    }

    private enum Grab { NOTHING, PICTURE, FRAME, CHOICES, RULER }

    /** What the frame's shape can be, wide for high. Zero is whatever somebody wants. */
    private record Shape(String key, float wide) {
    }

    private static final Shape[] SHAPES = {new Shape("shape.free", 0), new Shape("shape.original", -1), new Shape("shape.square", 1), new Shape("3:4", 0.75F), new Shape("9:16", 0.5625F), new Shape("4:3", 4 / 3F), new Shape("16:9", 16 / 9F)};
    private static final float PICTURE = 28, PICTURE_END = 107, NAME = 110.4F, CHOICES = 120.5F, RULER = 131.5F, KEYS = 145.2F, KNOB = 13, FILTER = 12.4F, TICK = 1.55F;
    private static final int WIDTH = 600;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone editing");
        thread.setDaemon(true);
        return thread;
    });

    private final Phone phone;
    private final Path photo;
    private final Runnable leave;
    private final Edit edit, first;
    private final List<Edit> history = new ArrayList<>();
    private int now;
    private Mode mode = Mode.ADJUST;
    private Grade.Knob knob = Grade.Knob.EXPOSURE;
    /** Where the row of knobs or filters is on its way to the one that's chosen. */
    private float row;
    private Shape shape = SHAPES[0];
    /** How it was taken if it's a portrait, and what changes that. */
    private final @Nullable Portrait portrait;
    private final LightWheel wheel = new LightWheel();
    private final Opening opening = new Opening();

    /** What it was made of. The soft one is only made again when that's what has changed. */
    private @Nullable Depth depth;
    private @Nullable NativeImage soft;
    private Portrait.@Nullable Style softness;
    private @Nullable NativeImage source;
    private final Slate proof = new Slate();
    private final Slate[] looks = new Slate[Grade.Filter.values().length];
    private @Nullable Edit asked, made;
    private boolean busy, closed, saving, before;
    private long pressed;

    private final Choices menu = new Choices();
    private Grab grab = Grab.NOTHING;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean moved;
    private float from;
    /** Which sides of the frame come along with the finger, and where they were. */
    private int sideX, sideY;
    private final float[] frame = new float[4], shown = new float[4];

    Retouch(Phone phone, Path photo, Runnable leave) {
        this.phone = phone;
        this.photo = photo;
        this.leave = leave;
        Edit known = phone.photos.facts.of(photo).edit;
        edit = known == null ? new Edit() : known.copy();
        first = edit.copy();
        history.add(edit.copy());
        portrait = phone.photos.facts.of(photo).portrait;
        if (portrait != null) mode = Mode.PORTRAIT;
        phone.photos.original(photo, WIDTH, image -> {
            if (closed || image == null) {
                if (image != null) image.close();
                if (!closed) leave();
                return;
            }
            source = image;
            looks(image);
        });
    }

    void close() {
        if (closed) return;
        closed = true;
        proof.close();
        for (Slate one : looks) if (one != null) one.close();
        if (!busy) let();
    }

    private void let() {
        if (source != null) source.close();
        if (soft != null) soft.close();
        source = soft = null;
    }

    private Portrait.Style style(Edit of) {
        return of.portrait != null ? of.portrait : portrait == null ? Portrait.Style.USUAL : portrait.style();
    }

    private void style(Portrait.Style to) {
        // The way it was taken is no change.
        edit.portrait = portrait == null || to.equals(portrait.style()) ? null : to;
    }

    /** What the other changes start from. It's only called on the thread for that. */
    private NativeImage base(NativeImage sharp, Edit how) {
        Portrait.Style style = style(how);
        if (portrait == null || !style.on()) return sharp;
        if (depth == null) {
            Depth read = phone.photos.depth(photo);
            // Each number of it is still a real distance, only fewer of them.
            depth = read == null ? null : read.fit(sharp.getWidth(), sharp.getHeight());
        }
        if (depth == null) return sharp;
        if (soft == null || !style.equals(softness)) {
            if (soft != null) soft.close();
            soft = Bokeh.make(sharp, depth, portrait, style);
            softness = style;
        }
        return soft;
    }

    private void leave() {
        close();
        leave.run();
    }

    boolean back() {
        if (menu.close() || saving) return true;
        leave();
        return true;
    }

    // ---------------------------------------------------------------- the picture

    /** Every filter on a very small one of it. */
    private void looks(NativeImage image) {
        Grade.Filter[] all = Grade.Filter.values();
        Edit how = edit.copy();
        busy = true;
        WORK.execute(() -> {
            NativeImage small = Photos.shrink(base(image, how), 90);
            List<NativeImage> done = new ArrayList<>();
            for (Grade.Filter filter : all) {
                NativeImage one = new NativeImage(small.getWidth(), small.getHeight(), false);
                one.copyFrom(small);
                Grade grade = new Grade();
                grade.filter = filter;
                grade.apply(one.imageId(), one.getWidth(), one.getHeight());
                done.add(one);
            }
            small.close();
            MinecraftClient.getInstance().execute(() -> {
                for (int i = 0; i < all.length; i++) {
                    if (!closed) {
                        looks[i] = new Slate();
                        looks[i].put(done.get(i));
                    }
                    done.get(i).close();
                }
                free();
            });
        });
    }

    private void free() {
        busy = false;
        if (closed) let();
    }

    /** What should be on the glass now. While it's cut, all of it shows. */
    private Edit wanted() {
        Edit want = edit.copy();
        if (mode == Mode.CROP) {
            want.left = want.top = 0;
            want.right = want.bottom = 1;
        } else if (before) want.grade = new Grade();
        return want;
    }

    private void prove() {
        Edit want = wanted();
        if (source == null || busy || closed || asked != null && asked.same(want)) return;
        asked = want;
        busy = true;
        NativeImage of = source;
        WORK.execute(() -> {
            NativeImage image = want.make(base(of, want));
            MinecraftClient.getInstance().execute(() -> {
                if (!closed) {
                    proof.put(image);
                    made = want;
                }
                image.close();
                free();
            });
        });
    }

    // ---------------------------------------------------------------- changes

    private void done() {
        if (history.get(now).same(edit)) return;
        while (history.size() > now + 1) history.removeLast();
        history.add(edit.copy());
        now++;
    }

    private void step(int by) {
        int to = now + by;
        if (to < 0 || to >= history.size()) return;
        now = to;
        take(history.get(now));
    }

    private void take(Edit other) {
        Edit copy = other.copy();
        edit.grade = copy.grade;
        edit.turns = copy.turns;
        edit.mirrored = copy.mirrored;
        edit.lean = copy.lean;
        edit.left = copy.left;
        edit.top = copy.top;
        edit.right = copy.right;
        edit.bottom = copy.bottom;
        edit.portrait = copy.portrait;
    }

    private void save() {
        if (saving) return;
        if (edit.same(first)) {
            leave();
            return;
        }
        saving = true;
        phone.photos.edit(photo, edit, () -> {
            if (!closed) leave();
        });
    }

    private void turn() {
        float left = edit.left, top = edit.top, right = edit.right, bottom = edit.bottom;
        edit.left = 1 - bottom;
        edit.top = left;
        edit.right = 1 - top;
        edit.bottom = right;
        edit.turns = Math.floorMod(edit.turns + (edit.mirrored ? -1 : 1), 4);
        if (shape.wide > 0) shape(shape);
        done();
    }

    private void mirror() {
        float left = edit.left;
        edit.left = 1 - edit.right;
        edit.right = 1 - left;
        edit.mirrored = !edit.mirrored;
        edit.lean = -edit.lean;
        done();
    }

    /** How wide all of it is for its height. */
    private float whole() {
        return source == null ? 1 : edit.shape((float) source.getWidth() / source.getHeight());
    }

    private float wide(Shape of) {
        return of.wide < 0 ? whole() : of.wide;
    }

    /** The largest frame of that shape, in the middle of what's left now. */
    private void shape(Shape to) {
        shape = to;
        if (to.wide == 0) return;
        float want = wide(to) / whole(), wide = Math.min(1, want), high = wide / want, x = (edit.left + edit.right) / 2, y = (edit.top + edit.bottom) / 2;
        x = Within.of(x, wide / 2, 1 - wide / 2);
        y = Within.of(y, high / 2, 1 - high / 2);
        edit.left = Math.max(0, x - wide / 2);
        edit.right = Math.min(1, x + wide / 2);
        edit.top = Math.max(0, y - high / 2);
        edit.bottom = Math.min(1, y + high / 2);
        done();
    }

    private void auto() {
        if (source == null) return;
        Grade better = Grade.better(source.imageId(), source.getWidth(), source.getHeight());
        better.filter = edit.grade.filter;
        edit.grade = better;
        done();
    }

    // ---------------------------------------------------------------- the finger

    boolean touches(Vector2f at) {
        return !menu.isOpen() && !saving && at.y > PICTURE - 3 && at.y < RULER + 6;
    }

    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        moved = false;
        pressed = net.minecraft.util.Util.getMeasuringTimeMs();
        if (mode == Mode.PORTRAIT && at.y > NAME + 2) {
            grab = Opening.has(at, RULER) ? Grab.RULER : Grab.CHOICES;
            if (grab == Grab.RULER) opening.down(style(edit).f());
            else wheel.down();
        } else if (at.y > RULER - 5.5F && mode != Mode.FILTERS) {
            grab = Grab.RULER;
            from = mode == Mode.CROP ? edit.lean : edit.grade.get(knob);
        } else if (at.y > NAME + 2 && mode != Mode.CROP) {
            grab = Grab.CHOICES;
            from = row;
        } else if (at.y > PICTURE_END + 1.5F) grab = Grab.NOTHING;
        else if (mode == Mode.CROP) frame(at);
        else {
            grab = Grab.PICTURE;
            before = true;
        }
    }

    /** Takes a corner or a side of the frame, or all of it. */
    private void frame(Vector2f at) {
        float left = shown[0] + shown[2] * edit.left, right = shown[0] + shown[2] * edit.right, top = shown[1] + shown[3] * edit.top, bottom = shown[1] + shown[3] * edit.bottom, near = 5.5F;
        grab = at.x > left - near && at.x < right + near && at.y > top - near && at.y < bottom + near ? Grab.FRAME : Grab.NOTHING;
        sideX = Math.abs(at.x - left) < Math.min(near, (right - left) / 3) ? -1 : Math.abs(at.x - right) < Math.min(near, (right - left) / 3) ? 1 : 0;
        sideY = Math.abs(at.y - top) < Math.min(near, (bottom - top) / 3) ? -1 : Math.abs(at.y - bottom) < Math.min(near, (bottom - top) / 3) ? 1 : 0;
        frame[0] = edit.left;
        frame[1] = edit.top;
        frame[2] = edit.right;
        frame[3] = edit.bottom;
    }

    void drag(Vector2f at) {
        if (!moved && at.distance(start) > 1.5F) moved = true;
        if (!moved) return;
        float right = at.x - start.x;
        if (mode == Mode.PORTRAIT && (grab == Grab.RULER || grab == Grab.CHOICES)) {
            if (grab == Grab.CHOICES) {
                Portrait.Light light = wheel.drag(right);
                if (portrait.person()) style(style(edit).light(light).on(true));
            }
            else style(style(edit).f(opening.drag(right)).on(true));
            last.set(at);
            return;
        }
        switch (grab) {
            case RULER -> {
                if (mode == Mode.CROP) edit.lean = Math.clamp(Math.round((from - right / TICK) * 2) / 2F, -45, 45);
                else edit.grade.set(knob, Math.round((from - right / TICK * 0.05F) * 100) / 100F);
            }
            case CHOICES -> row = Within.of(from - right / (mode == Mode.ADJUST ? KNOB : FILTER + 1.4F), -0.4F, most() + 0.4F);
            case FRAME -> move((at.x - start.x) / shown[2], (at.y - start.y) / shown[3]);
            default -> {
            }
        }
        last.set(at);
    }

    private void move(float right, float down) {
        float least = 0.08F;
        if (sideX == 0 && sideY == 0) {
            right = Within.of(right, -frame[0], 1 - frame[2]);
            down = Within.of(down, -frame[1], 1 - frame[3]);
            edit.left = frame[0] + right;
            edit.right = frame[2] + right;
            edit.top = frame[1] + down;
            edit.bottom = frame[3] + down;
            return;
        }
        float left = frame[0], top = frame[1], to = frame[2], bottom = frame[3];
        if (sideX < 0) left = Within.of(left + right, 0, to - least);
        if (sideX > 0) to = Within.of(to + right, left + least, 1);
        if (sideY < 0) top = Within.of(top + down, 0, bottom - least);
        if (sideY > 0) bottom = Within.of(bottom + down, top + least, 1);
        if (shape.wide != 0) {
            // The side that wasn't taken follows, from the opposite corner on.
            float want = wide(shape) / whole(), wide = to - left, high = bottom - top;
            if (sideX == 0) wide = high * want;
            else if (sideY == 0) high = wide / want;
            else if (wide / high > want) high = wide / want;
            else wide = high * want;
            float roomX = sideX < 0 ? to : 1 - left, roomY = sideY < 0 ? bottom : 1 - top, less = Math.min(1, Math.min(roomX / wide, roomY / high));
            wide *= less;
            high *= less;
            if (sideX < 0) left = to - wide;
            else to = left + wide;
            if (sideY < 0) top = bottom - high;
            else bottom = top + high;
        }
        edit.left = Math.max(0, left);
        edit.right = Math.min(1, to);
        edit.top = Math.max(0, top);
        edit.bottom = Math.min(1, bottom);
    }

    private int most() {
        return mode == Mode.ADJUST ? Grade.Knob.values().length : Grade.Filter.values().length - 1;
    }

    void up(Vector2f at) {
        Grab was = grab;
        grab = Grab.NOTHING;
        before = false;
        if (mode == Mode.PORTRAIT) {
            Portrait.Style style = style(edit);
            if (was == Grab.CHOICES && portrait.person()) style(style.light(wheel.up(at, style.light())).on(true));
            else if (was == Grab.CHOICES) wheel.up(at, style.light());
            if (was != Grab.PICTURE) done();
            return;
        }
        if (was == Grab.CHOICES) {
            float step = mode == Mode.ADJUST ? KNOB : FILTER + 1.4F;
            choose(moved ? Math.round(row) : Math.round(row + (at.x - Canvas.MIDDLE) / step), !moved);
        }
        if (was == Grab.RULER || was == Grab.FRAME) done();
    }

    private void choose(int at, boolean tapped) {
        at = Within.of(at, 0, most());
        if (mode == Mode.FILTERS) {
            edit.grade.filter = Grade.Filter.values()[at];
            done();
            return;
        }
        // The first one is the wand, which only does something when it's pressed.
        if (at == 0) {
            if (tapped) auto();
            return;
        }
        Grade.Knob to = Grade.Knob.values()[at - 1];
        if (to == knob && tapped && edit.grade.get(knob) != 0) {
            edit.grade.set(knob, 0);
            done();
        }
        knob = to;
    }

    void wheel(Vector2f at, double down) {
        if (menu.isOpen() || saving) return;
        if (mode == Mode.PORTRAIT) {
            Portrait.Style style = style(edit);
            if (Math.abs(down) > 0.3) style((Opening.has(at, RULER) || !portrait.person() ? style.f(Opening.next(style.f(), down > 0 ? 1 : -1)) : style.light(LightWheel.next(style.light(), down > 0 ? 1 : -1))).on(true));
        } else if (mode == Mode.CROP) edit.lean = Math.clamp(edit.lean - (float) down * 0.5F, -45, 45);
        else if (mode == Mode.FILTERS) {
            if (Math.abs(down) > 0.4) choose(edit.grade.filter.ordinal() + (down > 0 ? 1 : -1), false);
            return;
        } else edit.grade.set(knob, edit.grade.get(knob) - (float) down * 0.02F);
        done();
    }

    boolean key(KeyInput input) {
        if (input.isEnter()) save();
        else if (input.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_Z && input.hasCtrlOrCmd()) step(input.hasShift() ? 1 : -1);
        else return false;
        return true;
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        prove();
        picture(c);
        switch (mode) {
            case PORTRAIT -> portrait(c, seconds);
            case ADJUST -> knobs(c, seconds);
            case FILTERS -> filters(c, seconds);
            case CROP -> crop(c);
        }
        above(c);
        modes(c);
        if (menu.shows()) menu.draw(c, seconds);
        if (!saving) return;
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> {
        });
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x73000000);
        c.boldCentered(Canvas.say("saving"), Canvas.MIDDLE, 66, 0.5F, Canvas.WHITE);
    }

    private void picture(Canvas c) {
        GpuTextureView view = proof.view();
        boolean crops = mode == Mode.CROP;
        float side = crops ? 7 : 3, room = Canvas.WIDTH - 2 * side, tall = PICTURE_END - PICTURE - (crops ? 6 : 0), shape;
        Photos.Shown still = null;
        if (view == null) {
            still = phone.photos.large(photo);
            if (still == null) still = phone.photos.small(photo);
            if (still == null) return;
            shape = (float) still.width() / still.height();
        } else shape = proof.shape();
        float wide = Math.min(room, tall * shape), high = wide / shape, x = Canvas.MIDDLE - wide / 2, y = (PICTURE + PICTURE_END) / 2 - high / 2;
        shown[0] = x;
        shown[1] = y;
        shown[2] = wide;
        shown[3] = high;
        if (view != null) c.image(view, FilterMode.LINEAR, x, y, wide, high, 0, 0, 0, 1, 1);
        else PhotosPage.picture(c, still, x, y, wide, high, 0);
        if (before && net.minecraft.util.Util.getMeasuringTimeMs() - pressed > 150) {
            float room2 = c.boldWidth(Canvas.say("original")) * 0.33F + 6;
            c.box(Canvas.MIDDLE - room2 / 2, y + 2, room2, 5.4F, 2.7F, 0x99000000);
            c.boldCentered(Canvas.say("original"), Canvas.MIDDLE, y + 3.5F, 0.33F, Canvas.WHITE);
        }
        // Until the new picture is there, the frame would be on the old one.
        if (crops && made != null && made.left == 0 && made.right == 1 && made.top == 0 && made.bottom == 1 && made.turns == edit.turns) frame(c, x, y, wide, high);
    }

    private void frame(Canvas c, float x, float y, float wide, float high) {
        float left = x + wide * edit.left, right = x + wide * edit.right, top = y + high * edit.top, bottom = y + high * edit.bottom;
        int shade = grab == Grab.FRAME ? 0x73000000 : 0xA6000000;
        c.rect(x, y, wide, top - y, shade);
        c.rect(x, bottom, wide, y + high - bottom, shade);
        c.rect(x, top, left - x, bottom - top, shade);
        c.rect(right, top, x + wide - right, bottom - top, shade);
        float thin = 0.22F, thick = 0.75F, corner = Math.min(6, Math.min(right - left, bottom - top) / 3);
        c.rect(left, top, right - left, thin, 0xCCFFFFFF);
        c.rect(left, bottom - thin, right - left, thin, 0xCCFFFFFF);
        c.rect(left, top, thin, bottom - top, 0xCCFFFFFF);
        c.rect(right - thin, top, thin, bottom - top, 0xCCFFFFFF);
        if (grab == Grab.FRAME || grab == Grab.RULER) for (int i = 1; i < 3; i++) {
            c.rect(left + (right - left) * i / 3 - 0.08F, top, 0.16F, bottom - top, 0x80FFFFFF);
            c.rect(left, top + (bottom - top) * i / 3 - 0.08F, right - left, 0.16F, 0x80FFFFFF);
        }
        for (int i = 0; i < 4; i++) {
            boolean r = i % 2 == 1, b = i > 1;
            float cx = r ? right : left - thick, cy = b ? bottom : top - thick;
            c.rect(r ? right + thick - corner : left - thick, cy, corner, thick, Canvas.WHITE);
            c.rect(cx, b ? bottom + thick - corner : top - thick, thick, corner, Canvas.WHITE);
        }
        c.rect((left + right) / 2 - corner / 2, top - thick, corner, thick, Canvas.WHITE);
        c.rect((left + right) / 2 - corner / 2, bottom, corner, thick, Canvas.WHITE);
        c.rect(left - thick, (top + bottom) / 2 - corner / 2, thick, corner, Canvas.WHITE);
        c.rect(right, (top + bottom) / 2 - corner / 2, thick, corner, Canvas.WHITE);
    }

    /** Glass over black, which is just gray. */
    private static void pane(Canvas c, float x, float y, float wide, float high, int color) {
        c.box(x, y, wide, high, high / 2, color);
        c.rim(x, y, wide, high, high / 2, 0.5F);
    }

    private static final int PANE = 0xFF242427, LIT = 0xFF3A3A3E;

    private void above(Canvas c) {
        float y = Canvas.TOP + 5.6F;
        boolean changed = !edit.same(first), revert = !changed && !first.plain();
        boolean lit = c.lit(c.spot(Canvas.X + 2.5F, y - 5.5F, 11, 11, this::leave));
        pane(c, Canvas.X + 3.3F, y - 4.7F, 9.4F, 9.4F, lit ? LIT : PANE);
        c.mark(Canvas.Mark.CROSS, Canvas.X + 8 - 2.5F, y - 2.5F, 5, Canvas.WHITE);
        if (revert) {
            String text = Canvas.say("revert");
            float wide = c.boldWidth(text) * 0.42F + 7, x = Canvas.RIGHT - 3.3F - wide;
            lit = c.lit(c.spot(x, y - 5.5F, wide, 11, () -> {
                take(new Edit());
                save();
            }));
            pane(c, x, y - 4.7F, wide, 9.4F, lit ? LIT : PANE);
            c.boldCentered(text, x + wide / 2, y - 3.5F * 0.42F, 0.42F, Canvas.RED);
        } else {
            lit = c.lit(c.spot(Canvas.RIGHT - 13.5F, y - 5.5F, 11, 11, this::save));
            pane(c, Canvas.RIGHT - 12.7F, y - 4.7F, 9.4F, 9.4F, changed ? lit ? 0xFFFFE34D : 0xFFFFD60A : PANE);
            c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 8 - 2.7F, y - 2.7F, 5.4F, changed ? Canvas.BLACK : 0xFF77777C);
        }
        if (history.size() < 2) {
            c.boldCentered(Canvas.say("edit." + mode.name().toLowerCase(Locale.ROOT)), Canvas.MIDDLE, y - 3.5F * 0.46F, 0.46F, Canvas.WHITE);
            return;
        }
        pane(c, Canvas.MIDDLE - 10, y - 4.7F, 20, 9.4F, PANE);
        step(c, Canvas.Mark.UNDO, Canvas.MIDDLE - 5, y, now > 0, -1);
        step(c, Canvas.Mark.REDO, Canvas.MIDDLE + 5, y, now < history.size() - 1, 1);
    }

    private void step(Canvas c, Canvas.Mark mark, float middle, float y, boolean on, int by) {
        boolean lit = on && c.lit(c.spot(middle - 5, y - 5, 10, 10, () -> step(by)));
        c.mark(mark, middle - 2.6F, y - 2.6F, 5.2F, on ? lit ? 0xFFC8C8CC : Canvas.WHITE : 0xFF606066);
    }

    private void modes(Canvas c) {
        // The first one isn't there for every photo.
        int skip = portrait == null ? 1 : 0, count = Mode.values().length - skip;
        float part = count > 3 ? 15.6F : 17, wide = part * count, x = Canvas.MIDDLE - wide / 2;
        pane(c, x - 0.8F, KEYS - 6, wide + 1.6F, 12, PANE);
        for (Mode one : Mode.values()) {
            if (one.ordinal() < skip) continue;
            boolean on = one == mode, lit = c.lit(c.spot(x, KEYS - 6, part, 12, () -> {
                mode = one;
                row = one == Mode.FILTERS ? edit.grade.filter.ordinal() : knob.ordinal() + 1;
            }));
            if (on || lit) c.box(x, KEYS - 5.2F, part, 10.4F, 5.2F, on ? 0x33FFFFFF : 0x1AFFFFFF);
            c.mark(one.mark, x + part / 2 - 2.6F, KEYS - 4.6F, 5.2F, on ? Canvas.YELLOW : Canvas.WHITE);
            c.boldCentered(Canvas.say("edit." + one.name().toLowerCase(Locale.ROOT)), x + part / 2, KEYS + 1.5F, 0.28F, on ? Canvas.YELLOW : Canvas.WHITE);
            x += part;
        }
    }

    // ---------------------------------------------------------------- what can be changed

    private void title(Canvas c, String text) {
        c.boldCentered(text, Canvas.MIDDLE, NAME, 0.36F, Canvas.SOFT);
    }

    /** The light and how soft it is, and whether it's a portrait at all. */
    private void portrait(Canvas c, float seconds) {
        Portrait.Style style = style(edit);
        title(c, portrait.light(style).title());
        if (portrait.person()) wheel.draw(c, style.light(), CHOICES, seconds, true);
        opening.draw(c, style.f(), portrait.style().f(), RULER, seconds);
        c.boldCentered(Portrait.label(style.f()), Canvas.MIDDLE, RULER - 6.2F, 0.34F, style.on() ? Canvas.YELLOW : Canvas.SOFT);
        String text = Canvas.say("portrait_badge");
        float size = 0.32F, wide = c.boldWidth(text) * size + 9, x = Canvas.MIDDLE - wide / 2, y = shown[1] + 5.4F;
        boolean lit = c.lit(c.spot(x - 1, y - 4, wide + 2, 8, () -> {
            style(style.on(!style.on()));
            done();
        }));
        c.box(x, y - 2.8F, wide, 5.6F, 2.8F, style.on() ? lit ? 0xFFFFE34D : 0xFFFFD60A : lit ? LIT : 0xB3242427);
        int color = style.on() ? Canvas.BLACK : Canvas.WHITE;
        c.mark(Canvas.Mark.CUBE, x + 1.8F, y - 1.9F, 3.8F, color);
        c.bold(text, x + 6.6F, y - 3.5F * size + 0.05F, size, color);
    }

    private void knobs(Canvas c, float seconds) {
        Grade.Knob[] all = Grade.Knob.values();
        if (grab != Grab.CHOICES || !moved) row = Phone.toward(row, knob.ordinal() + 1, seconds * 14);
        title(c, knob.title());
        for (int i = 0; i <= all.length; i++) {
            float middle = Canvas.MIDDLE + (i - row) * KNOB, far = Math.abs(middle - Canvas.MIDDLE);
            if (far > Canvas.WIDTH / 2F + 6) continue;
            int white = Math.round(255 * (1 - 0.6F * Math.min(1, Math.max(0, far - 6) / 30))) << 24 | 0xFFFFFF;
            float value = i == 0 ? 0 : edit.grade.get(all[i - 1]);
            boolean on = i > 0 && all[i - 1] == knob;
            c.disc(middle, CHOICES, 5.2F, 0xFF4A4A4F);
            c.disc(middle, CHOICES, 4.8F, Canvas.BLACK);
            if (value != 0) ring(c, middle, CHOICES, 5, value > 0 ? Canvas.YELLOW : Canvas.WHITE, Math.abs(value), value < 0 ? -1 : 1);
            if (on && value != 0) c.boldCentered(String.valueOf(Math.round(value * 100)), middle, CHOICES - 3.5F * 0.42F, 0.42F, value > 0 ? Canvas.YELLOW : Canvas.WHITE);
            else c.mark(i == 0 ? Canvas.Mark.WAND : all[i - 1].mark, middle - 2.7F, CHOICES - 2.7F, 5.4F, value != 0 ? value > 0 ? Canvas.YELLOW : Canvas.WHITE : white);
        }
        ruler(c, edit.grade.get(knob) * 20, -20, 20, 5);
    }

    /** Part of a circle from its top on, to the right or to the left. */
    private static void ring(Canvas c, float x, float y, float radius, int color, float part, int way) {
        int count = Math.max(1, Math.round(44 * part));
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / 44 * (way == 0 ? 1 : way), b = Math.PI * 2 * (i + 1.05) / 44 * (way == 0 ? 1 : way);
            c.line(x + (float) Math.sin(a) * radius, y - (float) Math.cos(a) * radius, x + (float) Math.sin(b) * radius, y - (float) Math.cos(b) * radius, 0.42F, color);
        }
    }

    /** A line of ticks that moves under a mark in the middle. */
    private void ruler(Canvas c, float at, int least, int most, int large) {
        for (int i = least; i <= most; i++) {
            float x = Canvas.MIDDLE + (i - at) * TICK, far = Math.abs(x - Canvas.MIDDLE);
            if (far > 32) continue;
            int light = Math.round((i % large == 0 ? 235 : 120) * (1 - Math.max(0, far - 14) / 18));
            c.box(x - 0.13F, RULER - 1.6F, 0.26F, 3.2F, 0.13F, light << 24 | 0xFFFFFF);
            if (i == 0 && Math.abs(at) > 0.01F) c.disc(x, RULER - 3, 0.55F, Math.round(255 * (1 - Math.max(0, far - 14) / 18)) << 24 | 0xFFFFFF);
        }
        c.box(Canvas.MIDDLE - 0.25F, RULER - 2.8F, 0.5F, 5.6F, 0.25F, Canvas.YELLOW);
    }

    private void filters(Canvas c, float seconds) {
        Grade.Filter[] all = Grade.Filter.values();
        if (grab != Grab.CHOICES || !moved) row = Phone.toward(row, edit.grade.filter.ordinal(), seconds * 14);
        title(c, edit.grade.filter.title());
        float y = CHOICES + 4.5F;
        for (int i = 0; i < all.length; i++) {
            float middle = Canvas.MIDDLE + (i - row) * (FILTER + 1.4F);
            if (Math.abs(middle - Canvas.MIDDLE) > Canvas.WIDTH / 2F + FILTER) continue;
            boolean on = all[i] == edit.grade.filter;
            float half = FILTER / 2;
            if (on) c.box(middle - half - 0.7F, y - half - 0.7F, FILTER + 1.4F, FILTER + 1.4F, 2.7F, Canvas.WHITE);
            GpuTextureView look = looks[i] == null ? null : looks[i].view();
            if (look == null) {
                c.box(middle - half, y - half, FILTER, FILTER, 2.1F, 0xFF2C2C2E);
                continue;
            }
            float shape = looks[i].shape(), u = Math.min(1, 1 / shape) / 2, v = Math.min(1, shape) / 2;
            c.image(look, FilterMode.LINEAR, middle - half, y - half, FILTER, FILTER, 2.1F, 0.5F - u, 0.5F - v, 0.5F + u, 0.5F + v);
        }
    }

    private void crop(Canvas c) {
        float y = CHOICES - 3.5F, x = Canvas.MIDDLE;
        tool(c, x - 14, y, this::mirror);
        c.shape(new float[]{x - 14.7F, x - 14.7F, x - 17.4F}, new float[]{y - 2.6F, y + 2.2F, y + 2.2F}, Canvas.WHITE);
        c.shape(new float[]{x - 13.3F, x - 13.3F, x - 10.6F}, new float[]{y - 2.6F, y + 2.2F, y + 2.2F}, 0xFF9A9AA0);
        tool(c, x, y, this::turn);
        c.mark(Canvas.Mark.RELOAD, x - 2.7F, y - 2.7F, 5.4F, Canvas.WHITE);
        tool(c, x + 14, y, () -> {
            List<Choices.Choice> all = new ArrayList<>();
            for (Shape one : SHAPES) all.add(new Choices.Choice(one == shape ? Canvas.Mark.CHECK : Canvas.Mark.CROP, one.key.contains(":") ? one.key : Canvas.say(one.key), () -> shape(one)));
            menu.open(x + 14, y - 7, true, all.toArray(Choices.Choice[]::new));
        });
        c.box(x + 11.2F, y - 2.1F, 5.6F, 4.2F, 1, Canvas.WHITE);
        c.box(x + 11.75F, y - 1.55F, 4.5F, 3.1F, 0.6F, PANE);
        String lean = edit.lean == 0 ? Canvas.say("straighten") : String.format(Locale.ROOT, edit.lean == Math.round(edit.lean) ? "%.0f°" : "%.1f°", edit.lean);
        c.boldCentered(lean, Canvas.MIDDLE, RULER - 7.6F, 0.36F, edit.lean == 0 ? Canvas.SOFT : Canvas.YELLOW);
        ruler(c, edit.lean, -45, 45, 5);
    }

    private static void tool(Canvas c, float middle, float y, Runnable action) {
        boolean lit = c.lit(c.spot(middle - 5.5F, y - 5.5F, 11, 11, action));
        pane(c, middle - 4.7F, y - 4.7F, 9.4F, 9.4F, lit ? LIT : PANE);
    }
}
