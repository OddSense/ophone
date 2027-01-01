package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Where it's chosen what the Action button does, like on an iPhone: the phone's own side from close up, with the button that shines in the color of what
 * it does. What else it can do goes past to the left and right of it. Whenever nobody has touched it for a while the phone turns a little, so the button
 * sticks out and a part of the screen can be seen. {@link Flank} is what it looks like, and this is what happens there.
 */
final class ActView {
    private static final float LINE = Flank.LINE, KEY_WIDE = 17.07F, KEY_HIGH = 38.6F, STEP = Flank.STEP;
    private static final float SHEET = 62;
    /** In milliseconds: how long it takes until it's all there, how long nobody has to touch it, and how long it takes to turn and to come back. */
    private static final int COMES = 800, WAITS = 3200, TURNS = 3000, RETURNS = 750;
    private final Phone phone;
    /** Which one is on the button, between two of them on the way, and which one it's going to be. */
    private float at, from, startX;
    private int aim;
    private boolean held, moved;
    /** How far it has turned. */
    private float turned;
    private long since, drawn, touched, away;
    private final Pull sheet = new Pull();
    private boolean chooses;
    /** What's being chosen for, also while the sheet is on its way out. */
    private Act chosen = Act.CAMERA;
    final Page.Scroll list = new Page.Scroll();

    ActView(Phone phone) {
        this.phone = phone;
    }

    void start() {
        at = aim = phone.look().act.ordinal();
        since = touched = Util.getMeasuringTimeMs();
        // It comes from its side.
        turned = 0.5F;
        closed();
    }

    void closed() {
        held = chooses = false;
        sheet.part = 0;
    }

    boolean back() {
        boolean was = chooses;
        chooses = false;
        return was;
    }

    /** Whether there's something to choose on top of it. */
    boolean covers() {
        return chooses || sheet.part > 0;
    }

    /** Gives back all of its memory. */
    void forget() {
        side.close();
    }

    // ---------------------------------------------------------------- the finger

    boolean touches(Vector2f at) {
        return !chooses && at.y > Canvas.TOP + 14 && at.y < Canvas.END;
    }

    private float last, speed;
    private long time;

    void down(Vector2f at) {
        held = true;
        moved = false;
        touched = Util.getMeasuringTimeMs();
        from = this.at;
        startX = last = at.x;
        speed = 0;
        time = Util.getMeasuringTimeMs();
    }

    void drag(Vector2f at) {
        if (!held) return;
        long now = Util.getMeasuringTimeMs();
        if (now > time) speed = 0.5F * speed + 0.5F * (at.x - last) / (now - time);
        last = at.x;
        time = now;
        moved |= Math.abs(at.x - startX) > 2;
        float to = from - (at.x - startX) / STEP, most = Act.values().length - 1;
        // Beyond both ends it only gives in a little.
        this.at = to < 0 ? to * 0.3F : to > most ? most + (to - most) * 0.3F : to;
    }

    void up(Vector2f at) {
        if (!held) return;
        held = false;
        touched = Util.getMeasuringTimeMs();
        if (Util.getMeasuringTimeMs() - time > 90) speed = 0;
        if (!moved) {
            // One of those next to it.
            if (Math.abs(at.y - Canvas.Y - LINE) < KEY_HIGH / 2 && Math.abs(at.x - Canvas.MIDDLE) > KEY_WIDE / 2 + 3) go(aim + (at.x < Canvas.MIDDLE ? -1 : 1));
            return;
        }
        int to = Math.round(this.at - Math.clamp(speed * 3, -1.4F, 1.4F));
        if (Math.abs(speed) > Pull.FLICK && to == Math.round(from)) to -= (int) Math.signum(speed);
        go(to);
    }

    void go(int to) {
        touched = Util.getMeasuringTimeMs();
        aim = Within.of(to, 0, Act.values().length - 1);
        Look look = phone.look();
        if (look.act == Act.values()[aim]) return;
        look.act = Act.values()[aim];
        phone.settings.changed();
    }

