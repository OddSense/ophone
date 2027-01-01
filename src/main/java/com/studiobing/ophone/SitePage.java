package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.net.URI;

/** An app that's a real website, and the pages around it: linking an account, getting Chrome, and what went wrong. */
final class SitePage extends Page {
    enum Sheet { OFFLINE, LINK, SIGNING_IN, DOWNLOAD, NO_CHROME, TROUBLE, SITE }

    /** The height of the address bar on the phone. */
    private static final int BAR = 12;
    /** The camera's button and the one for zooming, which are this large on the glass, and how far they are from the corner. */
    private static final float SWAP = 10, ZOOM = 7, EDGE = 8, ABOVE = 17;

    private final Site site;
    private final Web web;
    /** Whether the page about the account is open. */
    private boolean asking;
    /** Shows the site again once somebody has signed in, or Chrome is there. */
    private boolean waiting;
    private boolean ready;
    private int ticks;
    private boolean touching;
    private long lastHover;
    /** When the mouse was last moved on the site, or 0 when it isn't on it. */
    private long mouse;
    /** How well the camera's buttons can be seen, from 0 to 1. */
    private float shown = 0.5F;
    private long lastShown;
    private final @Nullable Field address;

    /** All sites take turns on one picture, as only one can be seen. */
    private static @Nullable GpuTexture picture;
    private static @Nullable GpuTextureView pictureView;
    private static @Nullable Site pictureOf;
    /** Whether that's of something that fills the phone. */
    private static boolean film;

    SitePage(Phone phone, App app) {
        super(phone, app);
        site = app.site;
        web = phone.web;
        address = site == Site.GOOGLE ? new Field(400) : null;
    }

    Sheet sheet() {
        if (web.state() == Web.State.SIGNING_IN) return Sheet.SIGNING_IN;
        if (!phone.online()) return Sheet.OFFLINE;
        if (web.state() == Web.State.DOWNLOADING) return Sheet.DOWNLOAD;
        if (!ready) return web.state() == Web.State.FAILED ? Sheet.TROUBLE : Web.downloads() ? Sheet.DOWNLOAD : Sheet.NO_CHROME;
        if (asking || web.walled(site) || site.needsAccount() && !phone.settings.linked(site)) return Sheet.LINK;
        return web.state() == Web.State.FAILED || web.lost() ? Sheet.TROUBLE : Sheet.SITE;
    }

    /** Opens the page about its account instead of the site. */
    void account() {
        asking = true;
    }

    @Override
    void opened() {
        ready = web.ready();
        // Asks once. Later it's in the settings.
        if (!phone.settings.linked(site) && !phone.settings.skipped(site) && site.hasAccounts() && site != Site.GOOGLE) asking = true;
        show();
    }

    private void show() {
        waiting = sheet() != Sheet.SITE;
        if (!waiting) web.open(site);
    }

    @Override
    void closed() {
        lift();
        if (address != null) address.focused = false;
        asking = false;
        web.retry();
        web.leave();
    }

    @Override
    void tick() {
        if (ticks++ % 20 == 0) ready = web.ready();
        // Nobody holds a key for it anymore.
        if (!phone.used()) web.release();
        if (waiting && sheet() == Sheet.SITE) show();
        if (sheet() == Sheet.SITE) {
            still();
            return;
        }
        // Whatever still plays goes quiet.
        if (!waiting && sheet() == Sheet.OFFLINE) web.leave();
        waiting = true;
    }

    @Override
    boolean back() {
        if (sheet() != Sheet.SITE) return false;
        web.back(() -> MinecraftClient.getInstance().execute(() -> {
            if (phone.page() == this) phone.home();
        }));
        return true;
    }

    // ---------------------------------------------------------------- the account

    private void link() {
        asking = false;
        web.signIn(site);
    }

    private void skip() {
        phone.settings.skip(site);
        asking = false;
        show();
    }

    private void download() {
        web.retry();
        web.download();
    }

    private void retry() {
        web.retry();
        ready = web.ready();
        if (!ready) download();
        else show();
    }

    // ---------------------------------------------------------------- the finger

    private float areaEnd() {
        return Canvas.END - (address == null ? 0 : BAR);
    }

    private boolean onSite(Vector2f at) {
        if (sheet() != Sheet.SITE) return false;
        return at.x >= Canvas.X && at.x < Canvas.RIGHT && at.y >= (full() ? Canvas.Y : Canvas.TOP) && at.y < (full() ? Canvas.BOTTOM : areaEnd());
    }

