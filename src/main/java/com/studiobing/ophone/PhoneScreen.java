package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.BooleanSupplier;

/** While the phone is in front of the face: the mouse is the finger. The game goes on, and walking still works. */
final class PhoneScreen extends Screen {
    /** What the finger is doing since it came down. */
    private enum Finger {
        NONE,
        /** The picture of the screen in the corner. */
        SNAP,
        /** Makes the flashlight in the island stronger, weaker, wider or narrower. */
        TORCH,
        /** Pushes the lock screen up, looks through what's on it, or holds it to change it. */
        LOCK,
        /** One of the things on the lock screen, to the side to get rid of it. */
        PUSH,
        /** The list below the lock screen while it's being changed. */
        FRONT,
        /** Something of the page's own, like a website. */
        PAGE,
        /** On the home screen, to open something, to go to another page, or to hold something until it can be moved. */
        HOME,
        /** Not clear yet whether it's a tap or a swipe. */
        PRESS,
        SCROLL,
        /** Up from the bottom takes the app along, which goes home, or to the open apps when it stops on the way. */
        LINE,
        /** From the left side goes back. */
        EDGE,
        /** Down from the top brings the lock screen on the left and the controls on the right. */
        TOP, FALL,
        /** The black pill at the top, which opens up when it's held. */
        ISLAND,
        /** And takes them back up. */
        SHUT,
        /** Something of the page that comes from below. */
        SHEET,
        /** A notice that can be pushed back up. */
        BANNER,
        /** The open apps, sideways to look through them and up to close one. */
        APPS,
        /** A slider in the controls, or a control that's being moved. */
        CONTROL,
        /** One of the keys on the phone's side, which go on while they're held. */
        KEY
    }

    private static final float TAP = 2.5F;
    private final Phone phone;
    private Finger finger = Finger.NONE;
    /** What the right mouse button looks around in. */
    private @Nullable SitePage looks;
    private Vector2f start = new Vector2f(), last = new Vector2f();
    /** Where it was when it last really moved, when that was, and how fast it is, in the phone's pixels a millisecond. */
    private final Vector2f still = new Vector2f(), speed = new Vector2f();
    private long moved, before;
    private Page.@Nullable Sheet sheet;
    private Canvas.@Nullable Spot pressed;

    PhoneScreen(Phone phone) {
        super(Text.translatable("ophone.phone"));
        this.phone = phone;
    }

    private static List<KeyBinding> legs() {
        var options = MinecraftClient.getInstance().options;
        return List.of(options.forwardKey, options.backKey, options.leftKey, options.rightKey, options.jumpKey, options.sneakKey, options.sprintKey);
    }