    void wheel(double down) {
        if (chooses) list.by((float) down * 14);
        else if (down != 0) go(aim + (down > 0 ? 1 : -1));
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (!chooses || down < 0 || list.at > 0 && from.y > SHEET + 14) return null;
        return Page.sheet(sheet, Canvas.BOTTOM - SHEET, open -> chooses = open);
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min(0.1F, (now - drawn) / 1000F);
        if (!phone.again) {
            drawn = now;
            if (!held) at = Math.abs(aim - at) < 0.002F ? aim : Phone.toward(at, aim, seconds * 11);
            boolean alone = !held && !chooses && now - touched > WAITS;
            if (!alone) away = now;
            turned = Math.clamp(turned + seconds * 1000 / (alone ? TURNS : -RETURNS), 0, 1);
            sheet.go(chooses, seconds * 15);
        }
        Act[] all = Act.values();
        int low = Within.of((int) Math.floor(at), 0, all.length - 1), high = Math.min(all.length - 1, low + 1);
        float part = Math.clamp(at - low, 0, 1), comes = Math.min(1, (now - since) / (float) COMES);
        // Half of the way it's the one, and half of the way the other, as that's when its picture is on the button.
        float mix = Math.clamp(part * 2 - 0.5F, 0, 1);
        int color = Canvas.mix(all[low].color, all[high].color, mix), ink = Canvas.mix(all[low].ink, all[high].ink, mix);
        float off = low == Act.NONE.ordinal() ? 1 : high == Act.NONE.ordinal() ? mix : 0;
        // The button only shines once the rest can be seen.
        float shines = (1 - off) * Math.clamp(comes * 2.4F - 1.2F, 0, 1), eased = turned * turned * turned * (turned * (turned * 6 - 15) + 10);
        // It never stands quite still while it's turned.
        float sway = turned < 1 ? 0 : 2.4F * (1 - (float) Math.cos(Math.max(0, now - away - TURNS) / 1000F * 0.55F));

        Look look = phone.look();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        Flank.Shape shape = Flank.Shape.of(look.handset);
        float light = 1 - (1 - comes) * (1 - comes);
        Flank.Moment moment = new Flank.Moment(shape, look.finish().on(look.handset).metal(), eased, -sway, at, shines, light, color, ink, side.icons(look));
        side.draw(c, phone, moment);
        dots(c, all.length, comes);
        for (int i = low; i <= high; i++) words(c, all[i], (1 - Math.abs(i - at) * 2.2F) * Math.clamp(comes * 2 - 1, 0, 1));

        boolean lit = c.lit(c.spot(Canvas.X, Canvas.TOP - 1, 16, 15, phone::back));
        c.disc(Canvas.X + 8.6F, Canvas.TOP + 7, 5, lit ? 0xFF3A3A3C : 0xFF232324);
        c.rim(Canvas.X + 3.6F, Canvas.TOP + 2, 10, 10, 5, 0.8F);
        c.mark(Canvas.Mark.BACK, Canvas.X + 5.7F, Canvas.TOP + 4.2F, 5.6F, Canvas.WHITE);
        if (sheet.part > 0) Sheets.draw(c, sheet.part, SHEET, () -> chooses = false, () -> choices(c));
    }

    private final Side side = new Side();

    /** The picture of it, which is always worked out while the one before is shown. */
    private static final class Side {
        private @Nullable GpuTexture texture;
        private @Nullable GpuTextureView view;
        /** What's on it, and what the next one is of. */
        private Flank.@Nullable Moment shown, next;
        private long memory;
        private int width, height;
        private @Nullable CompletableFuture<?> work;
        /** How many milliseconds one takes, so a slow computer gets smaller ones. */
        private volatile float takes = 8;
        private int sharp = 8;
        private long judged;

        // ---------------------------------------------------------------- the pictures on the button

        private final Flank.Icon[] icons = new Flank.Icon[Act.values().length];
        private @Nullable String of;

