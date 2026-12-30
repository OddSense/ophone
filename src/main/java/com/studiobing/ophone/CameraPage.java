package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * A camera for what's in front of the player, or for the player. What it sees comes from the {@link Viewfinder}. Looking around needs the mouse, so the
 * camera is used with the phone held up and not with the finger, and a touch on the picture goes back to that.
 */
final class CameraPage extends Page {
    enum Mode {
        LAPSE, VIDEO, PHOTO;

        String title() {
            return Canvas.say("camera." + name().toLowerCase(Locale.ROOT));
        }
    }

    private enum Grab { NOTHING, PICTURE, LIGHT, ZOOM, MODES }

    /** Photos have another shape than videos, which go on below the buttons. */
    private static final float PHOTO = 21.5F, VIDEO = 14, KEYS = 128.8F, BAR = 145.6F, ZOOM = 111, RING = 6.5F, TURN = 9.4F;
    private static final float[] STOPS = {0.5F, 1, 2, 5};
    private static final float[] MARKS = {0.5F, 1, 2, 5, 10, 15};
    private static final int BLINK = 130, FLIP = 420, SHAPE = 300, FOCUS = 2800, DIAL = 1300, GLOW = 260;
    private static final int[] TIMERS = {0, 3, 5, 10};
    private static final float SMALL = 0.32F;

    final Viewfinder finder;
    private final Frost soft = new Frost();
    private Mode mode = Mode.PHOTO, before = Mode.PHOTO;
    private boolean selfie;
    private boolean shoot;
    /** When the last photo was taken, the camera turned, another mode began, and the finger touched something in the picture. */
    private long blink = -BLINK, flipped = -FLIP, shaped = -SHAPE, focused = -FOCUS, dialed = -DIAL;
    private int pictures;
    private final Vector2f focus = new Vector2f(), start = new Vector2f();
    private float lightFrom, zoomFrom;
    private Grab grab = Grab.NOTHING;
    private boolean moved, dial;
    /** A photo that's taken later: by the timer, or as soon as there's light. Zero is none. */
    private long fires, lit;
    private int second;
    private boolean lamp;
    private boolean flash, grid, options;
    private int timer;
    private final Pull panel = new Pull(), wide = new Pull();
    private final Slider light = new Slider();
    private float rolling;
    private long drawn;
    private @Nullable Perspective perspective;

    CameraPage(Phone phone) {
        super(phone, App.CAMERA);
        finder = new Viewfinder(phone);
    }