    /** From the glass to the site's own measure. */
    private Vector2f site(Vector2f at) {
        if (sideways()) {
            float per = (float) Web.TALL / Canvas.WIDTH;
            return new Vector2f(Within.of((at.y - Canvas.Y) * per, 0, Web.LONG - 1), Within.of((Canvas.RIGHT - at.x) * per, 0, Web.TALL - 1));
        }
        float per = (float) Web.WIDTH / Canvas.WIDTH;
        if (full()) return new Vector2f(Within.of((at.x - Canvas.X) * per, 0, Web.LONG - 1), Within.of((at.y - Canvas.Y) * per, 0, Web.TALL - 1));
        return new Vector2f(Within.of((at.x - Canvas.X) * per, 0, Web.WIDTH - 1), Within.of((at.y - Canvas.TOP) * per, 0, (areaEnd() - Canvas.TOP) * per - 1));
    }

    @Override
    boolean touches(Vector2f at) {
        return onSite(at) && !onCamera(at) && !onCheck(at);
    }

    @Override
    void down(Vector2f at) {
        if (address != null) address.focused = false;
        Vector2f on = site(at);
        touching = true;
        web.touch(Web.Touch.DOWN, on.x, on.y);
    }

    @Override
    void drag(Vector2f at) {
        if (!touching) return;
        Vector2f on = site(at);
        web.touch(Web.Touch.MOVE, on.x, on.y);
    }

    @Override
    void up(Vector2f at) {
        if (!touching) return;
        touching = false;
        mouse = System.nanoTime();
        Vector2f on = site(at);
        web.touch(Web.Touch.UP, on.x, on.y);
    }

    /** Films made for computers show their buttons for as long as a mouse is on them. On a phone there's none that could stay there. */
    private void still() {
        if (mouse == 0 || touching || System.nanoTime() - mouse < 1_200_000_000 || site.game() || !web.loud() && !web.film()) return;
        mouse = 0;
        web.hover(-5, -5);
    }

    @Override
    void lost() {
        if (touching) web.touch(Web.Touch.LOST, -5, -5);
        touching = false;
    }

    /** Otherwise the site would wait for the finger to come up forever. */
    private void lift() {
        if (touching) web.touch(Web.Touch.UP, Web.WIDTH / 2.0, Web.HEIGHT / 2.0);
        touching = false;
    }

    /** Whether the right mouse button looks around in what's being played there. */
    boolean looks(Vector2f at) {
        return onSite(at) && web.looks();
    }

    void look(Web.Touch what, Vector2f at) {
        Vector2f on = site(at);
        web.look(what, on.x, on.y);
    }

    @Override
    void hover(Vector2f at) {
        long now = System.nanoTime();
        if (touching || now - lastHover < 30_000_000 || !onSite(at) || onCamera(at) || onCheck(at)) return;
        lastHover = mouse = now;
        Vector2f on = site(at);
        web.hover(on.x, on.y);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (sheet() != Sheet.SITE) return;
        if (onCamera(at)) {
            phone.cameras.zoom(-down);
            return;
        }
        Vector2f on = site(at);
        web.wheel(on.x, on.y, down);
    }

    /** Not before there's something to see. */
    @Override
    boolean full() {
        return sheet() == Sheet.SITE && web.sideways() && pictureOf == site;
    }

    @Override
    boolean sideways() {
        return full() && !phone.look().opened;
    }

    @Override
    boolean whole() {
        return sideways() && film;
    }

    @Override
    boolean film() {
        return web.film();
    }

    @Override
    void before(Pane pane) {
        boolean opened = phone.look().opened;
        Handset.Size size = phone.look().size();
        float per = (float) size.points() / size.glass();
        // As sharp as the glass on most. A wide one has so many more pixels that it takes as few as it can.
        web.measure(pane.width(), Canvas.END - Canvas.TOP, BAR, opened ? pane.width() : Canvas.HEIGHT, opened ? Canvas.HEIGHT : Canvas.WIDTH, per, opened ? 2 * per : 11.5F);
    }

    /** Whether the mouse wheel changes videos while playing. */
    boolean feed() {
        return sheet() == Sheet.SITE && web.feed();
    }

    // ---------------------------------------------------------------- writing

    @Override
    boolean typing() {
        return address != null && address.focused || sheet() == Sheet.SITE && web.typing();
    }

    @Override
    void type(String text) {
        if (address != null && address.focused) address.type(text);
        else web.type(text);
    }

    /** The same for the keys and for the browser. */
    private static int with(KeyInput input) {
        int with = input.modifiers();
        return ((with & GLFW.GLFW_MOD_ALT) != 0 ? Web.ALT : 0) | ((with & GLFW.GLFW_MOD_CONTROL) != 0 ? Web.CONTROL : 0)
            | ((with & GLFW.GLFW_MOD_SUPER) != 0 ? Web.COMMAND : 0) | ((with & GLFW.GLFW_MOD_SHIFT) != 0 ? Web.SHIFT : 0);
    }

