package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.studiobing.ophone.pocket.Second;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.ByteBuffer;

/**
 * The real game on the phone, on its side. It's played with the keyboard and the mouse like everywhere else: in its menus the mouse is a finger, and in a
 * world it belongs to the game until there's a menu again.
 */
final class PocketPage extends Page {
    /** The most pixels there are. */
    private static final float MOST = 1_300_000;
    private static @Nullable GpuTexture picture;
    private static @Nullable GpuTextureView view;
    /** The phone's own, unless a test has another one. */
    private final Second game;
    /** How large it is, as seen by whoever holds it, and how many pixels that is. */
    private float wide = 1, high = 1;
    private int pixelsWide = 1280, pixelsHigh = 592;
    private boolean lies = true, there;
    private boolean presses;
    private final Vector2f finger = new Vector2f();
    private long lastHover;
    /** How long the bar of the download is. */
    private float shown;

    PocketPage(Phone phone) {
        super(phone, App.MINECRAFT);
        game = phone.pocket.game;
    }

    private static boolean able() {
        return Second.able() || TRY;
    }

    /** For tests, which have no game that could be started again. */
    static boolean TRY;

    // ---------------------------------------------------------------- coming and going

    @Override
    void opened() {
        game.forgive();
        there = false;
        if (able()) game.open(pixelsWide, pixelsHigh);
    }

    @Override
    void closed() {
        lost();
    }

    private void again() {
        game.forgive();
        there = false;
        game.open(pixelsWide, pixelsHigh);
    }

    /** Whether there's something to play, or will be soon. */
    private boolean runs() {
        return game.state() == Second.State.ON || game.state() == Second.State.STARTING;
    }

    @Override
    boolean full() {
        return runs();
    }

    @Override
    boolean sideways() {
        return runs() && !phone.look().opened;
    }

    @Override
    boolean whole() {
        return full();
    }

    @Override
    boolean film() {
        return there;
    }

    @Override
    boolean night() {
        return runs();
    }

    @Override
    void before(Pane pane) {
        lies = !phone.look().opened;
        wide = lies ? Canvas.HEIGHT : Canvas.WIDTH;
        high = lies ? Canvas.WIDTH : Canvas.HEIGHT;
        if (!phone.up()) return;
        var window = MinecraftClient.getInstance().getWindow();
        float seen = (lies ? Pose.wide(window.getFramebufferWidth(), window.getFramebufferHeight()) : Pose.close(window.getFramebufferWidth(), window.getFramebufferHeight())).scale();
        float per = Math.min(Within.of(seen, 5, 12), (float) Math.sqrt(MOST / (wide * high)));
        int across = Math.round(wide * per / 4) * 4, down = Math.round(high * per / 4) * 4;
        // Not for every little change of the window.
        if (Math.abs(across - pixelsWide) < pixelsWide * 0.05F && Math.abs((float) across / down - (float) pixelsWide / pixelsHigh) < 0.01F) return;
        pixelsWide = across;
        pixelsHigh = down;
        game.size(across, down);
    }

    // ---------------------------------------------------------------- the finger

    /** From the glass to what's seen by whoever holds it. */
    private Vector2f flat(Vector2f at) {
        return lies ? new Vector2f(at.y - Canvas.Y, Canvas.RIGHT - at.x) : new Vector2f(at.x - Canvas.X, at.y - Canvas.Y);
    }

    private void point(Vector2f at) {
        game.mouse(at.x * pixelsWide / wide, at.y * pixelsHigh / high);
    }

    @Override
    boolean touches(Vector2f at) {
        return game.state() == Second.State.ON;
    }

    /** Its own bottom has the hotbar. */
    @Override
    boolean below() {
        return game.state() == Second.State.ON;
    }

    private void escapes() {
        game.key(GLFW.GLFW_KEY_ESCAPE, 0, true, 0);
        game.key(GLFW.GLFW_KEY_ESCAPE, 0, false, 0);
    }

    @Override
    void down(Vector2f on) {
        finger.set(on);
        // In a world it's the mouse itself that hits and looks around.
        if (game.now().plays()) return;
        presses = true;
        point(flat(on));
        game.button(0, true, 0);
    }

    @Override
    void drag(Vector2f on) {
        finger.set(on);
        if (presses) point(flat(on));
    }

    @Override
    void up(Vector2f on) {
        if (!presses) return;
        presses = false;
        point(flat(on));
        game.button(0, false, 0);
    }

    @Override
    void lost() {
        up(new Vector2f(finger));
    }

    @Override
    void hover(Vector2f on) {
        long now = System.nanoTime();
        if (game.now().plays() || now - lastHover < 14_000_000) return;
        lastHover = now;
        point(flat(on));
    }