    /** Whether the player is in the picture. */
    boolean selfie() {
        return selfie && perspective != null;
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void opened() {
        phone.photos.refresh();
        phone.aim();
    }

    @Override
    void start(String how) {
        if (phone.films.filming()) return;
        if (how.equals("selfie") != selfie) turn();
        to(how.equals("video") ? Mode.VIDEO : Mode.PHOTO);
    }

    @Override
    void closed() {
        phone.films.cut();
        turn(false);
        lampOff();
        fires = lit = 0;
        options = dial = false;
        grab = Grab.NOTHING;
        finder.close();
        soft.close();
    }

    @Override
    boolean back() {
        if (!options) return false;
        options = false;
        return true;
    }

    @Override
    void tick() {
        // Only while it's up, or the player couldn't see where they're going.
        turn(selfie && phone.up());
        if (phone.films.filming() && phone.shut()) phone.films.cut();
    }

    private void turn(boolean around) {
        var options = MinecraftClient.getInstance().options;
        if (around && perspective == null) {
            perspective = options.getPerspective();
            options.setPerspective(Perspective.THIRD_PERSON_FRONT);
        } else if (!around && perspective != null) {
            options.setPerspective(perspective);
            perspective = null;
        }
    }

    /** One that's still turning has to get there first. */
    void flip() {
        if (Util.getMeasuringTimeMs() - flipped >= FLIP) turn();
    }

    private void turn() {
        soften();
        flipped = Util.getMeasuringTimeMs();
        selfie = !selfie;
        finder.reset();
        dial = false;
        focused = -FOCUS;
        tick();
    }

    /** Remembers what's there now, out of focus, for the way to something else. */
    private void soften() {
        soft.take(++pictures, -1, c -> finder.draw(c, Canvas.X, Canvas.Y, Canvas.WIDTH, high(mode)));
    }

    private void to(Mode other) {
        if (other == mode || phone.films.filming()) return;
        soften();
        before = mode;
        mode = other;
        fires = 0;
        shaped = Util.getMeasuringTimeMs();
    }

    private void next(int by) {
        int at = mode.ordinal() + by;
        if (at >= 0 && at < Mode.values().length) to(Mode.values()[at]);
    }

    void zoom(double in) {
        finder.zoom(finder.zoom() * (float) Math.pow(1.15, in), selfie);
        dialed = Util.getMeasuringTimeMs();
    }

    @Override
    void wheel(Vector2f at, double down) {
        zoom(-down);
    }

    @Override
    boolean key(KeyInput input) {
        if (!input.isEnterOrSpace()) return false;
        shoot();
        return true;
    }

    // ---------------------------------------------------------------- the finger

    private static float top(Mode mode) {
        return mode == Mode.PHOTO ? PHOTO : VIDEO;
    }

    private static float high(Mode mode) {
        return mode == Mode.PHOTO ? Canvas.WIDTH / Photos.SHAPE : (float) Canvas.WIDTH * Films.HEIGHT / Films.WIDTH;
    }

    @Override
    boolean touches(Vector2f at) {
        return at.y >= top(mode) && at.y < KEYS - RING - 1 || modes(at);
    }

    private boolean modes(Vector2f at) {
        return !phone.films.filming() && Math.abs(at.y - BAR) < TURN / 2 + 1 && Math.abs(at.x - Canvas.MIDDLE) < 21;
    }

    /** Whether it's on the row of lenses, or on the dial that comes out of it. */
    private boolean lenses(Vector2f at) {
        return !selfie && (dial ? at.y > ZOOM - 15 : Math.abs(at.y - ZOOM) < 5.5F && Math.abs(at.x - Canvas.MIDDLE) < 20);
    }

    private boolean onPanel(Vector2f at) {
        return options && at.y > PANEL - 1 && at.y < PANEL + PANEL_HIGH + 1;
    }

    @Override
    void down(Vector2f at) {
        start.set(at);
        moved = false;
        lightFrom = finder.light;
        zoomFrom = finder.zoom();
        if (onPanel(at)) {
            grab = light.has(at) ? Grab.LIGHT : Grab.NOTHING;
            if (grab == Grab.LIGHT) finder.light = light.grab(at, finder.light / 2 + 0.5F) * 2 - 1;
        } else grab = modes(at) ? Grab.MODES : lenses(at) ? Grab.ZOOM : Grab.PICTURE;
    }

    @Override
    void drag(Vector2f at) {
        float right = at.x - start.x, down = at.y - start.y;
        if (Math.abs(right) > 2 || Math.abs(down) > 2) moved = true;
        if (grab == Grab.LIGHT) finder.light = light.to(at) * 2 - 1;
        if (!moved) return;
        if (grab == Grab.ZOOM) {
            dial = true;
            dialed = Util.getMeasuringTimeMs();
            finder.zoom(zoomFrom * (float) Math.exp(-right / DIAL_STEP), false);
        }
        if (grab == Grab.PICTURE && Math.abs(down) > Math.abs(right) * 1.3F) {
            grab = Grab.LIGHT;
            light.gone();
            focus(start);
        }
        // Outside of the panel, up is brighter.
        if (grab == Grab.LIGHT && !onPanel(start)) {
            finder.light = Math.clamp(lightFrom - down / 40, -1, 1);
            focused = Util.getMeasuringTimeMs();
        }
    }

    @Override
    void up(Vector2f at) {
        Grab was = grab;
        grab = Grab.NOTHING;
        light.let();
        float right = at.x - start.x;
        if (was == Grab.MODES) {
            if (moved) next(right > 4 ? -1 : right < -4 ? 1 : 0);
            else for (Mode one : Mode.values()) if (places[one.ordinal()][0] <= at.x && at.x < places[one.ordinal()][1]) to(one);
        }
        if (was == Grab.ZOOM && !moved) {
            if (dial) dial = false;
            else tapLens(at.x);
        }
        if (was != Grab.PICTURE) return;
        if (moved && Math.abs(right) > 12) {
            next(right > 0 ? -1 : 1);
            return;
        }
        if (moved) return;
        if (options || dial) {
            options = dial = false;
            return;
        }
        finder.light = 0;
        focus(at);
        phone.aim();
    }

    private void focus(Vector2f at) {
        float top = top(mode);
        focus.set(Math.clamp(at.x, Canvas.X + 9, Canvas.RIGHT - 14), Math.clamp(at.y, top + 10, ZOOM - 14));
        focused = Util.getMeasuringTimeMs();
    }

    private void tapLens(float x) {
        int at = Math.clamp((int) ((x - (Canvas.MIDDLE - STOPS.length * LENS / 2)) / LENS), 0, STOPS.length - 1);
        finder.zoom(STOPS[at], false);
    }

    // ---------------------------------------------------------------- taking something

    void shoot() {
        if (mode != Mode.PHOTO) {
            roll();
            return;
        }
        if (fires != 0) {
            fires = 0;
            return;
        }
        if (timer > 0) {
            fires = Util.getMeasuringTimeMs() + timer * 1000L;
            second = timer + 1;
        } else fire();
    }

    /** Starts to film, or stops. */
    private void roll() {
        if (phone.films.filming() || mode == Mode.LAPSE) roll(!phone.films.filming());
        else phone.voice(false, () -> roll(true));
    }

    private void roll(boolean on) {
        Notices.sound(on ? SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value() : SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), on ? 1.5F : 1.2F, 0.4F);
        options = false;
        if (on) phone.films.film(selfie, finder.zoom(), mode == Mode.LAPSE);
        else phone.films.cut();
    }