    @Override
    boolean plays() {
        return sheet() == Sheet.SITE && web.plays();
    }

    @Override
    void released(KeyInput input) {
        if (site.game()) web.press(input.key(), false, with(input));
    }

    @Override
    boolean key(KeyInput input) {
        if (address != null && address.focused) {
            if (input.isEnter()) {
                web.go(address.text);
                address.focused = false;
                return true;
            }
            return address.key(input);
        }
        if (sheet() != Sheet.SITE) return false;
        if (plays()) {
            web.press(input.key(), true, with(input));
            return true;
        }
        if (!web.typing()) {
            if (!input.isUp() && !input.isDown()) return false;
            if (web.feed()) web.flick(input.isDown());
            else web.wheel(Web.WIDTH / 2.0, Web.HEIGHT / 2.0, input.isDown() ? 1 : -1);
            return true;
        }
        if (input.isSelectAll()) web.edit("selectAll");
        else if (input.isPaste()) web.type(MinecraftClient.getInstance().keyboard.getClipboard());
        else if (input.isCopy() || input.isCut()) {
            boolean cut = input.isCut();
            web.selected(text -> MinecraftClient.getInstance().execute(() -> {
                MinecraftClient.getInstance().keyboard.setClipboard(text);
                if (cut) web.key(Web.Key.BACKSPACE, 0);
            }));
        } else if (input.hasCtrlOrCmd() && input.key() == GLFW.GLFW_KEY_Z) web.edit(input.hasShift() ? "redo" : "undo");
        else {
            Web.Key key = switch (input.key()) {
                case GLFW.GLFW_KEY_BACKSPACE -> Web.Key.BACKSPACE;
                case GLFW.GLFW_KEY_DELETE -> Web.Key.DELETE;
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> Web.Key.ENTER;
                case GLFW.GLFW_KEY_TAB -> Web.Key.TAB;
                case GLFW.GLFW_KEY_LEFT -> Web.Key.LEFT;
                case GLFW.GLFW_KEY_RIGHT -> Web.Key.RIGHT;
                case GLFW.GLFW_KEY_UP -> Web.Key.UP;
                case GLFW.GLFW_KEY_DOWN -> Web.Key.DOWN;
                case GLFW.GLFW_KEY_HOME -> Web.Key.HOME;
                case GLFW.GLFW_KEY_END -> Web.Key.END;
                default -> null;
            };
            if (key != null) web.key(key, with(input));
        }
        return true;
    }

    // ---------------------------------------------------------------- how it looks

    @Override
    boolean pale() {
        return super.pale() && !full();
    }

    @Override
    void draw(Canvas c) {
        Sheet sheet = sheet();
        if (sheet == Sheet.SITE) {
            site(c);
            return;
        }
        c.back();
        c.icon(app, Canvas.MIDDLE - 14, 34, 28);
        String name = app.title();
        switch (sheet) {
            case OFFLINE -> {
                c.lines(Canvas.say("no_internet"), 70, 0.6F, Canvas.INK);
                c.button(Canvas.say("app.settings"), 118, Canvas.BLUE, () -> phone.open(App.SETTINGS));
            }
            case LINK -> {
                boolean linked = phone.settings.linked(site), needed = web.walled(site) || site.needsAccount();
                c.lines(Canvas.say(linked ? "linked_account" : needed ? "needs_account" : "link_account", name), 70, 0.6F, Canvas.INK);
                if (linked) c.button(Canvas.say("unlink"), 118, Canvas.RED, () -> web.unlink(site));
                else c.button(Canvas.say("link"), 118, Canvas.BLUE, this::link);
                if (needed && !linked) c.link(Canvas.say("not_now"), 139, phone::home);
                else c.link(Canvas.say(linked ? "open" : "not_now"), 139, this::skip);
            }
            case SIGNING_IN -> {
                c.lines(Canvas.say(web.verifying() ? web.stuck() ? "only_browser" : "verifying" : "signing_in"), 70, 0.6F, Canvas.INK);
                c.button(Canvas.say("done"), 118, Canvas.BLUE, () -> web.doneSigningIn(site));
            }
            case DOWNLOAD -> {
                boolean busy = web.state() == Web.State.DOWNLOADING;
                c.lines(Canvas.say(busy ? "downloading" : "needs_download"), 70, 0.6F, Canvas.INK);
                if (busy) {
                    float part = (float) web.progress();
                    c.box(Canvas.MIDDLE - 27, 122, 54, 4, 2, Canvas.GRAY);
                    c.box(Canvas.MIDDLE - 27, 122, Math.max(4, 54 * part), 4, 2, Canvas.BLUE);
                    c.centered(Math.round(part * 100) + "%", Canvas.MIDDLE, 130, 0.5F, Canvas.SOFT);
                } else c.button(Canvas.say("download"), 118, Canvas.BLUE, this::download);
            }
            case NO_CHROME -> c.lines(Canvas.say("no_chrome"), 70, 0.6F, Canvas.INK);
            case TROUBLE -> {
                c.lines(Canvas.say("trouble"), 70, 0.6F, Canvas.INK);
                c.button(Canvas.say("retry"), 118, Canvas.BLUE, this::retry);
            }
            default -> {
            }
        }
    }