    @Override
    protected void init() {
        // Opening a menu lets go of every key, so whoever was running would stop.
        for (KeyBinding key : legs()) {
            InputUtil.Key bound = InputUtil.fromTranslationKey(key.getBoundKeyTranslationKey());
            if (bound.getCategory() == InputUtil.Type.KEYSYM && bound.getCode() > 0 && InputUtil.isKeyPressed(client.getWindow(), bound.getCode())) KeyBinding.setKeyPressed(bound, true);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // The world stays clear.
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        draws();
        phone.draw(context, client.mouse.getX() / client.getWindow().getWidth() * client.getWindow().getFramebufferWidth(),
            client.mouse.getY() / client.getWindow().getHeight() * client.getWindow().getFramebufferHeight());
    }

    /** Before every picture. */
    void draws() {
        phone.stopped = finger == Finger.LINE && rests();
        if (Util.getMeasuringTimeMs() - rightAt > WAITS) goesBack();
    }

    /** Whether the finger is down. */
    boolean busy() {
        return finger != Finger.NONE || looks != null;
    }

    /** Pictures and videos from the computer go to Photos. */
    @Override
    public void onFilesDropped(List<java.nio.file.Path> paths) {
        phone.photos.bring(paths);
    }

    @Override
    public void removed() {
        leave();
        phone.lower();
        super.removed();
    }

    /** The finger is gone, whatever it was doing. */
    void leave() {
        cancel();
        waits = false;
        if (looks != null) looks.look(Web.Touch.UP, new Vector2f(Canvas.MIDDLE, Canvas.Y + Canvas.HEIGHT / 2F));
        looks = null;
    }

    private Vector2f on(double x, double y) {
        double pixels = client.getWindow().getScaleFactor();
        return phone.under(x * pixels, y * pixels);
    }

    // ---------------------------------------------------------------- the finger

    /** Whatever goes wrong while an app is used ends the app and lets go of it. */
    private boolean safely(BooleanSupplier what) {
        boolean[] answer = {true};
        if (phone.safely(() -> answer[0] = what.getAsBoolean())) return answer[0];
        finger = Finger.NONE;
        looks = null;
        pressed = null;
        waits = false;
        return true;
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        return safely(() -> clicked(click, doubled));
    }

    private boolean clicked(Click click, boolean doubled) {
        Vector2f at = on(click.x(), click.y());
        if (at.x < -9 || at.x > Pose.WIDTH + 9 || at.y < -6 || at.y > Pose.HEIGHT + 6) {
            if (click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) close();
            return true;
        }
        long now = Util.getMeasuringTimeMs();
        if (phone.look().snaps && both(click.button(), at, now)) {
            leave();
            phone.snaps.take();
            return true;
        }
        if (click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) leftAt = now;
        if (click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) rightAt = now;
        if (click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && phone.page() instanceof SitePage site && !phone.locked() && site.looks(at)) {
            looks = site;
            site.look(Web.Touch.DOWN, at);
            return true;
        }
        // The left one could still come, and then it's both.
        if (click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && phone.look().snaps) waits = true;
        else if (click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT || click.button() == GLFW.GLFW_MOUSE_BUTTON_4) phone.back();
        if (click.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return true;
        start.set(at);
        last.set(at);
        still.set(at);
        speed.set(0, 0);
        moved = before = Util.getMeasuringTimeMs();
        pressed = phone.spot(at);
        finger = begin(at);
        phone.holdsLine = finger == Finger.LINE;
        if (finger == Finger.PAGE) phone.page().down(at);
        if (finger == Finger.HOME) phone.home.down(at);
        if (finger == Finger.APPS) phone.shade.deck.grab(at);
        if (finger == Finger.KEY) {
            pressed.action().run();
            phone.holds(pressed.action() == phone.up ? 1 : -1);
        }
        if (finger == Finger.ISLAND) phone.island.press();
        if (finger == Finger.LOCK && pressed == null && !phone.front.editing()) phone.front.hold();
        return true;
    }

    /** Nobody presses two buttons in the very same moment, so the second one has a little time, and the first one does nothing until then. */
    private static final int WAITS = 110, TOGETHER = 240;
    private long leftAt = -TOGETHER, rightAt = -TOGETHER;
    private boolean waits;

    /** Whether this is the second one of both. */
    private boolean both(int button, Vector2f at, long now) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) return (waits || looks != null) && now - rightAt < WAITS * 2;
        return button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && finger != Finger.NONE && now - leftAt < TOGETHER && at.distance(start) < TAP * 2;
    }

    private void goesBack() {
        if (!waits) return;
        waits = false;
        phone.back();
    }