    private void fire() {
        if (!flash) {
            shoot = true;
            return;
        }
        lit = Util.getMeasuringTimeMs() + GLOW;
        if (selfie || phone.look().flashlight) return;
        lamp = true;
        phone.flashlight(true);
    }

    private void lampOff() {
        if (lamp) phone.flashlight(false);
        lamp = false;
    }

    private void photo() {
        blink = Util.getMeasuringTimeMs();
        Notices.sound(SoundEvents.ITEM_SPYGLASS_USE, 1.4F, 1);
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.8F, 0.5F);
        Facts.Fact fact = Facts.here(selfie, finder.zoom());
        float crop = finder.crop(), light = finder.light;
        ScreenshotRecorder.takeScreenshot(MinecraftClient.getInstance().getFramebuffer(), image -> phone.photos.save(image, crop, light, fact, file -> {
        }));
    }

    // ---------------------------------------------------------------- drawing

    @Override
    boolean night() {
        return true;
    }

    private static float eased(long since, int length) {
        float part = Math.clamp((Util.getMeasuringTimeMs() - since) / (float) length, 0, 1);
        return 1 - (1 - part) * (1 - part) * (1 - part);
    }

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        c.accent = Canvas.YELLOW;
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        if (!phone.again) {
            finder.look(selfie, seconds);
            phone.films.see(finder);
            act(now);
        }
        boolean films = phone.films.filming();
        rolling = Phone.toward(rolling, films ? 1 : 0, seconds * 16);
        panel.go(options && !films, seconds * 15);
        float shape = eased(shaped, SHAPE), top = top(before) + (top(mode) - top(before)) * shape, high = high(before) + (high(mode) - high(before)) * shape;
        picture(c, now, top, high, shape);
        if (grid) grid(c, top, high);
        if (now - focused < FOCUS) square(c, now);
        if (dial && now - dialed > DIAL && grab != Grab.ZOOM) dial = false;
        if (!selfie && now - flipped > FLIP) lenses(c, now);
        if (fires != 0) {
            String left = String.valueOf(Math.clamp((fires - now + 999) / 1000, 1, 10));
            c.label(left, Canvas.MIDDLE, top + high / 2 - 11, 3);
        }
        above(c, films);
        if (panel.part > 0.01F) options(c, panel.part);
        below(c, now, films, seconds);
    }

    /** What the timer and the flash were waiting for. */
    private void act(long now) {
        if (fires != 0) {
            int left = (int) ((fires - now + 999) / 1000);
            if (left < second && left > 0) {
                second = left;
                Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), left > 1 ? 1.4F : 1.8F, 0.6F);
            }
            if (now >= fires) {
                fires = 0;
                fire();
            }
        }
        if (lit != 0 && now >= lit) {
            lit = 0;
            shoot = true;
        }
        if (!shoot) return;
        shoot = false;
        photo();
        lampOff();
    }

    private void picture(Canvas c, long now, float top, float high, float shape) {
        float turn = Math.clamp((now - flipped) / (float) FLIP, 0, 1), side = Math.abs((float) Math.cos(Math.PI * turn)), wide = Canvas.WIDTH * side, x = Canvas.MIDDLE - wide / 2;
        if (turn >= 0.5F && turn < 1 || turn >= 1) finder.draw(c, x, top, wide, high);
        // On its way it's only as sharp as something that moves.
        float blur = turn < 1 ? turn < 0.5F ? 1 : 1 - (turn - 0.5F) * 2 : 1 - shape;
        if (blur > 0.01F && soft.ready()) {
            float part = Math.min(1, high(turn < 1 ? mode : before) / Canvas.HEIGHT);
            c.paint.image(soft.soft(), FilterMode.LINEAR, Paint.Side.front(x, top, wide, high), 0, 1, 1, 1 - part, Math.round(255 * blur) << 24 | 0xFFFFFF);
        }
        if (now - blink < BLINK) c.rect(Canvas.X, top, Canvas.WIDTH, high, Canvas.BLACK);
        // The screen is the light for a selfie.
        if (lit != 0 && selfie) c.rect(Canvas.X, top, Canvas.WIDTH, high, 0xF2FFF6E6);
    }

    private static void grid(Canvas c, float top, float high) {
        for (int i = 1; i < 3; i++) {
            c.rect(Canvas.X + Canvas.WIDTH * i / 3F - 0.08F, top, 0.16F, high, 0x73FFFFFF);
            c.rect(Canvas.X, top + high * i / 3 - 0.08F, Canvas.WIDTH, 0.16F, 0x73FFFFFF);
        }
    }

    /** Around what was touched, with a sun that says how bright it is. */
    private void square(Canvas c, long now) {
        float part = eased(focused, 260), half = 7.5F + (1 - part) * 5, x = focus.x, y = focus.y, left = 1 - Math.clamp((now - focused - FOCUS + 500) / 500F, 0, 1);
        int color = Math.round(255 * left * (now - focused > 900 && grab != Grab.LIGHT ? 0.6F : 1)) << 24 | Canvas.YELLOW & 0xFFFFFF;
        if (color >>> 24 < 4) return;
        float thin = 0.28F, tick = 1.2F;
        c.rect(x - half, y - half, 2 * half, thin, color);
        c.rect(x - half, y + half - thin, 2 * half, thin, color);
        c.rect(x - half, y - half + thin, thin, 2 * half - 2 * thin, color);
        c.rect(x + half - thin, y - half + thin, thin, 2 * half - 2 * thin, color);
        c.rect(x - thin / 2, y - half + thin, thin, tick, color);
        c.rect(x - thin / 2, y + half - thin - tick, thin, tick, color);
        c.rect(x - half + thin, y - thin / 2, tick, thin, color);
        c.rect(x + half - thin - tick, y - thin / 2, tick, thin, color);
        float sun = x + half + 3.6F, at = y - finder.light * (half - 1);
        if (finder.light != 0 || grab == Grab.LIGHT) {
            c.rect(sun - thin / 2, y - half - 2, thin, Math.max(0, at - 2.6F - (y - half - 2)), color);
            c.rect(sun - thin / 2, at + 2.6F, thin, Math.max(0, y + half + 2 - at - 2.6F), color);
        }
        c.mark(Canvas.Mark.SUN, sun - 2.2F, at - 2.2F, 4.4F, color);
    }

    // ---------------------------------------------------------------- the lenses

    private static final float LENS = 8.6F, DIAL_STEP = 15, ROUND = 58;

    private static String label(float zoom, boolean on) {
        float tenth = Math.round(zoom * 10) / 10F;
        String text = tenth < 1 ? "." + Math.round(tenth * 10) : tenth == Math.round(tenth) ? String.valueOf(Math.round(tenth)) : String.format(Locale.ROOT, "%.1f", tenth);
        return on ? text + "x" : text;
    }

    private void lenses(Canvas c, long now) {
        float zoom = finder.shown();
        if (dial) {
            dial(c, zoom);
            return;
        }
        float x = Canvas.MIDDLE - STOPS.length * LENS / 2;
        c.box(x - 0.6F, ZOOM - LENS / 2 - 0.6F, STOPS.length * LENS + 1.2F, LENS + 1.2F, LENS / 2 + 0.6F, 0x38000000);
        // The one that's used is the last one that isn't too close.
        int on = 0;
        for (int i = 0; i < STOPS.length; i++) if (finder.zoom() >= STOPS[i] - 0.01F) on = i;
        for (int i = 0; i < STOPS.length; i++) {
            boolean here = i == on, hover = c.mouse != null && Math.abs(c.mouse.y - ZOOM) < LENS / 2 && c.mouse.x >= x && c.mouse.x < x + LENS;
            float middle = x + LENS / 2, round = here ? 3.9F : 2.9F, size = here ? 0.38F : 0.34F;
            c.disc(middle, ZOOM, round, hover ? 0xB3303034 : 0x8C101012);
            c.boldCentered(label(here ? zoom : STOPS[i], here), middle, ZOOM - 3.5F * size, size, here ? Canvas.YELLOW : Canvas.WHITE);
            x += LENS;
        }
    }

    /** A large wheel of which only the top can be seen. */
    private void dial(Canvas c, float zoom) {
        float middle = Canvas.MIDDLE, y = ZOOM - 9 + ROUND, from = ZOOM - 14;
        c.clip(from, mode == Mode.PHOTO ? PHOTO + high(Mode.PHOTO) : KEYS - RING - 1);
        c.disc(middle, y, ROUND + 4.5F, 0x80101012);
        double least = Math.log(Viewfinder.WIDEST), most = Math.log(Viewfinder.CLOSEST), here = Math.log(zoom);
        for (float stop = 0; stop < MARKS.length - 1; stop++) {
            float a = MARKS[(int) stop], b = MARKS[(int) stop + 1];
            for (int i = 0; i <= 10; i++) {
                double at = Math.log(a) + (Math.log(b) - Math.log(a)) * i / 10, angle = (at - here) * DIAL_STEP / ROUND;
                if (at < least - 0.001 || at > most + 0.001 || Math.abs(angle) > 0.62) continue;
                boolean large = i % 10 == 0;
                float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle), in = ROUND - (large ? 2.6F : 1.7F);
                c.line(middle + sin * in, y - cos * in, middle + sin * ROUND, y - cos * ROUND, large ? 0.4F : 0.24F, large ? Canvas.WHITE : 0xB3FFFFFF);
                if (large && i == 0 || i == 10 && b == MARKS[MARKS.length - 1]) {
                    float round = ROUND - 6;
                    c.boldCentered(label(i == 0 ? a : b, false), middle + sin * round, y - cos * round - 1.2F, 0.33F, Canvas.WHITE);
                }
            }
        }
        c.line(middle, y - ROUND - 2.4F, middle, y - ROUND + 2.6F, 0.5F, Canvas.YELLOW);
        String text = label(zoom, true);
        c.box(middle - 5, ZOOM - 21.8F, 10, 6, 3, 0x99101012);
        c.clip();
        c.box(middle - 5, ZOOM - 21.8F, 10, 6, 3, 0x99101012);
        c.boldCentered(text, middle, ZOOM - 18.8F - 3.5F * 0.4F, 0.4F, Canvas.YELLOW);
    }

    // ---------------------------------------------------------------- the buttons

    private static final int GLASS = 0xC02A2A2E, LIGHTER = 0xD0444449;

    /** Glass over black is just gray. The usual one would show the wallpaper, which isn't there. */
    private static void pane(Canvas c, float x, float y, float wide, float high, int color) {
        c.box(x, y, wide, high, high / 2, color);
        c.rim(x, y, wide, high, high / 2, 0.6F);
    }

    private boolean key(Canvas c, Canvas.Mark mark, float x, float y, float size, boolean on, Runnable action) {
        boolean lit = c.lit(c.spot(x - size / 2 - 0.5F, y - size / 2 - 0.5F, size + 1, size + 1, action));
        pane(c, x - size / 2, y - size / 2, size, size, on ? lit ? 0xFFFFE066 : 0xFFFFD60A : lit ? LIGHTER : GLASS);
        float in = size * 0.54F;
        c.mark(mark, x - in / 2, y - in / 2, in, on ? Canvas.BLACK : Canvas.WHITE);
        return lit;
    }

    private void above(Canvas c, boolean films) {
        float y = 17.6F;
        if (films) {
            int all = phone.films.filmed() / 1000;
            String time = String.format(Locale.ROOT, "%02d:%02d:%02d", all / 3600, all / 60 % 60, all % 60);
            float size = 0.36F, wide = c.boldWidth(time) * size + 5;
            c.box(Canvas.MIDDLE - wide / 2, y - 2.6F, wide, 5.4F, 1.8F, 0xFFFF3B30);
            c.boldCentered(time, Canvas.MIDDLE, y - 3.5F * size + 0.1F, size, Canvas.WHITE);
            if (phone.films.silent()) c.label(Canvas.say("no_microphone"), Canvas.MIDDLE, y + 5.4F, 0.36F);
            return;
        }
        if (mode == Mode.PHOTO) key(c, flash ? Canvas.Mark.BOLT : Canvas.Mark.FLASH_OFF, Canvas.X + 8, y, 7, flash, () -> flash = !flash);
        else key(c, Canvas.Mark.BOLT, Canvas.X + 8, y, 7, phone.look().flashlight, () -> phone.flashlight(!phone.look().flashlight));
        key(c, Canvas.Mark.OPTIONS, Canvas.RIGHT - 8, y, 7, options, () -> options = !options);
    }

    private static final float PANEL = 71, PANEL_HIGH = 32;

    private void options(Canvas c, float part) {
        float x = Canvas.X + 4, wide = Canvas.WIDTH - 8;
        c.paint.shift(new Paint.Shift(0, (1 - part) * 8, 1));
        c.box(x, PANEL, wide, PANEL_HIGH, 7, Math.round(0xB8 * part) << 24 | 0x1C1C20);
        c.rim(x, PANEL, wide, PANEL_HIGH, 7, 0.6F * part);
        if (part > 0.6F) {
            float step = wide / 3, middle = x + step / 2, y = PANEL + 3.6F;
            c.glassButton(flash ? Canvas.Mark.BOLT : Canvas.Mark.FLASH_OFF, flash ? "camera.flash_on" : "camera.flash_off", middle, y, 10, flash, () -> flash = !flash);
            c.glassButton(Canvas.Mark.TIMER, timer == 0 ? "camera.timer_off" : "camera.timer_" + timer, middle + step, y, 10, timer != 0, () -> {
                int at = java.util.Arrays.binarySearch(TIMERS, timer);
                timer = TIMERS[(at + 1) % TIMERS.length];
            });
            c.glassButton(Canvas.Mark.GRID, "camera.grid", middle + 2 * step, y, 10, grid, () -> grid = !grid);
            c.mark(Canvas.Mark.SUN, x + 4, PANEL + 22.8F, 4, 0xB3FFFFFF);
            light.draw(c, x + 12, PANEL + 24.8F, wide - 28, finder.light / 2 + 0.5F, Canvas.YELLOW);
            c.boldRight(String.format(Locale.ROOT, "%+.1f", finder.light * 2).replace("+0.0", "0").replace("-0.0", "0"), x + wide - 3.5F, PANEL + 23.5F, 0.36F, Canvas.WHITE);
        } else light.gone();
        c.paint.shift(Paint.Shift.NONE);
    }

    /** Where each mode's name is, for the finger. */
    private final float[][] places = new float[Mode.values().length][2];

    private void below(Canvas c, long now, boolean films, float seconds) {
        c.fade(Canvas.X, KEYS - 12, Canvas.WIDTH, Canvas.BOTTOM - KEYS + 12, 0, 0x00000000, mode == Mode.PHOTO ? 0x00000000 : 0x66000000, mode == Mode.PHOTO ? 0x00000000 : 0xA6000000);
        shutter(c, now, films);
        if (films) {
            // A photo in between.
            boolean lit = c.lit(c.spot(Canvas.X + 5, BAR - 5, 10, 10, () -> shoot = true));
            c.disc(Canvas.X + 9.5F, BAR, TURN / 2, Canvas.WHITE);
            c.disc(Canvas.X + 9.5F, BAR, TURN / 2 - 0.6F, Canvas.BLACK);
            c.disc(Canvas.X + 9.5F, BAR, lit ? 3.2F : 3.6F, Canvas.WHITE);
        } else {
            boolean open = c.mouse != null && modes(c.mouse) || grab == Grab.MODES;
            wide.go(open, seconds * 12);
            modes(c, wide.part);
            if (wide.part < 0.5F) last(c);
        }
        if (films || wide.part < 0.5F) key(c, Canvas.Mark.SWAP_CAMERA, Canvas.RIGHT - 9.5F, BAR, TURN, false, this::flip);
    }

    private void shutter(Canvas c, long now, boolean films) {
        boolean lit = c.lit(c.spot(Canvas.MIDDLE - RING - 1, KEYS - RING - 1, 2 * RING + 2, 2 * RING + 2, this::shoot)), pressed = now - blink < 180;
        if (mode == Mode.LAPSE) for (int i = 0; i < 60; i++) {
            double angle = Math.PI * 2 * i / 60;
            float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle), in = RING - (i % 15 == 0 ? 1.3F : 0.8F);
            boolean past = films && i < phone.films.filmed() / 1000 % 60;
            c.line(Canvas.MIDDLE + sin * in, KEYS - cos * in, Canvas.MIDDLE + sin * RING, KEYS - cos * RING, 0.24F, past ? Canvas.RED : Canvas.WHITE);
        }
        else {
            c.disc(Canvas.MIDDLE, KEYS, RING, Canvas.WHITE);
            c.disc(Canvas.MIDDLE, KEYS, RING - 0.62F, 0xFF000000);
        }
        if (mode == Mode.PHOTO) {
            c.disc(Canvas.MIDDLE, KEYS, pressed ? 4.7F : lit ? 5.1F : 5.35F, fires != 0 ? 0xFFB8B8BC : Canvas.WHITE);
            return;
        }
        float half = (mode == Mode.LAPSE ? 4.7F : lit ? 5.1F : 5.35F) * (1 - rolling) + 2.5F * rolling;
        c.box(Canvas.MIDDLE - half, KEYS - half, 2 * half, 2 * half, half * (1 - rolling) + 1.1F * rolling, 0xFFFF3B30);
    }

    /** The newest photo, which opens the others. */
    private void last(Canvas c) {
        var photos = phone.photos.all();
        float x = Canvas.X + 9.5F, round = TURN / 2;
        if (photos.isEmpty()) {
            c.disc(x, BAR, round, 0x80242428);
            return;
        }
        boolean lit = c.lit(c.spot(x - round - 0.5F, BAR - round - 0.5F, TURN + 1, TURN + 1, () -> phone.photo(photos.getFirst())));
        Photos.Shown last = phone.photos.small(photos.getFirst());
        if (last == null) c.disc(x, BAR, round, Canvas.CARD);
        else PhotosPage.picture(c, last, x - round, BAR - round, TURN, TURN, round);
        if (lit) c.disc(x, BAR, round, 0x40FFFFFF);
        c.rim(x - round, BAR - round, TURN, TURN, round, 0.6F);
        if (!phone.films.saving()) return;
        float turn = Util.getMeasuringTimeMs() % 900 / 900F;
        c.disc(x, BAR, round, 0x80000000);
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * 2 * i / 8;
            float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle);
            c.line(x + sin * 1.3F, BAR - cos * 1.3F, x + sin * 2.4F, BAR - cos * 2.4F, 0.5F, Math.round(255 * (0.25F + 0.75F * ((i / 8F - turn + 2) % 1))) << 24 | 0xFFFFFF);
        }
    }

    /** Two of them, or all when somebody wants another one. */
    private void modes(Canvas c, float part) {
        float gap = 5.6F, all = 0, high = TURN;
        float[] wides = new float[places.length];
        for (Mode one : Mode.values()) all += wides[one.ordinal()] = c.boldWidth(one.title()) * SMALL + gap;
        // The one that's missing is on the other side of the one that's chosen.
        float moved = eased(shaped, SHAPE), first = mode == Mode.LAPSE ? 1 : before == Mode.LAPSE ? 1 - moved : 0;
        if (mode == Mode.LAPSE) first = before == Mode.LAPSE ? 1 : moved;
        float left = wides[0] * (1 - first) * (1 - part), right = wides[wides.length - 1] * first * (1 - part), width = all - left - right, x = Canvas.MIDDLE - width / 2, at = x - left;
        pane(c, x - 0.9F, BAR - high / 2, width + 1.8F, high, GLASS);
        c.sides(x - 0.2F, x + width + 0.2F);
        for (Mode one : Mode.values()) {
            float wide = wides[one.ordinal()];
            boolean on = one == mode, hover = c.mouse != null && modes(c.mouse) && c.mouse.x >= at && c.mouse.x < at + wide;
            places[one.ordinal()][0] = at;
            places[one.ordinal()][1] = at + wide;
            if (on || hover) c.box(at, BAR - high / 2 + 0.9F, wide, high - 1.8F, high / 2 - 0.9F, on ? 0x47FFFFFF : 0x24FFFFFF);
            c.boldCentered(one.title(), at + wide / 2, BAR - 3.5F * SMALL, SMALL, on ? Canvas.YELLOW : Canvas.WHITE);
            at += wide;
        }
        c.sides(Canvas.X, Canvas.RIGHT);
    }
}