    @Override
    void wheel(Vector2f on, double down) {
        if (!game.now().plays()) point(flat(on));
        game.wheel(0, -down);
    }

    @Override
    void slide(float by) {
    }

    // ---------------------------------------------------------------- the keyboard and the real mouse

    @Override
    boolean plays() {
        return game.state() == Second.State.ON && phone.pocket.seen();
    }

    @Override
    boolean typing() {
        return plays() && game.now().writes();
    }

    @Override
    void type(String text) {
        text.codePoints().forEach(letter -> game.letter(letter, 0));
    }

    @Override
    boolean key(KeyInput input) {
        if (!plays()) return false;
        game.key(input.key(), input.scancode(), true, input.modifiers());
        return true;
    }

    @Override
    void released(KeyInput input) {
        game.key(input.key(), input.scancode(), false, input.modifiers());
    }

    @Override
    boolean escape() {
        // Only its very first menu has nothing to go back to.
        if (!plays() || game.now().title()) return false;
        escapes();
        return true;
    }

    @Override
    boolean catches() {
        return plays() && game.now().plays();
    }

    @Override
    void moved(double right, double down) {
        game.move(right, down);
    }

    @Override
    boolean button(int button, boolean down, @Nullable Vector2f on, int with) {
        if (!plays()) {
            if (!down) game.button(button, false, with);
            return false;
        }
        if (on != null) {
            if (game.now().plays()) return true;
            point(flat(on));
        }
        game.button(button, down, with);
        return true;
    }

    // ---------------------------------------------------------------- how it looks

    @Override
    void draw(Canvas c) {
        if (!runs()) {
            c.back();
            c.icon(app, Canvas.MIDDLE - 14, 34, 28);
            c.lines(Canvas.say("trouble"), 70, 0.6F, Canvas.INK);
            if (able()) c.button(Canvas.say("retry"), 118, Canvas.BLUE, this::again);
            return;
        }
        if (game.take(PocketPage::upload)) there = true;
        c.back(Canvas.BLACK);
        Paint.Shift was = c.paint.shift();
        if (there && view != null) {
            // The first line of it is the lowest one.
            if (lies) c.wide(view, true);
            else c.image(view, FilterMode.LINEAR, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0, 1, 1, 0);
        }
        if (!there) turned(c, () -> loading(c));
        c.paint.shift(was);
    }

    /** Everything in it is as seen by whoever holds the phone, from 0 at the left and Canvas.Y at the top. */
    private void turned(Canvas c, Runnable what) {
        Paint.Shift was = c.paint.shift();
        if (lies) c.paint.shift(new Paint.Shift(was.x() + (Canvas.RIGHT + Canvas.Y) * was.size(), was.y() + Canvas.Y * was.size(), was.size(), 0, 0, 0, 1));
        c.loose();
        try {
            what.run();
        } finally {
            c.aside(0);
            c.paint.shift(was);
        }
    }

    private void loading(Canvas c) {
        c.icon(app, wide / 2 - 13, Canvas.Y + high / 2 - 19, 26);
        Second.Load load = game.gets();
        if (load.is()) {
            float most = 62, left = wide / 2 - most / 2, y = Canvas.Y + high / 2 + 15;
            shown += ((float) load.have() / load.all() - shown) * 0.15F;
            c.box(left, y, most, 1.8F, 0.9F, 0xFF3A3A3C);
            if (shown > 0.03F) c.box(left, y, most * shown, 1.8F, 0.9F, Canvas.WHITE);
            c.centered(Canvas.say("megabytes", load.have() / 1_000_000, load.all() / 1_000_000), wide / 2, y + 5, 0.42F, 0xFF98989F);
            return;
        }
        shown = 0;
        for (int i = 0; i < 3; i++) {
            float wave = (float) Math.sin(Util.getMeasuringTimeMs() / 180.0 - i * 0.9);
            c.disc(wide / 2 - 5.5F + i * 5.5F, Canvas.Y + high / 2 + 16, 1.5F, Canvas.mix(0xFF3A3A3C, Canvas.WHITE, Math.max(0, wave)));
        }
    }

    private static void upload(ByteBuffer pixels, int width, int height) {
        var device = RenderSystem.getDevice();
        if (picture == null || picture.getWidth(0) != width || picture.getHeight(0) != height) {
            if (view != null) view.close();
            if (picture != null) picture.close();
            picture = device.createTexture("oPhone game", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, width, height, 1, 1);
            view = device.createTextureView(picture);
        }
        device.createCommandEncoder().writeToTexture(picture, pixels, NativeImage.Format.RGBA, 0, 0, 0, 0, width, height);
    }
}