    private void site(Canvas c) {
        web.frames.take(site, (pixels, width, height) -> {
            upload(pixels, width, height);
            pictureOf = site;
            // Another shape of the phone comes before the pictures for it.
            film = Web.fills(width, height) && (film || web.sideways());
        });
        boolean wide = pictureOf == site && picture != null && film, lies = !phone.look().opened;
        // What's above and below it goes with the clock and the line there.
        c.back(wide ? Canvas.BLACK : Canvas.BACK);
        if (pictureOf == site && pictureView != null) {
            if (wide) {
                if (lies) c.wide(pictureView);
                else c.image(pictureView, FilterMode.LINEAR, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0, 0, 1, 1);
                camera(c, lies);
                return;
            }
            c.image(pictureView, FilterMode.LINEAR, Canvas.X, Canvas.TOP, Canvas.WIDTH, areaEnd() - Canvas.TOP, 0, 0, 0, 1, 1);
        } else {
            c.icon(app, Canvas.MIDDLE - 14, 62, 28);
            for (int i = 0; i < 3; i++) {
                float wave = (float) Math.sin(Util.getMeasuringTimeMs() / 180.0 - i * 0.9);
                c.disc(Canvas.MIDDLE - 5.5F + i * 5.5F, 101.5F, 1.5F, Canvas.mix(Canvas.GRAY, Canvas.INK, Math.max(0, wave)));
            }
        }
        if (address != null) bar(c, address);
        camera(c, false);
        if (!checks()) return;
        boolean lit = c.lit(c.spot(Canvas.X + CHECK, Canvas.TOP + 2, Canvas.WIDTH - 2 * CHECK, 10, () -> web.verify(site)));
        c.glass(Canvas.X + CHECK, Canvas.TOP + 2, Canvas.WIDTH - 2 * CHECK, 10, 5, lit ? Canvas.GRAY : Canvas.sheet());
        c.boldCentered(Canvas.say("open_in_browser"), Canvas.MIDDLE, Canvas.TOP + 7 - 3.5F * 0.44F, 0.44F, Canvas.BLUE);
    }

    // ---------------------------------------------------------------- when the site wants to know that somebody's there

    /** How far the button for it is from the sides. */
    private static final float CHECK = 9;

    private boolean checks() {
        return sheet() == Sheet.SITE && web.checks(site) && !full();
    }

    private boolean onCheck(Vector2f at) {
        return checks() && at.y < Canvas.TOP + 13 && at.x > Canvas.X + CHECK && at.x < Canvas.RIGHT - CHECK;
    }

    // ---------------------------------------------------------------- the camera that the site gets

    /** Whether the site films, so there are buttons for that. */
    private boolean films() {
        return sheet() == Sheet.SITE && web.filming(site) && phone.used();
    }

    /** The middle of a button that far from the top, at the right side of whatever way up the phone is. */
    private static Vector2f corner(boolean wide, float down) {
        return wide ? new Vector2f(Canvas.RIGHT - down, Canvas.BOTTOM - EDGE) : new Vector2f(Canvas.RIGHT - EDGE, Canvas.Y + down);
    }

    /** Below the site's own buttons at the top, and next to the ones that calls have at the bottom. */
    private static float swapAt(boolean wide) {
        return wide ? ABOVE : ABOVE + Pose.STATUS;
    }

    private static float zoomAt(boolean wide) {
        return swapAt(wide) + SWAP / 2 + 2 + ZOOM / 2;
    }

    private boolean onCamera(Vector2f at) {
        if (!films()) return false;
        boolean wide = sideways();
        return at.distance(corner(wide, swapAt(wide))) < SWAP / 2 + 1 || at.distance(corner(wide, zoomAt(wide))) < ZOOM / 2 + 2.5F;
    }