    private Finger begin(Vector2f at) {
        Page page = phone.page();
        Shade shade = phone.shade;
        boolean glass = at.x >= Canvas.X && at.x < Canvas.RIGHT && at.y >= Canvas.Y && at.y < Canvas.BOTTOM;
        if (!glass) return pressed != null && (pressed.action() == phone.up || pressed.action() == phone.down) ? Finger.KEY : Finger.PRESS;
        if (phone.battery.dead()) return Finger.NONE;
        if (phone.snaps.has(at.x, at.y)) return Finger.SNAP;
        if (phone.siri.on()) return Finger.PRESS;
        if (phone.island.grabs(at.x, at.y)) return Finger.TORCH;
        // Next to it, it's in nobody's way.
        if (phone.island.free()) phone.island.shut();
        if (phone.island.isOpen()) return Finger.PRESS;
        if (phone.drops.covers()) return at.y >= Canvas.END && phone.drops.leaves() ? Finger.LINE : Finger.PRESS;
        if (phone.locked() && phone.front.editing()) return Finger.FRONT;
        if (!phone.sideways() && shade.over == Shade.Over.NONE && phone.island.has(at.x, at.y)) return Finger.ISLAND;
        if (phone.locked()) return Finger.LOCK;
        // Has to be answered first.
        if (phone.asked()) return Finger.PRESS;
        if (phone.sideways()) {
            // Its bottom is on the left then.
            if (at.x < Canvas.X + Pose.HOME) return Finger.LINE;
            return page.touches(at) ? Finger.PAGE : Finger.PRESS;
        }
        if (shade.over == Shade.Over.APPS) return at.y < Canvas.END ? Finger.APPS : Finger.LINE;
        if (at.y >= Canvas.END && (page != null || shade.over != Shade.Over.NONE || pressed == null && !phone.home.editing())) return Finger.LINE;
        // It's still coming back.
        if (shade.cards()) return Finger.PRESS;
        if (shade.over == Shade.Over.CONTROLS && shade.controls.down(at)) return Finger.CONTROL;
        if (shade.over != Shade.Over.NONE) return Finger.PRESS;
        if (at.y < Canvas.TOP) return pressed != null ? Finger.PRESS : Finger.TOP;
        if (phone.notices.banner() != null && at.y < Canvas.TOP + 24) return Finger.BANNER;
        if (page == null) return pressed == null ? Finger.HOME : Finger.PRESS;
        if (at.x < Canvas.X + 3 && pressed == null) return Finger.EDGE;
        return pressed == null && page.touches(at) ? Finger.PAGE : Finger.PRESS;
    }

    @Override
    public boolean mouseDragged(Click click, double byX, double byY) {
        return safely(() -> dragged(click, byX, byY));
    }

    private boolean dragged(Click click, double byX, double byY) {
        if (looks != null) {
            looks.look(Web.Touch.MOVE, on(click.x(), click.y()));
            return true;
        }
        if (finger == Finger.NONE) return false;
        Vector2f at = on(click.x(), click.y());
        float down = at.y - last.y;
        long now = Util.getMeasuringTimeMs();
        if (at.distance(still) > 0.6F) {
            still.set(at);
            moved = now;
        }
        if (now > before) {
            speed.lerp(new Vector2f(at).sub(last).div(now - before), 0.5F);
            before = now;
        }
        switch (finger) {
            case LOCK -> {
                if (at.distance(start) > TAP) phone.front.let();
                boolean list = phone.front.looksThrough(start);
                if (list && !phone.holdsLock && Math.abs(at.x - start.x) > TAP && Math.abs(at.x - start.x) > Math.abs(at.y - start.y)) finger = Finger.PUSH;
                else if (list && phone.front.scroll.most > 0 && !phone.holdsLock) phone.front.scroll.by(-down);
                else if (phone.holdsLock || start.y - at.y > TAP) {
                    phone.holdsLock = true;
                    phone.lift = Math.clamp((start.y - at.y) / Canvas.HEIGHT, 0, 1);
                }
            }
            case PUSH -> phone.front.push(phone.front.at(start), at.x - start.x);
            case FRONT -> {
                if (Math.abs(at.y - start.y) > TAP) {
                    sheet = phone.front.sheet(start, at.y - start.y);
                    if (sheet != null) {
                        finger = Finger.SHEET;
                        sheet.move(at.y - start.y);
                    } else if (phone.front.onSheet(start)) phone.front.slide(-down);
                }
            }
            case ISLAND -> {
                if (at.y - start.y > TAP) {
                    phone.island.release();
                    finger = phone.locked() ? Finger.LOCK : Finger.TOP;
                }
            }
            case TORCH -> {
                if (at.distance(start) > TAP) phone.island.drag(at.x - last.x, at.y - last.y);
            }
            case SNAP -> phone.snaps.push(at.x - start.x);
            case PAGE -> phone.page().drag(at);
            case HOME -> phone.home.drag(at);
            case PRESS -> {
                // It has been held long enough to come along.
                if (phone.shade.over == Shade.Over.CONTROLS && phone.shade.controls.holds()) {
                    finger = Finger.CONTROL;
                    phone.shade.controls.drag(at);
                } else if (Math.abs(at.y - start.y) > TAP) {
                    finger = swipe(at.y - start.y);
                    if (finger != Finger.PRESS) return mouseDragged(click, byX, byY);
                }
            }
            case TOP -> {
                if (start.x < Canvas.MIDDLE + 11) {
                    if (at.y > start.y) finger = Finger.FALL;
                } else if (at.y > start.y || phone.shade.pull.held) phone.shade.down(Shade.Over.CONTROLS, at.y);
            }
            case FALL -> phone.pull(at.y - Canvas.Y);
            case SHUT -> phone.shade.up(start.y - at.y);
            case SHEET -> sheet.move(at.y - start.y);
            case LINE -> {
                float up = up(at);
                Shade.Over over = phone.shade.over;
                if (over == Shade.Over.CONTROLS) phone.shade.up(up);
                else if (over == Shade.Over.NONE && phone.page() != null && (up > 1 || phone.card.held)) phone.card.follow(start.x, start.y, at.x, at.y, Math.max(0, up));
            }
            case BANNER -> phone.notices.pushed = Math.max(0, start.y - at.y);
            case SCROLL -> scroll(-(at.y - last.y));
            case APPS -> phone.shade.deck.drag(last, at);
            case CONTROL -> phone.shade.controls.drag(at);
            default -> {
            }
        }
        last.set(at);
        return true;
    }