        Flank.Icon[] icons(Look look) {
            String now = look.actApp.id + (look.icons == Look.Icons.DARK ? "_dark" : "");
            if (now.equals(of)) return icons;
            var resources = MinecraftClient.getInstance().getResourceManager();
            try (var in = resources.open(OPhone.id("textures/gui/" + Art.MARKS + ".png")); NativeImage marks = NativeImage.read(in); var one = resources.open(OPhone.id("textures/gui/" + now + ".png")); NativeImage app = NativeImage.read(one)) {
                Flank.Icon[] all = icons.clone();
                int cell = marks.getWidth() / 8;
                for (Act act : Act.values()) {
                    int place = act.mark.ordinal();
                    all[act.ordinal()] = act == Act.APP ? Flank.cut(app, 0, 0, app.getWidth(), Math.min(128, app.getWidth()), true) : Flank.cut(marks, place % 8 * cell, place / 8 * cell, cell, cell, false);
                }
                System.arraycopy(all, 0, icons, 0, all.length);
                of = now;
            } catch (IOException e) {
                throw new IllegalStateException("oPhone's pictures are missing", e);
            }
            return icons;
        }

        // ---------------------------------------------------------------- drawing it

        void draw(Canvas c, Phone phone, Flank.Moment now) {
            if (work != null && (work.isDone() || shown == null)) {
                work.join();
                work = null;
                upload();
                shown = next;
            }
            if (work == null && !phone.again && !now.equals(shown)) {
                judge(c);
                next = now = new Flank.Moment(now.shape(), now.metal(), now.turn(), now.sway(), now.at(), now.shines(), now.comes(), now.color(), now.ink(), now.icons().clone());
                Flank.Moment one = now;
                long to = memory;
                int wide = width, high = height;
                work = CompletableFuture.runAsync(() -> {
                    long start = System.nanoTime();
                    Flank.paint(one, to, wide, high);
                    takes += ((System.nanoTime() - start) / 1_000_000F - takes) * 0.15F;
                }, Flank::later);
                // The first one has to be there right away.
                if (shown == null) {
                    work.join();
                    work = null;
                    upload();
                    shown = next;
                }
            }
            if (view == null || shown == null) return;
            if (shown.turn() > 0) screen(c, phone, shown);
            c.piece(view, Canvas.MIDDLE - Flank.WIDE / 2, Canvas.Y, Flank.WIDE, Flank.HIGH, 0, 0, 1, 1);
        }

        /** How large it should be: as sharp as the window, if this computer can do that. */
        private void judge(Canvas c) {
            long now = Util.getMeasuringTimeMs();
            int most = Math.clamp((int) Math.ceil(c.paint.scale()), 4, 11);
            if (now - judged > 700) {
                judged = now;
                if (takes > 15 && sharp > 4) sharp--;
                else if (takes < 7 && sharp < most) sharp++;
            }
            int sharp = Math.min(this.sharp, most);
            if (memory != 0 && width == sharp * (int) Flank.WIDE) return;
            if (memory != 0) MemoryUtil.nmemFree(memory);
            width = sharp * (int) Flank.WIDE;
            height = sharp * (int) Flank.HIGH;
            memory = MemoryUtil.nmemAllocChecked((long) width * height * 4);
        }

        private void upload() {
            var device = RenderSystem.getDevice();
            if (texture == null || texture.getWidth(0) != width) {
                shut();
                texture = device.createTexture("oPhone side", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, width, height, 1, 1);
                view = device.createTextureView(texture);
            }
            device.createCommandEncoder().writeToTexture(texture, MemoryUtil.memByteBuffer(memory, width * height * 4), NativeImage.Format.RGBA, 0, 0, 0, 0, width, height);
        }