    private void camera(Canvas c, boolean wide) {
        if (!films()) return;
        long now = Util.getMeasuringTimeMs();
        shown = Phone.toward(shown, c.mouse != null && onCamera(c.mouse) ? 1 : 0.5F, Math.min(now - lastShown, 100) / 90F);
        lastShown = now;
        Vector2f swap = corner(wide, swapAt(wide)), zoom = corner(wide, zoomAt(wide));
        boolean lit = c.lit(c.spot(swap.x - SWAP / 2 - 1, swap.y - SWAP / 2 - 1, SWAP + 2, SWAP + 2, phone.cameras::turn));
        round(c, swap, SWAP, wide, lit, () -> c.mark(Canvas.Mark.SWAP_CAMERA, swap.x - 3, swap.y - 3, 6, seen(Canvas.WHITE)));
        lit = c.lit(c.spot(zoom.x - 5, zoom.y - 5, 10, 10, phone.cameras::step));
        round(c, zoom, ZOOM, wide, lit, () -> c.boldCentered(zoom(phone.cameras.zoom()), zoom.x, zoom.y - 1.55F, 0.42F, seen(Canvas.WHITE)));
    }

    /** One of them, turned to where up is. */
    private void round(Canvas c, Vector2f at, float size, boolean wide, boolean lit, Runnable inside) {
        // The one for zooming is a little wider than high.
        float across = size == SWAP ? size : 10;
        Paint.Shift before = c.paint.shift();
        if (wide) c.paint.shift(Paint.Shift.around(at.x, at.y, 0, 1, (float) Math.PI / 2));
        c.box(at.x - across / 2, at.y - size / 2, across, size, size / 2, seen(lit ? 0xE0505056 : 0xB0202024));
        c.rim(at.x - across / 2, at.y - size / 2, across, size, size / 2, 0.6F * shown);
        inside.run();
        c.paint.shift(before);
    }

    private int seen(int color) {
        return Math.round((color >>> 24) * shown) << 24 | color & 0xFFFFFF;
    }

    /** Written like on an iPhone: .5x, 1x, 1.4x. */
    static String zoom(float close) {
        String text = String.format(java.util.Locale.ROOT, "%.1f", close);
        return text.replaceFirst("\\.0$", "").replaceFirst("^0", "") + "x";
    }

    // ---------------------------------------------------------------- the address bar

    private void bar(Canvas c, Field address) {
        float y = areaEnd() + 1, x = Canvas.X + 13, wide = Canvas.WIDTH - 26;
        c.rect(Canvas.X, areaEnd(), Canvas.WIDTH, Canvas.BOTTOM - areaEnd(), Canvas.CARD);
        Canvas.Spot field = c.spot(x, y, wide, BAR - 2, () -> {
            address.set(web.url(), true);
            address.focused = true;
        });
        if (address.focused) address.draw(c, x, y, wide, BAR - 2, "", Canvas.FILL);
        else {
            c.box(x, y, wide, BAR - 2, 5, c.lit(field) ? Canvas.mix(Canvas.FILL, Canvas.INK, 0.12F) : Canvas.FILL);
            float size = 0.45F;
            c.centered(c.fit(host(web.url()), size, wide - 6), x + wide / 2, y + (BAR - 2 - 7 * size) / 2, size, Canvas.INK);
        }
        boolean back = c.lit(c.spot(Canvas.X, areaEnd(), 12, BAR, this::back)), again = c.lit(c.spot(Canvas.RIGHT - 12, areaEnd(), 12, BAR, web::reload));
        c.mark(Canvas.Mark.BACK, Canvas.X + 3, y + 1, 8, back ? Canvas.INK : Canvas.BLUE);
        c.mark(Canvas.Mark.RELOAD, Canvas.RIGHT - 11, y + 1, 8, again ? Canvas.INK : Canvas.BLUE);
    }

    static String host(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null ? "" : host.replaceFirst("^www\\.", "");
        } catch (IllegalArgumentException e) {
            return url.replaceFirst("^https?://(www\\.)?", "").replaceFirst("[/?#].*", "");
        }
    }

    private static void upload(java.nio.ByteBuffer pixels, int width, int height) {
        var device = RenderSystem.getDevice();
        if (picture == null || picture.getWidth(0) != width || picture.getHeight(0) != height) {
            if (pictureView != null) pictureView.close();
            if (picture != null) picture.close();
            picture = device.createTexture("oPhone", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, width, height, 1, 1);
            pictureView = device.createTextureView(picture);
        }
        device.createCommandEncoder().writeToTexture(picture, pixels, NativeImage.Format.RGBA, 0, 0, 0, 0, width, height);
    }
}