    /** How far up from the bottom it has gone, which is on the left while the phone's on its side. */
    private float up(Vector2f at) {
        return phone.sideways() ? at.x - start.x : start.y - at.y;
    }

    /** What a finger that goes up or down is doing. */
    private Finger swipe(float down) {
        Shade shade = phone.shade;
        if (phone.drops.covers()) return (sheet = phone.drops.sheet(start, down)) == null ? Finger.PRESS : Finger.SHEET;
        if (phone.asked() || phone.sideways() || shade.over == Shade.Over.APPS) return Finger.PRESS;
        if (shade.over == Shade.Over.NONE) {
            // Also from the buttons up there.
            if (start.y < Canvas.TOP) return down > 0 ? Finger.TOP : Finger.PRESS;
            sheet = phone.page() != null ? phone.page().sheet(start, down) : phone.home.sheet(start, down);
            if (sheet != null) return Finger.SHEET;
        } else if (shade.over == Shade.Over.CONTROLS && !shade.controls.slides()) return down < 0 && !shade.controls.editing() ? Finger.SHUT : Finger.PRESS;
        return scrolls() ? Finger.SCROLL : Finger.PRESS;
    }

    private boolean scrolls() {
        return !phone.asked() && (phone.shade.over == Shade.Over.CONTROLS || phone.shade.over == Shade.Over.NONE && (phone.page() != null || phone.home.slides()));
    }

    private void scroll(float by) {
        if (phone.shade.over == Shade.Over.CONTROLS) phone.shade.controls.slideBy(by);
        else if (phone.page() != null) phone.page().slide(by);
        else phone.home.slide(by);
    }

    @Override
    public boolean mouseReleased(Click click) {
        return safely(() -> let(click));
    }

