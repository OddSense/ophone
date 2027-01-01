package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.Perspective;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * A camera for what's in front of the player, or for the player. What it sees comes from the {@link Viewfinder}. Looking around needs the mouse, so the
 * camera is used with the phone held up and not with the finger, and a touch on the picture goes back to that.
 */
final class CameraPage extends Page implements Through {
    enum Mode {
        LAPSE, SLOW, VIDEO, PHOTO, PORTRAIT, PANO,
        /** Only looks, for questions about what's there. */
        SIRI;

        boolean films() {
            return this == LAPSE || this == SLOW || this == VIDEO;
        }

        /** Whether there's a camera for it on the front. */
        boolean turns() {
            return this != PANO && this != SIRI;
        }

        String title() {
            return Canvas.say("camera." + name().toLowerCase(Locale.ROOT));
        }
    }

    private enum Grab { NOTHING, PICTURE, LIGHT, ZOOM, MODES, LOOK, LIGHTS, OPENING, SWEEP }

    /** Photos have another shape than videos, which go on below the buttons. */
    private static final float PHOTO = 21.5F, VIDEO = 14, KEYS = 128.8F, BAR = 145.6F, ZOOM = 111, RING = 6.5F, TURN = 9.4F;
    /** Where the lights for a portrait are, and in the middle of what a panorama sees. */
    private static final float LIGHTS = 109.5F, BAND = PHOTO + Canvas.WIDTH / Photos.SHAPE / 2;
    private static final float[] STOPS = {0.5F, 1, 2, 5}, CLOSE = {1, 2, 3};
    private static final float[] MARKS = {0.5F, 1, 2, 5, 10, 15};
    /** How close a portrait can be. */
    private static final float NEAREST = 5;
    private static final int BLINK = 130, FLIP = 420, SHAPE = 300, FOCUS = 2800, DIAL = 1300, GLOW = 260, SAYS = 1600;
    private static final int[] TIMERS = {0, 3, 5, 10};
    private static final float SMALL = 0.32F;