        /** The wallpaper on the part of the screen that can be seen from here, in narrow pieces, as each next one is a little farther away. */
        private static void screen(Canvas c, Phone phone, Flank.Moment now) {
            if (!phone.wall.ready()) return;
            Flank.Eye eye = new Flank.Eye(now);
            Handset what = phone.look().handset;
            Handset.Key key = what.action();
            float start = -now.shape().near() - now.shape().black() + 1, left = eye.column(start), right = Flank.WIDE / 2;
            if (key == null || eye.sin < 0.02F || left >= right) return;
            // How many of the glass's own pixels one here is on the phone that's looked at.
            float each = 48.4F / 8.25F * what.wide / what.size.wide(), line = key.from() + key.length() / 2 - Pose.GLASS_Y;
            int count = 14;
            for (int i = 0; i < count; i++) {
                float x1 = left + (right - left) * i / count, x2 = left + (right - left) * (i + 1) / count, z1 = eye.front(x1 / 140), z2 = eye.front(x2 / 140);
                if (z1 > 0 || z2 > 0) continue;
                float u1 = (start - z1) / each / Canvas.WIDTH, u2 = (start - z2) / each / Canvas.WIDTH, deep = eye.depth(now.shape().half(), (z1 + z2) / 2);
                // The glass has round corners, and there it's dark anyway.
                float over = Math.max(0, x2 + Canvas.ROUND - right), in = Canvas.ROUND - (float) Math.sqrt(Math.max(0, Canvas.ROUND * Canvas.ROUND - over * over));
                float v1 = (line + eye.down(in, deep) / each) / Canvas.HEIGHT, v2 = (line + eye.down(Flank.HIGH - in, deep) / each) / Canvas.HEIGHT;
                // Each goes on below the next one, so there's no gap between them.
                float more = i < count - 1 ? 0.4F : 0, by = (x2 - x1 + more) / (x2 - x1);
                c.piece(phone.wall.light(), Canvas.MIDDLE + x1, Canvas.Y + in, x2 - x1 + more, Flank.HIGH - 2 * in, u1, 1 - v1, u1 + (u2 - u1) * by, 1 - v2);
            }
        }

        private void shut() {
            if (view != null) view.close();
            if (texture != null) texture.close();
            view = null;
            texture = null;
        }

        void close() {
            if (work != null) work.join();
            work = null;
            shut();
            if (memory != 0) MemoryUtil.nmemFree(memory);
            memory = 0;
            width = 0;
            shown = next = null;
        }
    }

    private void words(Canvas c, Act act, float much) {
        if (much < 0.02F) return;
        float x = Canvas.MIDDLE, y = Canvas.Y + 96.4F;
        c.boldCentered(act.title(), x, y, 0.64F, clear(0xFFFFFFFF, much));
        var lines = c.wrap(act.about(), 0.4F, 54);
        for (int i = 0; i < lines.size(); i++) c.centered(lines.get(i), x, y + 8.4F + i * 4.4F, 0.4F, clear(0xFFFFFFFF, 0.76F * much));
        String choice = act.choice(phone.look());
        if (choice == null) return;
        String shown = c.boldFit(choice, 0.43F, 36);
        float wide = c.boldWidth(shown) * 0.43F + 13.5F, top = y + 20;
        boolean lit = much > 0.9F && c.lit(c.spot(x - wide / 2, top - 1, wide, 12, () -> {
            chosen = act;
            list.at = 0;
            chooses = true;
        }));
        c.box(x - wide / 2, top, wide, 10, 5, clear(lit ? 0xFF4A4846 : 0xFF2E2C2B, 0.92F * much));
        c.rim(x - wide / 2, top, wide, 10, 5, 0.8F * much);
        c.bold(shown, x - wide / 2 + 4.4F, top + 3.5F, 0.43F, clear(0xFFFFFFFF, much));
        // One of several, above and below it.
        c.mark(Canvas.Mark.UP, x + wide / 2 - 7.2F, top + 1.6F, 3.8F, clear(0xFFFFFFFF, 0.6F * much));
        c.mark(Canvas.Mark.DOWN, x + wide / 2 - 7.2F, top + 4.6F, 3.8F, clear(0xFFFFFFFF, 0.6F * much));
    }

    private static int clear(int color, float much) {
        return Math.round((color >>> 24) * Math.clamp(much, 0, 1)) << 24 | color & 0xFFFFFF;
    }