    private boolean let(Click click) {
        if (looks != null && click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            looks.look(Web.Touch.UP, on(click.x(), click.y()));
            looks = null;
            return true;
        }
        if (click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && waits) {
            goesBack();
            return true;
        }
        if (finger == Finger.NONE || click.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        Vector2f at = on(click.x(), click.y());
        up(at, at.distance(start) < TAP * 1.5F);
        phone.holdsLine = false;
        return true;
    }

    /** The screen closes under the finger, so nothing may wait for it to come up. */
    private void cancel() {
        Finger was = finger;
        finger = Finger.NONE;
        phone.holdsLine = phone.holdsLock = phone.stopped = phone.card.held = false;
        phone.notices.pushed = 0;
        phone.holds(0);
        phone.island.release();
        phone.front.let();
        phone.front.push(null, 0);
        if (was == Finger.FALL) phone.letPulled(-1);
        if (was == Finger.CONTROL || was == Finger.PRESS) phone.shade.controls.up(last);
        phone.shade.let(was == Finger.TOP ? -1 : 1);
        if (was == Finger.HOME) phone.home.cancel();
        if (was == Finger.APPS) phone.shade.deck.let(new Vector2f());
        if (was == Finger.SHEET) sheet.let(0);
        if (was == Finger.PAGE && phone.page() != null) phone.page().lost();
        if (was == Finger.SNAP) phone.snaps.let(false);
    }

    private boolean rests() {
        return Util.getMeasuringTimeMs() - moved > 180;
    }

    private void up(Vector2f at, boolean tap) {
        Finger was = finger;
        finger = Finger.NONE;
        Page page = phone.page();
        Shade shade = phone.shade;
        // Without having moved for a moment it isn't a flick anymore.
        if (Util.getMeasuringTimeMs() - moved > 90) speed.set(0, 0);
        switch (was) {
            case LOCK -> {
                float up = start.y - at.y;
                boolean pushed = phone.holdsLock && (up > Canvas.HEIGHT * 0.2F && speed.y < Pull.FLICK || up > 5 && speed.y < -Pull.FLICK);
                phone.holdsLock = false;
                phone.front.let();
                // It has just been held for so long that it can be changed.
                if (phone.front.editing()) return;
                if (tap && pressed != null && pressed.has(at)) pressed.action().run();
                // Shows where it wants to go.
                else if (tap) phone.lift = 0.05F;
                else if (pushed) phone.unlock();
            }
            case PUSH -> phone.front.letPushed();
            case FALL -> phone.letPulled(speed.y);
            case KEY -> phone.holds(0);
            case CONTROL -> {
                boolean used = shade.controls.up(at);
                // On a slider or a control it never closes them.
                if (tap && !used && pressed != null && pressed.has(at)) pressed.action().run();
            }
            case ISLAND -> {
                boolean open = phone.island.isOpen();
                phone.island.release();
                if (!open && tap && pressed != null && pressed.has(at)) pressed.action().run();
            }
            case SNAP -> phone.snaps.let(tap);
            case TORCH -> {
                phone.island.release();
                if (tap && pressed != null && pressed.has(at)) pressed.action().run();
            }
            case FRONT -> {
                if (tap && pressed != null && pressed.has(at)) pressed.action().run();
            }
            case PAGE -> {
                if (page != null) page.up(at);
            }
            case HOME -> phone.home.up(at);
            case PRESS -> {
                // Letting go after holding one only starts to change them.
                if (!shade.controls.up(at) && tap) tap(at);
            }
            case LINE -> {
                float up = up(at), fast = phone.sideways() ? speed.x : -speed.y;
                boolean rests = rests();
                phone.holdsLine = phone.stopped = phone.card.held = false;
                if (shade.pull.held) shade.let(speed.y);
                else if (up < 5 || fast < -Pull.FLICK) return;
                else if (shade.over == Shade.Over.APPS) phone.home();
                else if (page == null && up > 20 || rests && up > 12) shade.open(Shade.Over.APPS);
                else phone.home();
            }
            case EDGE -> {
                if (at.x - start.x > 9) phone.back();
                else if (tap && page != null && page.touches(at)) {
                    page.down(at);
                    page.up(at);
                } else if (tap) tap(at);
            }
            case TOP, SHUT -> shade.let(speed.y);
            case SHEET -> sheet.let(speed.y);
            case BANNER -> {
                phone.notices.let(start.y - at.y > TAP);
                if (tap) tap(at);
            }
            case APPS -> {
                shade.deck.let(speed);
                if (tap) tap(at);
            }
            default -> {
            }
        }
    }

    private void tap(Vector2f at) {
        if (pressed != null && pressed.has(at)) {
            pressed.action().run();
            return;
        }
        // Next to the controls closes them, or ends changing them.
        if (phone.shade.over == Shade.Over.CONTROLS && !phone.shade.controls.back()) phone.shade.over = Shade.Over.NONE;
    }

    @Override
    public void mouseMoved(double x, double y) {
        Page page = phone.page();
        if (finger == Finger.NONE && page != null && uses()) page.hover(on(x, y));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sideways, double up) {
        return safely(() -> scrolled(x, y, sideways, up));
    }

    private boolean scrolled(double x, double y, double sideways, double up) {
        Vector2f at = on(x, y);
        Shade shade = phone.shade;
        if (at.x < Canvas.X && up != 0 && !phone.sideways()) phone.louder((float) up * Settings.STEP);
        else if (phone.locked()) phone.front.wheel((float) up);
        else if (phone.asked()) return true;
        else if (shade.over == Shade.Over.APPS) shade.deck.wheel((float) (Math.abs(up) > Math.abs(sideways) ? -up : sideways));
        else if (shade.over == Shade.Over.CONTROLS) shade.controls.wheel(at, (float) up);
        else if (phone.page() != null) {
            if (up != 0) phone.page().wheel(at, -up);
            if (sideways != 0) phone.page().across(at, -sideways);
        } else phone.home.wheel(up, sideways);
        return true;
    }

    /** Whether nothing's between the player and the app. */
    private boolean uses() {
        return !phone.locked() && !phone.asked() && !phone.siri.on() && phone.shade.over == Shade.Over.NONE;
    }

    // ---------------------------------------------------------------- keys

    @Override
    public boolean keyPressed(KeyInput input) {
        return safely(() -> pressed(input));
    }

    private boolean pressed(KeyInput input) {
        if (input.isEscape()) {
            if (phone.siri.on()) phone.siri.stop();
            else if (phone.locked() && phone.front.back()) return true;
            else if (phone.shade.over == Shade.Over.CONTROLS && phone.shade.controls.back()) return true;
            else if (phone.shade.over != Shade.Over.NONE) phone.shade.over = Shade.Over.NONE;
            else if (!uses() || phone.page() != null || !phone.home.back()) close();
            return true;
        }
        if (phone.locked() && !phone.battery.dead() && (input.isEnter() || input.isUp())) {
            phone.unlock();
            return true;
        }
        Page page = uses() ? phone.page() : null;
        if (names()) {
            phone.home.key(input);
            return true;
        }
        if (page != null && page.typing()) {
            page.key(input);
            return true;
        }
        if (OPhone.key.matchesKey(input)) {
            phone.press(client);
            return true;
        }
        if (page != null && (page.plays() || !walks(input)) && page.key(input)) return true;
        for (KeyBinding key : legs()) if (key.matchesKey(input)) KeyBinding.setKeyPressed(InputUtil.fromKeyCode(input), true);
        return true;
    }

    /** Whether somebody writes or plays something on the phone, so the keys are for that. */
    boolean writes() {
        Page page = uses() ? phone.page() : null;
        return names() || page != null && (page.typing() || page.plays());
    }

    /** A key for only that. */
    boolean writes(KeyInput input) {
        if (!writes()) return false;
        if (names()) phone.home.key(input);
        else phone.page().key(input);
        return true;
    }

    void released(KeyInput input) {
        if (phone.page() != null) phone.page().released(input);
    }

    /** Whether letters go into the name of a folder. */
    private boolean names() {
        return uses() && phone.page() == null && phone.home.typing();
    }

    private static boolean walks(KeyInput input) {
        for (KeyBinding key : legs()) if (key.matchesKey(input)) return true;
        return false;
    }

    @Override
    public boolean keyReleased(KeyInput input) {
        released(input);
        for (KeyBinding key : legs()) if (key.matchesKey(input)) KeyBinding.setKeyPressed(InputUtil.fromKeyCode(input), false);
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        return safely(() -> typed(input));
    }

    private boolean typed(CharInput input) {
        Page page = uses() ? phone.page() : null;
        if (names() && input.isValidChar()) {
            phone.home.type(input.asString());
            return true;
        }
        if (page == null || !input.isValidChar()) return false;
        if (!page.typing()) return page.hears(input.asString());
        page.type(input.asString());
        return true;
    }
}