    final Viewfinder finder;
    final Glance glance;
    final Posing posing = new Posing();
    final Sweep sweep = new Sweep();
    final LiveTape tape;
    private final Stencil stencil = new Stencil();
    /** When the button for Live Photos was pressed last. */
    private long said = -SAYS;
    /** Whether a photo waits for the next picture of the world, as the game has forgotten how far away everything in this one is. */
    private boolean waits;
    private final Frost soft = new Frost();
    private Mode mode = Mode.PHOTO, before = Mode.PHOTO;
    private boolean selfie;
    private boolean shoot;
    /** When the last photo was taken, the camera turned, another mode began, and the finger touched something in the picture. */
    private long blink = -BLINK, flipped = -FLIP, shaped = -SHAPE, focused = -FOCUS, dialed = -DIAL;
    private int pictures;
    private final Vector2f focus = new Vector2f(), start = new Vector2f(), last = new Vector2f();
    private float lightFrom, zoomFrom;
    private Grab grab = Grab.NOTHING;
    private boolean moved, dial;
    /** A photo that's taken later: by the timer, or as soon as there's light. Zero is none. */
    private long fires, lit;
    private int second;
    private boolean lamp;
    /** Whether the picture gets another shape with the next mode. */
    private boolean blurs;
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
        tape = new LiveTape(phone);
        glance = new Glance(phone, new Live(phone, finder, () -> new float[]{Canvas.X, PHOTO, Canvas.WIDTH, high(Mode.SIRI)}));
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
        if (!phone.look().liveKept) phone.look().liveOn = true;
    }

    @Override
    void start(String how) {
        if (busy()) return;
        if (how.equals("selfie") != selfie) turn();
        to(switch (how) {
            case "video" -> Mode.VIDEO;
            case "siri" -> Mode.SIRI;
            case "portrait" -> Mode.PORTRAIT;
            case "slow" -> Mode.SLOW;
            case "lapse" -> Mode.LAPSE;
            case "pano" -> Mode.PANO;
            default -> Mode.PHOTO;
        });
    }

    @Override
    void closed() {
        phone.films.cut();
        if (sweep.runs()) sweep();
        glance.close();
        turn(false);
        lampOff();
        fires = lit = 0;
        options = dial = false;
        grab = Grab.NOTHING;
        finder.close();
        posing.close();
        soft.close();
        tape.close();
        stencil.close();
        waits = false;
    }

    /** Whether what happens around a photo is filmed too. */
    private boolean live() {
        return mode == Mode.PHOTO && phone.look().live && phone.look().liveOn;
    }

    /** Whether it's in the middle of something that takes a while. */
    private boolean busy() {
        return phone.films.filming() || sweep.runs();
    }

    /** The world has just been drawn, and the game still knows how far away all of it is. */
    void world() {
        // Next to the hand, a selfie has a picture of its own.
        if (finder.lensed()) return;
        if (mode == Mode.PORTRAIT) posing.measure(posing.world.get(), phone.beam.sight(), finder, selfie, pace);
        else if (shoot) stencil.measure(posing.world.get(), phone.beam.sight());
    }

    /** How long the last picture took, in seconds. */
    private float pace;

    @Override
    boolean back() {
        if (mode == Mode.SIRI && glance.back()) return true;
        if (!options) return false;
        options = false;
        return true;
    }

    @Override
    void tick() {
        // Only while it's up, or the player couldn't see where they're going.
        turn(selfie && phone.up());
        if (mode == Mode.SIRI && !phone.locked()) glance.open();
        else glance.rest();
        // It wants a yes, or to say what it does before it listens for the first time.
        if (phone.siri.covers()) phone.finger();
        if (phone.films.filming() && phone.shut()) phone.films.cut();
        if (sweep.runs() && phone.shut()) sweep();
        tape.tick();
        // Nobody's looking through it.
        if (phone.shut() && !tape.rests()) tape.close();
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
    @Override
    public void flip() {
        if (mode == Mode.SIRI) {
            glance.write();
            return;
        }
        if (!mode.turns()) return;
        if (Util.getMeasuringTimeMs() - flipped >= FLIP) turn();
    }

    private void turn() {
        soften();
        flipped = Util.getMeasuringTimeMs();
        selfie = !selfie;
        tape.cut();
        finder.reset();
        posing.forget();
        finder.print = null;
        dial = false;
        focused = -FOCUS;
        tick();
    }

    /** Remembers what's there now, out of focus, for the way to something else. */
    private void soften() {
        soft.take(++pictures, -1, c -> finder.draw(c, Canvas.X, Canvas.Y, Canvas.WIDTH, high(mode)));
    }

    private void to(Mode other) {
        if (other == mode || busy()) return;
        // The picture stays the same between those two.
        blurs = mode.films() || other.films() || selfie;
        if (blurs) soften();
        if (mode == Mode.SIRI) glance.close();
        // There's nothing to ask about from the front, and nothing to go around.
        if (!other.turns() && selfie) turn();
        if (other != Mode.PORTRAIT) posing.close();
        finder.print = null;
        // As close as that one gets, and not as far.
        if (other == Mode.PORTRAIT && finder.zoom() < 1) finder.zoom(1, selfie);
        if (other == Mode.SIRI || other == Mode.PANO) {
            options = dial = false;
            finder.light = 0;
            focused = -FOCUS;
        }
        before = mode;
        mode = other;
        fires = 0;
        shaped = Util.getMeasuringTimeMs();
    }

    private void next(int by) {
        int at = mode.ordinal() + by;
        if (at >= 0 && at < Mode.values().length) to(Mode.values()[at]);
    }

    @Override
    public Viewfinder finder() {
        return finder;
    }

    @Override
    public boolean sees() {
        return true;
    }

    @Override
    public void zoom(double in) {
        if (sweep.runs()) return;
        closer(finder.zoom() * (float) Math.pow(1.15, in));
        dialed = Util.getMeasuringTimeMs();
    }

    private void closer(float to) {
        finder.zoom(mode == Mode.PORTRAIT ? Within.of(to, 1, NEAREST) : to, selfie);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (mode == Mode.PORTRAIT && LightWheel.has(at, LIGHTS) && Math.abs(down) > 0.3) {
            int by = down > 0 ? 1 : -1;
            posing.style = posing.opens ? posing.style.f(Opening.next(posing.style.f(), by)) : posing.style.light(LightWheel.next(posing.style.light(), by));
        } else zoom(-down);
    }

    @Override
    boolean key(KeyInput input) {
        if (glance.writes()) {
            glance.key(input);
            return true;
        }
        if (!input.isEnterOrSpace()) return false;
        shoot();
        return true;
    }

    @Override
    boolean typing() {
        return glance.writes();
    }

    @Override
    void type(String text) {
        glance.field.type(text);
    }

    // ---------------------------------------------------------------- the finger

    private static float top(Mode mode) {
        return mode.films() ? VIDEO : PHOTO;
    }

    private static float high(Mode mode) {
        return mode.films() ? (float) Canvas.WIDTH * Films.HEIGHT / Films.WIDTH : Canvas.WIDTH / Photos.SHAPE;
    }

    @Override
    boolean touches(Vector2f at) {
        return at.y >= top(mode) && at.y < KEYS - RING - 1 || modes(at);
    }

    private boolean modes(Vector2f at) {
        return !busy() && Math.abs(at.y - BAR) < TURN / 2 + 1 && Math.abs(at.x - Canvas.MIDDLE) < Math.max(20, shown / 2) + 1;
    }

    /** Whether it's on the row of lenses, or on the dial that comes out of it. */
    private boolean lenses(Vector2f at) {
        return !selfie && mode != Mode.SIRI && !sweep.runs() && (dial ? at.y > zoomed() - 15 && at.y < zoomed() + 6 : Math.abs(at.y - zoomed()) < 5.5F && Math.abs(at.x - Canvas.MIDDLE) < 20);
    }

    /** The lights are where the lenses are otherwise, so those are above them. */
    private float zoomed() {
        return mode == Mode.PORTRAIT ? ZOOM - 17 : ZOOM;
    }

    private float[] stops() {
        return mode == Mode.PORTRAIT ? CLOSE : STOPS;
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
        last.set(at);
        aims = mode;
        stripFrom = strip;
        if (mode == Mode.SIRI) {
            grab = modes(at) ? Grab.MODES : Grab.LOOK;
            return;
        }
        if (onPanel(at)) {
            grab = light.has(at) ? Grab.LIGHT : Grab.NOTHING;
            if (grab == Grab.LIGHT) finder.light = light.grab(at, finder.light / 2 + 0.5F) * 2 - 1;
        } else grab = modes(at) ? Grab.MODES : lenses(at) ? Grab.ZOOM : mode == Mode.PORTRAIT && LightWheel.has(at, LIGHTS) ? posing.opens ? Grab.OPENING : Grab.LIGHTS
            : mode == Mode.PANO && Sweep.has(at, BAND) ? Grab.SWEEP : Grab.PICTURE;
        if (grab == Grab.LIGHTS) posing.wheel.down();
        if (grab == Grab.OPENING) posing.opening.down(posing.style.f());
    }

    @Override
    void drag(Vector2f at) {
        float right = at.x - start.x, down = at.y - start.y;
        if (Math.abs(right) > 2 || Math.abs(down) > 2) moved = true;
        if (grab == Grab.LIGHT) finder.light = light.to(at) * 2 - 1;
        if (!moved) return;
        if (grab == Grab.LOOK) {
            // The world comes along with the finger.
            var client = MinecraftClient.getInstance();
            float turn = client.options.getFov().getValue() / high(mode) / finder.shown() / 0.15F;
            if (client.player != null) client.player.changeLookDirection((last.x - at.x) * turn, (last.y - at.y) * turn);
        }
        last.set(at);
        if (grab == Grab.ZOOM) {
            dial = true;
            dialed = Util.getMeasuringTimeMs();
            closer(zoomFrom * (float) Math.exp(-right / DIAL_STEP));
        }
        if (grab == Grab.LIGHTS) posing.style = posing.style.light(posing.wheel.drag(right));
        if (grab == Grab.OPENING) posing.style = posing.style.f(posing.opening.drag(right));
        // A panorama has the light it started with.
        if (sweep.runs()) return;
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
            // A long way goes past several of them, and a short one to the next.
            if (moved && aims != mode) to(aims);
            else if (moved) next(right > 4 ? -1 : right < -4 ? 1 : 0);
            else for (Mode one : Mode.values()) if (places[one.ordinal()][0] <= at.x && at.x < places[one.ordinal()][1]) to(one);
        }
        if (was == Grab.ZOOM && !moved) {
            if (dial) dial = false;
            else tapLens(at.x);
        }
        if (was == Grab.LIGHTS) posing.style = posing.style.light(posing.wheel.up(at, posing.style.light()));
        if (was == Grab.SWEEP) {
            // The arrow points the other way after a touch, and never on the way.
            if (sweep.runs()) return;
            if (!moved) sweep.right = !sweep.right;
            else if (Math.abs(right) > 12) next(right > 0 ? -1 : 1);
            return;
        }
        if (was == Grab.LOOK && !moved && !glance.tap(at)) phone.aim();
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
        focus.set(Within.of(at.x, Canvas.X + 9, Canvas.RIGHT - 14), Within.of(at.y, top + 10, zoomed() - 14));
        focused = Util.getMeasuringTimeMs();
    }

    private void tapLens(float x) {
        float[] stops = stops();
        finder.zoom(stops[Within.of((int) ((x - (Canvas.MIDDLE - stops.length * LENS / 2)) / LENS), 0, stops.length - 1)], false);
    }

    // ---------------------------------------------------------------- taking something

    @Override
    public void shoot() {
        if (mode == Mode.SIRI) {
            glance.talk();
            return;
        }
        if (mode.films()) {
            roll();
            return;
        }
        if (mode == Mode.PANO) {
            sweep();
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

    /** Starts to go around, or ends it. */
    private void sweep() {
        boolean on = !sweep.runs();
        if (on) {
            Facts.Fact fact = Facts.here(false, finder.zoom());
            options = dial = false;
            sweep.begin(finder, fact);
            // Nobody can turn around with a finger on the glass.
            phone.aim();
            if (!sweep.runs()) return;
        } else {
            float light = finder.light;
            sweep.end(finder, (image, fact) -> phone.photos.panorama(image, light, fact, file -> {
            }));
        }
        Notices.sound(on ? SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value() : SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), on ? 1.5F : 1.2F, 0.4F);
    }

    private void roll(boolean on) {
        Notices.sound(on ? SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value() : SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), on ? 1.5F : 1.2F, 0.4F);
        options = false;
        if (on) phone.films.film(selfie, finder.zoom(), mode == Mode.LAPSE ? Films.Kind.LAPSE : mode == Mode.SLOW ? Films.Kind.SLOW : Films.Kind.VIDEO);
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
        phone.lamp(true);
    }

    private void lampOff() {
        if (lamp) phone.lamp(false);
        lamp = false;
    }

    private void photo() {
        blink = Util.getMeasuringTimeMs();
        Notices.sound(SoundEvents.ITEM_SPYGLASS_USE, 1.4F, 1);
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.8F, 0.5F);
        Facts.Fact fact = Facts.here(selfie, finder.zoom());
        float crop = finder.crop(), light = finder.light;
        fact.seen.addAll(finder.players(Photos.SHAPE));
        fact.scene = finder.scene(Photos.SHAPE);
        // Whatever comes back first waits for the other one.
        CompletableFuture<Path> saved = new CompletableFuture<>();
        if (finder.lensed()) stencil.measure(finder.depth(), finder.sight());
        // In the hand, the game draws that into the picture too.
        GpuTextureView hand = finder.lensed() || phone.up() ? null : MinecraftClient.getInstance().getFramebuffer().getDepthAttachmentView();
        stencil.cut(mode == Mode.PORTRAIT ? posing.far() : stencil.far(), finder, fact.scene, hand, which -> saved.thenAccept(photo -> phone.photos.cutouts(photo, which)));
        if (live()) saved.thenAccept(tape.shoot());
        if (mode == Mode.PORTRAIT && posing.ready()) {
            Portrait how = posing.sitter.portrait(posing.style);
            posing.take(finder, (image, far) -> phone.photos.portrait(image, far, crop, light, fact, how, saved::complete));
        } else finder.take(image -> phone.photos.save(image, crop, light, fact, saved::complete));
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
            pace = seconds;
            if (mode == Mode.PORTRAIT) {
                if (finder.lensed()) posing.measure(finder.depth(), finder.sight(), finder, selfie, seconds);
                posing.develop(finder, seconds);
                finder.print = posing.print();
            }
            phone.films.see(finder);
            if (sweep.runs() && sweep.see(finder)) sweep();
            if (live() && now - flipped >= FLIP) tape.see(finder);
            else if (!live() && !tape.rests()) tape.close();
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
        if (mode == Mode.SIRI) {
            glance.draw(c, Math.min(top + high, KEYS - Glance.RING - 1.5F) - 2, seconds);
            closer(c, now);
        } else if (!selfie && !sweep.runs() && now - flipped > FLIP) lenses(c, now);
        if (mode == Mode.PORTRAIT) portrait(c, seconds);
        if (mode == Mode.PANO && shape > 0.6F) sweep.draw(c, finder, BAND);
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
        // One picture later, somebody can be lifted out of it.
        if (!waits && !finder.lensed() && mode != Mode.PORTRAIT && !stencil.fresh()) {
            waits = true;
            return;
        }
        shoot = waits = false;
        photo();
        lampOff();
    }

    private void picture(Canvas c, long now, float top, float high, float shape) {
        float turn = Math.clamp((now - flipped) / (float) FLIP, 0, 1), side = Math.abs((float) Math.cos(Math.PI * turn)), wide = Canvas.WIDTH * side, x = Canvas.MIDDLE - wide / 2;
        if (turn >= 0.5F && turn < 1 || turn >= 1) finder.draw(c, x, top, wide, high);
        // On its way it's only as sharp as something that moves.
        float blur = turn < 1 ? turn < 0.5F ? 1 : 1 - (turn - 0.5F) * 2 : blurs ? 1 - shape : 0;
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
        float[] stops = stops();
        float x = Canvas.MIDDLE - stops.length * LENS / 2, y = zoomed();
        c.box(x - 0.6F, y - LENS / 2 - 0.6F, stops.length * LENS + 1.2F, LENS + 1.2F, LENS / 2 + 0.6F, 0x38000000);
        // The one that's used is the last one that isn't too close.
        int on = 0;
        for (int i = 0; i < stops.length; i++) if (finder.zoom() >= stops[i] - 0.01F) on = i;
        for (int i = 0; i < stops.length; i++) {
            boolean here = i == on, hover = c.mouse != null && Math.abs(c.mouse.y - y) < LENS / 2 && c.mouse.x >= x && c.mouse.x < x + LENS;
            float middle = x + LENS / 2, round = here ? 3.9F : 2.9F, size = here ? 0.38F : 0.34F;
            c.disc(middle, y, round, hover ? 0xB3303034 : 0x8C101012);
            c.boldCentered(label(here ? zoom : stops[i], here), middle, y - 3.5F * size, size, here ? Canvas.YELLOW : Canvas.WHITE);
            x += LENS;
        }
    }

    /** A large wheel of which only the top can be seen. */
    private void dial(Canvas c, float zoom) {
        float middle = Canvas.MIDDLE, row = zoomed(), y = row - 9 + ROUND, from = row - 14;
        c.clip(from, mode == Mode.PORTRAIT ? row + 5 : mode.films() ? KEYS - RING - 1 : PHOTO + high(Mode.PHOTO));
        c.disc(middle, y, ROUND + 4.5F, 0x80101012);
        double least = Math.log(mode == Mode.PORTRAIT ? 1 : Viewfinder.WIDEST), most = Math.log(mode == Mode.PORTRAIT ? NEAREST : Viewfinder.CLOSEST), here = Math.log(zoom);
        for (float stop = 0; stop < MARKS.length - 1; stop++) {
            float a = MARKS[(int) stop], b = MARKS[(int) stop + 1];
            for (int i = 0; i <= 10; i++) {
                double at = Math.log(a) + (Math.log(b) - Math.log(a)) * i / 10, angle = (at - here) * DIAL_STEP / ROUND;
                if (at < least - 0.001 || at > most + 0.001 || Math.abs(angle) > 0.62) continue;
                boolean large = i % 10 == 0;
                float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle), in = ROUND - (large ? 2.6F : 1.7F);
                c.line(middle + sin * in, y - cos * in, middle + sin * ROUND, y - cos * ROUND, large ? 0.4F : 0.24F, large ? Canvas.WHITE : 0xB3FFFFFF);
                if (large && i == 0 || i == 10 && b == (mode == Mode.PORTRAIT ? NEAREST : MARKS[MARKS.length - 1])) {
                    float round = ROUND - 6;
                    c.boldCentered(label(i == 0 ? a : b, false), middle + sin * round, y - cos * round - 1.2F, 0.33F, Canvas.WHITE);
                }
            }
        }
        c.line(middle, y - ROUND - 2.4F, middle, y - ROUND + 2.6F, 0.5F, Canvas.YELLOW);
        String text = label(zoom, true);
        c.box(middle - 5, row - 21.8F, 10, 6, 3, 0x99101012);
        c.clip();
        c.box(middle - 5, row - 21.8F, 10, 6, 3, 0x99101012);
        c.boldCentered(text, middle, row - 18.8F - 3.5F * 0.4F, 0.4F, Canvas.YELLOW);
    }

    /** How close it is, for a moment after the wheel has turned. */
    private void closer(Canvas c, long now) {
        if (now - dialed > DIAL) return;
        String text = label(finder.shown(), true);
        c.box(Canvas.MIDDLE - 5, PHOTO + 3, 10, 6, 3, 0x99101012);
        c.boldCentered(text, Canvas.MIDDLE, PHOTO + 6 - 3.5F * 0.4F, 0.4F, Canvas.YELLOW);
    }

    // ---------------------------------------------------------------- portraits

    /** The lights, or how soft it is, and what's in the way of a good one. */
    private void portrait(Canvas c, float seconds) {
        Sitter.Trouble trouble = posing.trouble();
        boolean ready = trouble == Sitter.Trouble.NONE;
        if (posing.opens) {
            c.box(Canvas.X + 8, LIGHTS - 4.2F, Canvas.WIDTH - 16, 8.4F, 4.2F, 0x73000000);
            posing.opening.draw(c, posing.style.f(), Portrait.Style.USUAL.f(), LIGHTS, seconds);
        } else if (!dial) posing.wheel.draw(c, posing.style.light(), LIGHTS, seconds, false);
        if (!ready) hint(c, trouble.title(), PHOTO + 4.6F);
        if (dial) return;
        String title = posing.opens ? Portrait.label(posing.style.f()) : posing.style.light().title();
        float size = 0.32F, wide = c.boldWidth(title) * size + 4.4F, y = LIGHTS - 8.2F;
        c.box(Canvas.MIDDLE - wide / 2, y - 2.2F, wide, 4.4F, 1.3F, ready ? 0xFFFFD60A : 0x8C101012);
        c.boldCentered(title, Canvas.MIDDLE, y - 3.5F * size + 0.1F, size, ready ? Canvas.BLACK : Canvas.WHITE);
    }

    private static void hint(Canvas c, String text, float y) {
        float size = 0.36F, wide = c.width(text) * size + 6;
        c.box(Canvas.MIDDLE - wide / 2, y - 2.6F, wide, 5.2F, 1.6F, 0x8C101012);
        c.centered(text, Canvas.MIDDLE, y - 3.5F * size + 0.1F, size, Canvas.WHITE);
    }

    // ---------------------------------------------------------------- slow motion

    /** How often it films every second, which a touch changes, and what the game has enough pictures for. */
    private void speed(Canvas c, float y) {
        int rate = phone.look().slowRate, shows = MinecraftClient.getInstance().getCurrentFps();
        String text = Canvas.say("camera.rate", rate);
        float size = 0.36F, wide = c.boldWidth(text) * size + 6;
        boolean lit = c.lit(c.spot(Canvas.MIDDLE - wide / 2 - 1, y - 4, wide + 2, 8, () -> {
            phone.look().slowRate = rate == 240 ? 120 : 240;
            phone.settings.changed();
        }));
        pane(c, Canvas.MIDDLE - wide / 2, y - 3, wide, 6, lit ? LIGHTER : GLASS);
        c.boldCentered(text, Canvas.MIDDLE, y - 3.5F * size + 0.1F, size, Canvas.WHITE);
        float much = Slow.much(Math.min(rate, shows));
        if (shows <= 0 || shows >= rate * 0.95F) return;
        String times = String.format(Locale.ROOT, much >= 3.95F ? "%.0f" : "%.1f", much);
        hint(c, much < 1.15F ? Canvas.say("camera.too_slow") : Canvas.say("camera.slower", times), y + 7);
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
        if (mode == Mode.SIRI || mode == Mode.PANO) return;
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
        if (mode == Mode.SLOW) speed(c, y);
        if (mode == Mode.PHOTO && phone.look().live) live(c, y);
        if (mode == Mode.PORTRAIT) key(c, Canvas.Mark.APERTURE, Canvas.RIGHT - 16.4F, y, 7, posing.opens, () -> posing.opens = !posing.opens);
        if (!mode.films()) key(c, flash ? Canvas.Mark.BOLT : Canvas.Mark.FLASH_OFF, Canvas.X + 8, y, 7, flash, () -> flash = !flash);
        else key(c, Canvas.Mark.BOLT, Canvas.X + 8, y, 7, phone.look().flashlight, () -> phone.lamp(!phone.look().flashlight));
        key(c, Canvas.Mark.OPTIONS, Canvas.RIGHT - 8, y, 7, options, () -> options = !options);
    }

    /** The button for Live Photos, and for a moment what it does now. While one is taken, that's there until it's over. */
    private void live(Canvas c, float y) {
        Look look = phone.look();
        float x = Canvas.RIGHT - 16.4F, size = 7, in = size * 0.7F;
        boolean on = look.liveOn, lit = c.lit(c.spot(x - size / 2 - 0.5F, y - size / 2 - 0.5F, size + 1, size + 1, () -> {
            look.liveOn = !look.liveOn;
            phone.settings.changed();
            said = Util.getMeasuringTimeMs();
        }));
        pane(c, x - size / 2, y - size / 2, size, size, lit ? LIGHTER : GLASS);
        c.mark(on ? Canvas.Mark.LIVE : Canvas.Mark.LIVE_OFF, x - in / 2, y - in / 2, in, on ? Canvas.YELLOW : Canvas.WHITE);
        float since = Util.getMeasuringTimeMs() - said, part = on && tape.taking() ? 1 : Math.clamp(Math.min(since / 120, (SAYS - since) / 260), 0, 1);
        if (part <= 0.02F) return;
        String text = Canvas.say(on ? "camera.live" : "camera.live_off");
        float tall = 0.32F, wide = c.boldWidth(text) * tall + 4.6F;
        c.box(Canvas.MIDDLE - wide / 2, y - 2.2F, wide, 4.4F, 1.3F, Math.round(255 * part) << 24 | (on ? 0xFFD60A : 0x3A3A3E));
        c.boldCentered(text, Canvas.MIDDLE, y - 3.5F * tall + 0.1F, tall, Math.round(255 * part) << 24 | (on ? 0 : 0xFFFFFF));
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
        c.fade(Canvas.X, KEYS - 12, Canvas.WIDTH, Canvas.BOTTOM - KEYS + 12, 0, 0x00000000, mode.films() ? 0x66000000 : 0x00000000, mode.films() ? 0xA6000000 : 0x00000000);
        boolean asks = mode == Mode.SIRI;
        if (asks) glance.keys(c, KEYS);
        else shutter(c, now, films);
        if (films) {
            // A photo in between.
            boolean lit = c.lit(c.spot(Canvas.X + 5, BAR - 5, 10, 10, () -> shoot = true));
            c.disc(Canvas.X + 9.5F, BAR, TURN / 2, Canvas.WHITE);
            c.disc(Canvas.X + 9.5F, BAR, TURN / 2 - 0.6F, Canvas.BLACK);
            c.disc(Canvas.X + 9.5F, BAR, lit ? 3.2F : 3.6F, Canvas.WHITE);
        } else if (!sweep.runs()) {
            boolean open = c.mouse != null && modes(c.mouse) || grab == Grab.MODES;
            wide.go(open, seconds * 12);
            modes(c, wide.part, seconds);
            if (!asks && wide.part < 0.5F) last(c);
        }
        if ((films || wide.part < 0.5F) && mode.turns()) key(c, Canvas.Mark.SWAP_CAMERA, Canvas.RIGHT - 9.5F, BAR, TURN, false, this::flip);
    }

    private void shutter(Canvas c, long now, boolean films) {
        boolean lit = c.lit(c.spot(Canvas.MIDDLE - RING - 1, KEYS - RING - 1, 2 * RING + 2, 2 * RING + 2, this::shoot)), pressed = now - blink < 180;
        // Slow motion has twice as many ticks, as there's more in every second.
        int ticks = mode == Mode.LAPSE ? 60 : mode == Mode.SLOW ? 120 : 0;
        for (int i = 0; i < ticks; i++) {
            double angle = Math.PI * 2 * i / ticks;
            float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle), in = RING - (i % (ticks / 4) == 0 ? 1.3F : 0.8F);
            boolean past = films && i < phone.films.filmed() * (ticks / 60) / 1000 % ticks;
            c.line(Canvas.MIDDLE + sin * in, KEYS - cos * in, Canvas.MIDDLE + sin * RING, KEYS - cos * RING, ticks > 60 ? 0.15F : 0.24F, past ? Canvas.RED : Canvas.WHITE);
        }
        if (ticks == 0) {
            c.disc(Canvas.MIDDLE, KEYS, RING, Canvas.WHITE);
            c.disc(Canvas.MIDDLE, KEYS, RING - 0.62F, 0xFF000000);
        }
        if (sweep.runs()) {
            c.box(Canvas.MIDDLE - 2.3F, KEYS - 2.3F, 4.6F, 4.6F, 1, Canvas.WHITE);
            return;
        }
        if (!mode.films()) {
            c.disc(Canvas.MIDDLE, KEYS, pressed ? 4.7F : lit ? 5.1F : 5.35F, fires != 0 ? 0xFFB8B8BC : Canvas.WHITE);
            return;
        }
        float half = (ticks > 0 ? 4.7F : lit ? 5.1F : 5.35F) * (1 - rolling) + 2.5F * rolling;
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

    /** How much of the row of modes shows by itself. */
    private static final float ROW = 40, GAP = 5.6F, FADES = 6;
    /** Where the row is and how wide the glass on the chosen one, on their way to another one. */
    private float strip = -1, stripFrom = -1, pill, shown;
    /** The one that's under the middle while somebody pulls the row. */
    private Mode aims = Mode.PHOTO;

    /** The ones next to the chosen one, or as many as there's room for when somebody wants another one. They fade away at the ends. */
    private void modes(Canvas c, float part, float seconds) {
        Mode[] all = Mode.values();
        float[] starts = new float[all.length + 1];
        for (int i = 0; i < all.length; i++) starts[i + 1] = starts[i] + c.boldWidth(all[i].title()) * SMALL + GAP;
        boolean pulled = grab == Grab.MODES && moved && stripFrom >= 0;
        if (pulled) {
            // It stays under the finger, and the one that's in the middle is next.
            strip = Within.of(stripFrom - (last.x - start.x), starts[1] / 2, (starts[all.length - 1] + starts[all.length]) / 2);
            for (int i = 0; i < all.length; i++) if (strip >= starts[i]) aims = all[i];
        }
        Mode on = pulled ? aims : mode;
        float total = starts[all.length], wide = starts[on.ordinal() + 1] - starts[on.ordinal()], middle = starts[on.ordinal()] + wide / 2;
        if (!pulled) strip = strip < 0 ? middle : Phone.toward(strip, middle, seconds * 16);
        pill = pill == 0 ? wide : Phone.toward(pill, wide, seconds * 16);
        float narrow = Math.min(total, ROW), width = narrow + (Math.min(total, Canvas.WIDTH - 7) - narrow) * part, off = Within.of(strip - width / 2, 0, total - width), x = Canvas.MIDDLE - width / 2, high = TURN;
        shown = width;
        pane(c, x - 0.9F, BAR - high / 2, width + 1.8F, high, GLASS);
        float from = x + strip - off - pill / 2;
        c.box(from, BAR - high / 2 + 0.8F, pill, high - 1.6F, high / 2 - 0.8F, 0x2EFFFFFF);
        c.rim(from, BAR - high / 2 + 0.8F, pill, high - 1.6F, high / 2 - 0.8F, 0.55F);
        for (int i = 0; i < all.length; i++) {
            float at = x + starts[i] - off, end = x + starts[i + 1] - off;
            places[i][0] = Math.max(at, x);
            places[i][1] = Math.min(end, x + width);
            boolean hover = all[i] != on && c.mouse != null && modes(c.mouse) && c.mouse.x >= places[i][0] && c.mouse.x < places[i][1];
            String title = all[i].title();
            for (int j = 0; j < title.length(); j++) {
                float left = at + GAP / 2 + c.boldWidth(title.substring(0, j)) * SMALL, right = at + GAP / 2 + c.boldWidth(title.substring(0, j + 1)) * SMALL;
                // Only on the side where there's more.
                float clear = Math.min(off > 0.1F ? (left - x) / FADES : 1, off < total - width - 0.1F ? (x + width - right) / FADES : 1);
                int alpha = Math.round(255 * Math.clamp(clear, 0, 1));
                if (alpha > 5) c.bold(title.substring(j, j + 1), left, BAR - 3.5F * SMALL, SMALL, alpha << 24 | (all[i] == on ? Canvas.YELLOW : hover ? 0xFFD0D0D4 : Canvas.WHITE) & 0xFFFFFF);
            }
        }
    }
}