    /** Which one of all of them it is. */
    private void dots(Canvas c, int count, float comes) {
        float step = 3.16F, x = Canvas.MIDDLE - (count - 1) * step / 2, y = Canvas.Y + 91.3F;
        for (int i = 0; i < count; i++) {
            float on = Math.max(0, 1 - Math.abs(i - at));
            int to = i;
            c.spot(x + i * step - step / 2, y - 3, step, 6, () -> go(to));
            c.disc(x + i * step, y, 0.72F, clear(0xFFFFFFFF, (0.45F + 0.55F * on) * comes));
        }
    }

    // ---------------------------------------------------------------- what there is to choose from

    private void choices(Canvas c) {
        Look look = phone.look();
        c.box(Canvas.MIDDLE - 5, SHEET + 1.8F, 10, 1, 0.5F, Canvas.GRAY);
        c.boldCentered(chosen.title(), Canvas.MIDDLE, SHEET + 5.6F, 0.5F, Canvas.INK);
        float top = SHEET + 13;
        c.clip(top, Canvas.BOTTOM);
        Rows r = new Rows(c, top + 1 - list.at);
        float start = r.y;
        switch (chosen) {
            case CAMERA -> {
                r.card(Act.CAMERAS.size());
                for (String one : Act.CAMERAS) r.check(Canvas.say("act.camera." + one), one.equals(look.actCamera), pick(() -> look.actCamera = one));
                r.end();
            }
            case CONTROL -> {
                List<Control> all = Arrays.stream(Control.values()).filter(Control::key).toList();
                grid(c, r, all.size(), 18, i -> all.get(i) == look.actControl, i -> all.get(i).title(), i -> pick(() -> look.actControl = all.get(i)), (i, x, y) -> {
                    boolean on = all.get(i) == look.actControl;
                    c.disc(x, y, 5, on ? Canvas.BLUE : Canvas.FILL);
                    c.mark(all.get(i).mark, x - 2.6F, y - 2.6F, 5.2F, on ? Canvas.WHITE : Canvas.INK);
                });
            }
            case APP -> {
                List<App> all = Arrays.stream(App.values()).filter(phone::has).sorted(java.util.Comparator.comparing(App::title)).toList();
                grid(c, r, all.size(), 19, i -> all.get(i) == look.actApp, i -> all.get(i).title(), i -> pick(() -> look.actApp = all.get(i)), (i, x, y) -> {
                    if (all.get(i) == look.actApp) c.box(x - 6.5F, y - 6.5F, 13, 13, 3.9F, Canvas.BLUE);
                    c.icon(all.get(i), x - 5.4F, y - 5.4F, 10.8F);
                });
            }
            default -> {
            }
        }
        list.fit(r.y - start + Pose.HOME + 4, Canvas.BOTTOM - top);
        c.clip();
    }

    private interface Small {
        void draw(int i, float x, float y);
    }

    private static void grid(Canvas c, Rows r, int count, float row, java.util.function.IntPredicate on, java.util.function.IntFunction<String> name, java.util.function.IntFunction<Runnable> pick, Small small) {
        int across = Canvas.columns(4);
        float each = Rows.WIDE / across;
        for (int i = 0; i < count; i++) {
            float x = Rows.LEFT + (i % across + 0.5F) * each, y = r.y + i / across * row;
            if (y > Canvas.BOTTOM || y + row < SHEET) continue;
            boolean lit = c.lit(c.spot(x - each / 2, y, each, row, pick.apply(i)));
            if (lit && !on.test(i)) c.box(x - 7, y + 0.3F, 14, 13.4F, 4, Canvas.FILL);
            small.draw(i, x, y + 7);
            c.under(name.apply(i), x, y + 14.2F, 0.27F, each - 0.8F, on.test(i) ? Canvas.BLUE : Canvas.INK);
        }
        r.y += (count + across - 1) / across * row;
    }

    private Runnable pick(Runnable change) {
        return () -> {
            change.run();
            phone.settings.changed();
            chooses = false;
        };
    }
}
