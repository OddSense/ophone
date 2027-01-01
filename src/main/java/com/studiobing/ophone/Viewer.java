package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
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
import java.util.function.Function;

/**
 * One photo or video on the whole glass. It comes out of its place in the grid and goes back there, and the finger takes it along everywhere: to the
 * next one, closer, or away.
 */
final class Viewer {
    /** What can be done with it, which its page does. */
    interface Host {
        void share(List<Path> photos, float x);

        void edit(Path photo);

        void more(Path photo, float x, float y);

        void trash(List<Path> photos);

        void recover(List<Path> photos);
    }

    private enum Grab { NOTHING, UNCLEAR, PAGE, CLOSE, PAN, STRIP, SCRUB, SLOW, INFO, PLAY, LIFT }

    private static final float GAP = 4, KEYS = 145, STRIP = 129.5F, TICKS = 121, TALL = 8, NARROW = 4.6F, WIDE = 7.4F, LEFT = Canvas.X + 14, MOST = 8;
    private static float ROOM;

    static {
        Canvas.fit(() -> ROOM = Canvas.WIDTH - 28);
    }

    private static final int LONG = 280, DOUBLE = 300, PICTURES = 9, HOLD = 360, TOLD = 1700;

    private final Phone phone;
    private final Host host;
    private final boolean bin;
    private final Function<Path, float @Nullable []> places;
    private final List<Path> all;
    private int at;
    /** How far the photo is on its way out of the grid, and from where it goes back into it. */
    private long since = Util.getMeasuringTimeMs();
    private boolean closing;
    private float @Nullable [] cell;
    private float left, top, size, background;
    /** How far the finger has moved it, and how close it is. */
    private float off, zoom = 1, wanted = 1, panX, panY, awayX, awayY;
    /** How fast it still moves after somebody has let it go. */
    private float glideX, glideY;
    /** One that's there in all its pixels, as somebody looks at it from close up. */
    private @Nullable Path whole;
    private final SlowStrip ticks = new SlowStrip();
    private boolean slows;
    private boolean plain;
    private final Pull bars = new Pull();
    final Pull info = new Pull();
    private boolean details;
    private final Vector2f start = new Vector2f(), last = new Vector2f(), tapped = new Vector2f(-99, -99);
    private Grab grab = Grab.NOTHING;
    private float grabbed, speedX, speedY;
    private long before, tappedAt;
    private @Nullable Film film;
    private @Nullable Path filmed;
    /** What happened around the photo, if it's a Live Photo, and whether somebody has just swiped to it. */
    private @Nullable LivePhoto live;
    private @Nullable Path lived;
    private @Nullable Motion living;
    private boolean swiped;
    private final Choices motions = new Choices();
    /** Somebody who was taken out of it, and what they become. */
    private @Nullable Lifted lifted;
    private @Nullable StickerMaker maker;
    private long pressed;
    private boolean tried;
    /** What has just been done with it, in a few words. */
    private String told = "";
    private long toldAt = -TOLD;
    private final Details sheet;
    /** Siri, for questions about what's in the photo. */
    private final Glance glance;
    private boolean asks;
    private final Pull asking = new Pull();

    Viewer(Phone phone, Host host, List<Path> all, Path open, boolean bin, Function<Path, float @Nullable []> places) {
        this.phone = phone;
        this.host = host;
        this.all = new ArrayList<>(all);
        this.bin = bin;
        this.places = places;
        at = Math.max(0, this.all.indexOf(open));
        cell = places.apply(open);
        bars.part = 0;
        sheet = new Details(phone);
        glance = new Glance(phone, new Glance.View() {
            @Override
            public @Nullable Scene scene() {
                return phone.photos.scene(photo());
            }

            @Override
            public float[] place() {
                return Viewer.this.place();
            }

            @Override
            public float @Nullable [] frame(Thing one) {
                Scene scene = scene();
                if (scene == null) return null;
                if (one.kind != Thing.Kind.BLOCK) return one.seen ? new float[]{one.left, one.top, one.right, one.bottom} : null;
                float[] at = scene.where(one);
                // Nobody has written down how large it looks, only where it is.
                return at == null ? null : new float[]{at[0] - 0.07F, at[1] - 0.05F, at[0] + 0.07F, at[1] + 0.05F};
            }

            @Override
            public @Nullable Thing at(float u, float v) {
                Scene scene = scene();
                return scene == null || u < 0 || v < 0 || u > 1 || v > 1 ? null : scene.at(u, v);
            }
        });
    }

    boolean asks() {
        return asks;
    }

    /** Asks Siri about it from now on, or not anymore. */
    void ask(boolean on) {
        if (asks == on) return;
        asks = on;
        details = false;
        rest();
        if (on) {
            pause();
            glance.open();
        } else glance.close();
    }

    boolean typing() {
        return asks && glance.writes();
    }

    void type(String text) {
        if (asks) glance.field.type(text);
    }

    Path photo() {
        return all.get(at);
    }

    /** The one that isn't in the grid while it's here. */
    @Nullable Path hidden() {
        return covers() ? null : photo();
    }

    /** Whether nothing below it can be seen, so it doesn't have to be drawn. */
    boolean covers() {
        return !closing && opened() >= 1 && awayY == 0;
    }

    boolean gone() {
        return closing && opened() >= 1;
    }

    private float opened() {
        return Math.clamp((Util.getMeasuringTimeMs() - since) / (float) LONG, 0, 1);
    }

    /** It's not in the list anymore, so the next one takes its place. */
    void remove(List<Path> photos) {
        Path now = photo();
        all.removeAll(photos);
        stop();
        if (all.isEmpty()) {
            closing = true;
            since = 0;
            all.add(now);
            at = 0;
        } else at = Within.of(all.indexOf(now) >= 0 ? all.indexOf(now) : at, 0, all.size() - 1);
        rest();
    }

    void close() {
        if (closing) return;
        float[] full = place();
        left = full[0];
        top = full[1];
        size = full[2];
        closing = true;
        since = Util.getMeasuringTimeMs();
        cell = places.apply(photo());
        details = false;
        stop();
    }

    /** Nobody sees it anymore. */
    void stop() {
        ask(false);
        if (film != null) film.close();
        film = null;
        filmed = null;
        if (whole != null) phone.photos.away(whole);
        whole = null;
        still();
        motions.close();
        if (lifted != null) lifted.close();
        if (maker != null) maker.close();
        lifted = null;
        maker = null;
    }

    private void still() {
        if (live != null) live.close();
        live = null;
        lived = null;
    }

    /** Whether there's something to press that's on top of everything else. */
    boolean chooses() {
        return maker != null || motions.isOpen() || lifted != null && lifted.menu.isOpen();
    }

    void tell(String what) {
        told = what;
        toldAt = Util.getMeasuringTimeMs();
    }

    /** Something else is in front, so a video waits. */
    void pause() {
        if (film != null) film.pause();
        if (live != null) live.pause();
    }

    boolean back() {
        if (maker != null) maker.leave();
        else if (motions.close()) return true;
        else if (lifted != null) lifted.leave();
        else if (asks) {
            if (!glance.back()) ask(false);
        } else if (details) details = false;
        else if (wanted > 1) rest();
        else close();
        return true;
    }

    private void rest() {
        wanted = 1;
        panX = panY = glideX = glideY = 0;
    }

    void go(int by) {
        int to = Within.of(at + by, 0, all.size() - 1);
        if (to == at) return;
        off += (to - at) * (Canvas.WIDTH + GAP);
        // Far away ones aren't passed one by one.
        off = Within.of(off, -Canvas.WIDTH - GAP, Canvas.WIDTH + GAP);
        at = to;
        zoom = 1;
        rest();
        stop();
        swiped = true;
    }

    // ---------------------------------------------------------------- where it is

    private float shape(Path photo) {
        Facts.Fact fact = phone.photos.facts.of(photo);
        if (fact.width > 0 && fact.height > 0) return (float) fact.width / fact.height;
        Photos.Shown shown = phone.photos.small(photo);
        return shown == null ? Photos.SHAPE : (float) shown.width() / shown.height();
    }

    /** How large all of it is: left, top, width and height. */
    private float[] whole(Path photo) {
        float shape = shape(photo), wide = Math.min(Canvas.WIDTH, Canvas.HEIGHT * shape), high = wide / shape, middle = Canvas.Y + Canvas.HEIGHT / 2F - info.part * 34;
        return new float[]{Canvas.MIDDLE - wide / 2, middle - high / 2, wide, high};
    }

    private float[] place() {
        float[] whole = whole(photo());
        float smaller = zoom * (1 - Math.min(0.45F, Math.max(0, awayY) / 260)), wide = whole[2] * smaller, high = whole[3] * smaller;
        return new float[]{whole[0] + whole[2] / 2 - wide / 2 + panX + awayX + off, whole[1] + whole[3] / 2 - high / 2 + panY + awayY, wide, high};
    }

    /** Not farther than to its edges. */
    private void bound() {
        float[] whole = whole(photo());
        float right = Math.max(0, (whole[2] * wanted - Canvas.WIDTH) / 2), down = Math.max(0, (whole[3] * wanted - Canvas.HEIGHT) / 2);
        panX = Within.of(panX, -right, right);
        panY = Within.of(panY, -down, down);
    }

    // ---------------------------------------------------------------- the finger

    private boolean video() {
        return Photos.video(photo());
    }

    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        before = Util.getMeasuringTimeMs();
        speedX = speedY = glideX = glideY = 0;
        grabbed = 0;
        pressed = before;
        tried = false;
        if (closing) grab = Grab.NOTHING;
        else if (lifted != null || maker != null) {
            grab = Grab.NOTHING;
            if (lifted != null) lifted.leave();
        }
        else if (details && at.y > sheet.top(info.part)) {
            grab = Grab.INFO;
            info.grab();
        } else if (!plain && !asks && !details && !bin && slow() != null && !slows && Math.abs(at.y - TICKS) < SlowStrip.HIGH / 2 + 1 && ticks.grab(slow(), at.x, LEFT, ROOM)) grab = Grab.SLOW;
        else if (!plain && !asks && !details && Math.abs(at.y - STRIP) < TALL / 2 + 2.5F) {
            grab = video() ? Grab.SCRUB : Grab.STRIP;
            if (video() && film != null && at.x > LEFT - 2 && at.x < LEFT + ROOM + 2) film.hold(second(at.x));
        } else grab = Grab.UNCLEAR;
    }

    private double second(float x) {
        float part = Math.clamp((x - LEFT) / ROOM, 0, 1);
        Slow slow = slow();
        // The row is as long as what was filmed.
        return film == null ? 0 : slow != null ? slow.out(part * slow.length()) / 1000 : part * film.seconds();
    }

    private @Nullable Slow slow() {
        return video() ? phone.photos.facts.of(photo()).slow : null;
    }

    void drag(Vector2f at) {
        long now = Util.getMeasuringTimeMs();
        float right = at.x - last.x, down = at.y - last.y;
        if (now > before) {
            speedX += (right / (now - before) - speedX) * 0.5F;
            speedY += (down / (now - before) - speedY) * 0.5F;
            before = now;
        }
        last.set(at);
        if (grab == Grab.UNCLEAR && at.distance(start) > 2.5F) {
            boolean across = Math.abs(at.x - start.x) > Math.abs(at.y - start.y);
            if (wanted > 1.01F) grab = Grab.PAN;
            else if (asks) grab = Grab.NOTHING;
            else if (across) grab = Grab.PAGE;
            else if (at.y > start.y && !details) grab = Grab.CLOSE;
            else {
                grab = Grab.INFO;
                info.grab();
            }
        }
        switch (grab) {
            case PAN -> {
                panX += right;
                panY += down;
                bound();
            }
            // At the end of all of them it only gives in a little.
            case PAGE -> off += right * (off + right > 0 && this.at == 0 || off + right < 0 && this.at == all.size() - 1 ? 0.35F : 1);
            case CLOSE -> {
                awayX = at.x - start.x;
                awayY = Math.max(0.01F, at.y - start.y);
            }
            case INFO -> info.by((start.y - at.y) / Details.HIGH);
            case SCRUB -> {
                if (film != null) film.hold(second(at.x));
            }
            case SLOW -> ticks.drag(at.x, LEFT, ROOM);
            case LIFT -> {
                if (lifted != null) lifted.drag(at);
            }
            case STRIP -> {
                grabbed -= right / (NARROW + 0.5F);
                int by = Math.round(grabbed);
                if (by != 0) {
                    grabbed -= by;
                    go(by);
                    off = 0;
                }
            }
            default -> {
            }
        }
    }

    void up(Vector2f at) {
        Grab was = grab;
        grab = Grab.NOTHING;
        if (Util.getMeasuringTimeMs() - before > 90) speedX = speedY = 0;
        switch (was) {
            case PAGE -> {
                if (off < -Canvas.WIDTH * 0.4F || speedX < -Pull.FLICK) go(1);
                else if (off > Canvas.WIDTH * 0.4F || speedX > Pull.FLICK) go(-1);
            }
            case CLOSE -> {
                if (awayY > 22 || speedY > Pull.FLICK) close();
            }
            case INFO -> details = info.let(-speedY);
            case SCRUB -> {
                if (film != null) film.let();
            }
            case PAN -> {
                glideX = speedX;
                glideY = speedY;
            }
            case SLOW -> slow(ticks.let());
            case STRIP -> {
                if (at.distance(start) < 2.5F) tapStrip(at.x);
            }
            case LIFT -> {
                if (lifted != null) lifted.let();
            }
            case PLAY -> {
                if (live != null) live.let();
            }
            case UNCLEAR -> tap(at);
            default -> {
            }
        }
    }

    /** The finger rests on it: whoever is there comes out of it, and otherwise it moves. */
    private void held() {
        tried = true;
        float[] at = place();
        float u = (start.x - at[0]) / at[2], v = (start.y - at[1]) / at[3];
        Cutouts who = bin || u < 0 || v < 0 || u > 1 || v > 1 ? null : phone.photos.cutouts(photo());
        int which = who == null ? 0 : who.at(u, v, 1.4F / at[2]);
        if (which != 0) {
            grab = Grab.LIFT;
            if (live != null) live.let();
            Path photo = photo();
            lifted = new Lifted(phone, photo, which, last, this::sticker, this::send);
        } else if (live != null && live.holds()) {
            grab = Grab.PLAY;
            live.play();
        }
    }

    /** Asks what it should be made of first. */
    private void sticker() {
        if (lifted == null || lifted.cut() == null) return;
        maker = new StickerMaker(phone, lifted.cut(), image -> phone.stickers.add(image, file -> {
            if (file != null) tell(Canvas.say("sticker_added"));
        }));
    }

    private void send() {
        if (lifted == null || lifted.cut() == null) return;
        StickerMaker.plain(phone, lifted.cut(), image -> phone.stickers.add(image, file -> {
            if (file != null) phone.stick(file);
        }));
    }

    /** Another part of it is slow now, so the video is made again. Until that's done, the old one goes on. */
    private void slow(@Nullable Slow how) {
        Path video = photo();
        if (how == null || how.equals(slow())) return;
        slows = true;
        phone.photos.slow(video, how, () -> {
            slows = false;
            if (!closing && video.equals(photo())) stop();
        });
    }

    private void tapStrip(float x) {
        float far = x - Canvas.MIDDLE;
        if (Math.abs(far) > WIDE / 2 + 1) go(Math.round((far - Math.signum(far) * (WIDE - NARROW) / 2) / (NARROW + 0.5F)));
    }

    private void tap(Vector2f at) {
        if (asks) {
            glance.tap(at);
            return;
        }
        if (details) {
            details = false;
            return;
        }
        long now = Util.getMeasuringTimeMs();
        if (now - tappedAt < DOUBLE && tapped.distance(at) < 4) {
            tappedAt = 0;
            // The first of the two taps took them away.
            plain = !plain;
            if (wanted > 1.01F) rest();
            // A panorama is as high as the glass then.
            else closer(at, Math.max(2.5F, wide() ? Canvas.HEIGHT / whole(photo())[3] : 0));
            return;
        }
        tappedAt = now;
        tapped.set(at);
        plain = !plain;
    }

    private boolean wide() {
        return shape(photo()) > 2;
    }

    /** What's under the finger stays there. */
    private void closer(Vector2f at, float times) {
        float to = Within.of(wanted * times, 1, wide() ? 2 * MOST : MOST), grown = to / wanted;
        float[] whole = whole(photo());
        float x = at.x - (whole[0] + whole[2] / 2), y = at.y - (whole[1] + whole[3] / 2);
        panX = x - (x - panX) * grown;
        panY = y - (y - panY) * grown;
        wanted = to;
        if (to == 1) rest();
        bound();
    }

    void wheel(Vector2f at, double down) {
        if (!details && !closing) closer(at, (float) Math.pow(1.18, -down));
        else if (details && down < 0) details = false;
    }

    void across(double right) {
        if (Math.abs(right) > 0.4 && off == 0 && !asks) go(right > 0 ? 1 : -1);
    }

    boolean key(KeyInput input) {
        if (asks) {
            if (glance.writes()) glance.key(input);
            else if (input.isEnterOrSpace()) glance.talk();
            else return false;
        } else if (input.isLeft() || input.isRight()) go(input.isRight() ? 1 : -1);
        else if (input.key() == GLFW.GLFW_KEY_SPACE && film != null) film.toggle();
        else if (input.key() == GLFW.GLFW_KEY_BACKSPACE || input.key() == GLFW.GLFW_KEY_DELETE) host.trash(List.of(photo()));
        else return false;
        return true;
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        float part = opened();
        part = 1 - (1 - part) * (1 - part) * (1 - part);
        if (grab != Grab.PAGE) off = Math.abs(off) < 0.1F ? 0 : Phone.toward(off, 0, seconds * 15);
        if (grab != Grab.CLOSE && !closing) {
            awayX = Phone.toward(awayX, 0, seconds * 16);
            awayY = awayY < 0.1F ? 0 : Phone.toward(awayY, 0, seconds * 16);
        }
        if (grab == Grab.NOTHING && Math.abs(glideX) + Math.abs(glideY) > 0.002F) {
            panX += glideX * seconds * 1000;
            panY += glideY * seconds * 1000;
            float slower = (float) Math.exp(-seconds * 4.5F);
            glideX *= slower;
            glideY *= slower;
            bound();
        }
        zoom = Math.abs(zoom - wanted) < 0.003F ? wanted : zoom + (wanted - zoom) * Math.min(1, seconds * 16);
        info.go(details, seconds * 14);
        asking.go(asks && !closing, seconds * 14);
        bars.go(!plain && !asks && !closing && awayY < 4 && (part >= 1 || closing), seconds * 16);
        background = closing ? background * (1 - part) : part * (1 - Math.min(1, Math.max(0, awayY) / 90));
        if (part >= 1 && !closing && off == 0) {
            film();
            live();
            if (!bin) phone.photos.cutouts(photo());
        }
        if (grab == Grab.UNCLEAR && !tried && !asks && !details && !video() && Util.getMeasuringTimeMs() - pressed > HOLD) held();

        // Everything below waits.
        c.cover();
        int dark = Canvas.mix(Canvas.BACK, Canvas.BLACK, plain || asks || bars.part < 1 && !Canvas.isDark() ? 1 - bars.part : 0);
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(255 * background) << 24 | dark & 0xFFFFFF);
        if (closing) {
            closed(c, part);
            return;
        }
        float[] full = place();
        if (off > 0 && at > 0) one(c, all.get(at - 1), off - Canvas.WIDTH - GAP);
        if (off < 0 && at < all.size() - 1) one(c, all.get(at + 1), off + Canvas.WIDTH + GAP);
        if (part < 1 && cell != null) for (int i = 0; i < 4; i++) full[i] = cell[i] + (full[i] - cell[i]) * part;
        else if (part < 1) {
            float small = 0.9F + 0.1F * part;
            full = new float[]{full[0] + full[2] * (1 - small) / 2, full[1] + full[3] * (1 - small) / 2, full[2] * small, full[3] * small};
        }
        picture(c, photo(), full);
        if (live != null && part >= 1) live.draw(c, full, seconds, phone.photos.small(photo()));
        if (bars.part > 0.02F) bars(c, bars.part);
        if (asks || asking.part > 0.02F) asking(c, asking.part, seconds);
        if (info.part > 0.005F) sheet.draw(c, photo(), info.part);
        if (lifted != null) {
            lifted.draw(c, full, seconds);
            if (lifted.gone() && maker == null) {
                lifted.close();
                lifted = null;
            }
        }
        motions.draw(c, seconds);
        if (maker != null) {
            maker.draw(c, seconds);
            if (maker.gone()) {
                maker.close();
                maker = null;
            }
        }
        told(c);
    }

    private void told(Canvas c) {
        float since = Util.getMeasuringTimeMs() - toldAt, part = Math.clamp(Math.min(since / 160, (TOLD - since) / 260), 0, 1);
        if (part < 0.02F) return;
        float size = 0.4F, wide = c.boldWidth(told) * size + 9, y = Canvas.TOP + 24;
        c.box(Canvas.MIDDLE - wide / 2, y - 3.6F, wide, 7.2F, 3.6F, faded(0xD01C1C20, part));
        c.rim(Canvas.MIDDLE - wide / 2, y - 3.6F, wide, 7.2F, 3.6F, 0.6F * part);
        c.boldCentered(told, Canvas.MIDDLE, y - 3.5F * size + 0.1F, size, faded(Canvas.WHITE, part));
    }

    /** Gets everything ready for somebody who holds it, or starts what never stops. */
    private void live() {
        Path now = photo(), file = bin ? null : phone.photos.film(now);
        Motion how = phone.photos.facts.of(now).live;
        if (live != null && (file == null || !file.equals(lived) || how != living)) still();
        if (file == null || live != null || how == null) {
            if (how == null || !how.plays()) swiped = false;
            return;
        }
        try {
            live = new LivePhoto(phone, file, how, phone.photos.facts.of(now).still / 1000.0);
            lived = file;
            living = how;
            if (swiped) live.glimpse();
            swiped = false;
        } catch (IOException e) {
            OPhone.LOG.info("oPhone can't play what's around {}", now.getFileName());
        }
    }

    private void closed(Canvas c, float part) {
        float high = size / shape(photo());
        float[] from = {left, top, size, high}, to = cell != null ? cell : new float[]{left + size * 0.25F, top + high * 0.25F + 30, size * 0.5F, high * 0.5F};
        for (int i = 0; i < 4; i++) from[i] += (to[i] - from[i]) * part;
        // Without a place to go to, it fades away.
        Photos.Shown shown = shown(photo());
        if (shown != null) PhotosPage.picture(c, shown, from[0], from[1], from[2], from[3], 0, cell != null ? Canvas.WHITE : Math.round(255 * (1 - part)) << 24 | 0xFFFFFF);
    }

    private Photos.@Nullable Shown shown(Path photo) {
        if (zoom > 1.8F && !closing && photo.equals(photo()) && !Photos.video(photo) && wide()) {
            whole = photo;
            Photos.Shown sharp = phone.photos.whole(photo);
            if (sharp != null) return sharp;
        }
        Photos.Shown large = phone.photos.large(photo);
        return large == null ? phone.photos.small(photo) : large;
    }

    private void one(Canvas c, Path photo, float right) {
        float[] whole = whole(photo);
        whole[0] += right;
        picture(c, photo, whole);
    }

    private void picture(Canvas c, Path photo, float[] at) {
        if (film != null && photo.equals(filmed)) {
            GpuTextureView view = film.view();
            if (view != null) {
                c.image(view, FilterMode.LINEAR, at[0], at[1], at[2], at[3], 0, 0, 0, 1, 1);
                return;
            }
        }
        Photos.Shown shown = shown(photo);
        if (shown != null) PhotosPage.picture(c, shown, at[0], at[1], at[2], at[3], 0);
    }

    /** Opens the video once it's in front, and starts it. */
    private void film() {
        Path now = photo();
        if (!Photos.video(now) || now.equals(filmed)) return;
        stop();
        filmed = now;
        try {
            film = new Film(now, phone.music.speaker, phone.settings::volume);
            film.play();
        } catch (IOException e) {
            OPhone.LOG.info("{} isn't a video of the phone", now.getFileName());
        }
    }

    // ---------------------------------------------------------------- the buttons

    private static int faded(int color, float part) {
        return Math.round((color >>> 24) * part) << 24 | color & 0xFFFFFF;
    }

    private void bars(Canvas c, float part) {
        Path photo = photo();
        // They come in from the edges, and never show outside of the glass.
        Paint.Shift was = c.paint.shift();
        float up = (1 - part) * 26;
        c.paint.shift(new Paint.Shift(was.x(), was.y() - up * was.size(), was.size()));
        c.window(Canvas.Y + up, Canvas.BOTTOM, Canvas.ROUND);
        above(c, photo, part);
        c.whole();
        c.paint.shift(was);
        c.lower((1 - part) * 40, () -> under(c, photo, part));
        siri(c, part);
        portrait(c, photo, part);
        badge(c, photo, part);
    }

    /** Says what a Live Photo does, which a touch changes. */
    private void badge(Canvas c, Path photo, float part) {
        Motion how = phone.photos.facts.of(photo).live;
        if (how == null || bin || details) return;
        String text = how.badge();
        float size = 0.3F, wide = c.boldWidth(text) * size + 12.2F, x = Canvas.X + 4, y = Canvas.TOP + 16.4F;
        boolean lit = c.lit(c.spot(x - 1, y - 3.6F, wide + 2, 7.2F, () -> motions(photo, x, y)));
        c.box(x, y - 2.7F, wide, 5.4F, 2.7F, faded(lit || motions.isOpen() ? 0xD0444449 : 0xA81C1C20, part));
        c.rim(x, y - 2.7F, wide, 5.4F, 2.7F, 0.6F * part);
        int color = faded(how == Motion.OFF ? 0xFF9A9AA0 : Canvas.WHITE, part);
        c.mark(how.mark, x + 1.6F, y - 1.9F, 3.8F, color);
        c.bold(text, x + 6.3F, y - 3.5F * size + 0.05F, size, color);
        c.mark(Canvas.Mark.DOWN, x + wide - 4.6F, y - 1.1F, 2.4F, color);
    }

    private void motions(Path photo, float x, float y) {
        Motion now = phone.photos.facts.of(photo).live;
        List<Choices.Choice> all = new ArrayList<>();
        for (Motion one : Motion.values()) all.add(new Choices.Choice(one == now ? Canvas.Mark.CHECK : one.mark, one.title(), () -> phone.photos.motion(photo, one, () -> {
        })));
        motions.open(x + 5, y + 4, false, all.toArray(Choices.Choice[]::new));
    }

    /** Says that it's a portrait, and leads to what can be changed about that. */
    private void portrait(Canvas c, Path photo, float part) {
        Facts.Fact fact = phone.photos.facts.of(photo);
        if (fact.portrait == null || bin || details) return;
        boolean on = (fact.edit != null && fact.edit.portrait != null ? fact.edit.portrait : fact.portrait.style()).on();
        String text = Canvas.say("portrait_badge");
        float size = 0.3F, wide = c.boldWidth(text) * size + 8.6F, x = Canvas.X + 4, y = Canvas.TOP + 16.4F;
        boolean lit = c.lit(c.spot(x - 1, y - 3.6F, wide + 2, 7.2F, () -> host.edit(photo)));
        c.box(x, y - 2.7F, wide, 5.4F, 2.7F, faded(lit ? 0xD0444449 : 0xA81C1C20, part));
        c.rim(x, y - 2.7F, wide, 5.4F, 2.7F, 0.6F * part);
        int color = faded(on ? Canvas.WHITE : 0xFF9A9AA0, part);
        c.mark(Canvas.Mark.CUBE, x + 1.7F, y - 1.8F, 3.6F, color);
        c.bold(text, x + 6.3F, y - 3.5F * size + 0.05F, size, color);
    }

    private static final float ASK = Canvas.BOTTOM - 17;

    /** What Siri says about it, and its keys below the photo. */
    private void asking(Canvas c, float part, float seconds) {
        float[] at = place();
        if (asks) glance.draw(c, Math.min(at[1] + at[3], ASK - Glance.RING - 1.5F) - 2, seconds);
        c.lower((1 - part) * 34, () -> glance.keys(c, ASK));
        if (asks) c.titleButton(Canvas.Mark.CROSS, false, () -> ask(false));
    }

    /** For a photo that Siri knows something about. */
    private void siri(Canvas c, float part) {
        if (bin || details || video() || phone.photos.scene(photo()) == null) return;
        float[] at = place();
        float round = 4.6F, x = Math.min(at[0] + at[2], Canvas.RIGHT) - round - 2.6F, y = Math.min(at[1] + at[3], STRIP - TALL / 2 - 2) - round - 2.6F;
        boolean lit = c.lit(c.spot(x - round - 1, y - round - 1, 2 * round + 2, 2 * round + 2, () -> ask(true)));
        c.disc(x, y, round, faded(lit ? 0xD0444449 : 0xA81C1C20, part));
        c.rim(x - round, y - round, 2 * round, 2 * round, round, 0.6F * part);
        c.mark(Canvas.Mark.SIRI_RING, x - 4.2F, y - 4.2F, 8.4F, faded(Canvas.WHITE, part));
    }

    private void above(Canvas c, Path photo, float part) {
        int back = Canvas.BACK & 0xFFFFFF;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 30, 0, faded(0xD8000000 | back, part), faded(0xA0000000 | back, part), back);
        String place = phone.photos.facts.of(photo).place(), day = Shelf.date(phone.photos.when(photo).toLocalDate()), time = phone.photos.when(photo).format(Canvas.HOUR);
        String above = place.isEmpty() ? day : place, under = place.isEmpty() ? time : day + "  " + time;
        float wide = Math.min(44, Math.max(c.boldWidth(above) * 0.42F, c.width(under) * 0.33F) + 9);
        c.glass(Canvas.MIDDLE - wide / 2, Canvas.TOP + 0.9F, wide, 9.4F, 4.7F, Canvas.bar(false));
        c.boldCentered(c.boldFit(above, 0.42F, wide - 6), Canvas.MIDDLE, Canvas.TOP + 2.4F, 0.42F, Canvas.INK);
        c.centered(c.fit(under, 0.33F, wide - 6), Canvas.MIDDLE, Canvas.TOP + 6.2F, 0.33F, 0xD0000000 | Canvas.INK & 0xFFFFFF);
        c.titleButton(Canvas.Mark.BACK, false, this::close);
        if (!bin) c.titleButton(Canvas.Mark.MORE, true, () -> host.more(photo, Canvas.RIGHT - 8, Canvas.TOP + 12));
    }

    private void under(Canvas c, Path photo, float part) {
        int back = Canvas.BACK & 0xFFFFFF;
        c.fade(Canvas.X, STRIP - 12, Canvas.WIDTH, Canvas.BOTTOM - STRIP + 12, 0, back, faded(0xA0000000 | back, part), faded(0xD8000000 | back, part));
        if (!details) {
            if (video()) scrubber(c);
            else strip(c);
        }
        if (bin) below(c, photo);
        else keys(c, photo);
    }

    private void below(Canvas c, Path photo) {
        c.button(Canvas.say("delete"), Canvas.X + 5, KEYS - 5.5F, 26, 11, Canvas.FILL, () -> host.trash(List.of(photo)));
        c.button(Canvas.say("recover"), Canvas.RIGHT - 31, KEYS - 5.5F, 26, 11, Canvas.BLUE, () -> host.recover(List.of(photo)));
    }

    private void keys(Canvas c, Path photo) {
        boolean mine = phone.photos.mine(photo), loved = phone.photos.facts.of(photo).loved;
        c.glassMark(Canvas.Mark.SHARE, Canvas.X + 10, KEYS, 10.6F, () -> host.share(List.of(photo), Canvas.X + 10));
        if (mine) c.glassMark(Canvas.Mark.TRASH, Canvas.RIGHT - 10, KEYS, 10.6F, () -> host.trash(List.of(photo)));
        int count = mine ? 3 : 1;
        float step = 11.4F, wide = count * step + 2, x = Canvas.MIDDLE - wide / 2 + 1;
        c.glass(x - 1, KEYS - 5.3F, wide, 10.6F, 5.3F, Canvas.bar(false));
        if (mine) {
            key(c, loved ? Canvas.Mark.HEART : Canvas.Mark.HEART_OUT, x + step / 2, loved ? Canvas.RED : Canvas.INK, () -> phone.photos.change(List.of(photo), fact -> fact.loved = !loved));
            x += step;
        }
        key(c, Canvas.Mark.INFO, x + step / 2, details ? Canvas.BLUE : Canvas.INK, () -> details = !details);
        x += step;
        if (mine) key(c, video() ? Canvas.Mark.CUT : Canvas.Mark.OPTIONS, x + step / 2, Canvas.INK, () -> host.edit(photo));
    }

    private static void key(Canvas c, Canvas.Mark mark, float middle, int color, Runnable action) {
        boolean lit = c.lit(c.spot(middle - 5.7F, KEYS - 5.5F, 11.4F, 11, action));
        if (lit) c.disc(middle, KEYS, 4.6F, Canvas.GRAY);
        c.mark(mark, middle - 3.1F, KEYS - 3.1F, 6.2F, color);
    }

    /** All of them next to each other, very small, with the one that's open in the middle. */
    private void strip(Canvas c) {
        if (all.size() < 2) return;
        float step = NARROW + 0.5F, moved = off / (Canvas.WIDTH + GAP), middle = Canvas.MIDDLE + moved * step, edge = (WIDE - NARROW) / 2 + 0.7F;
        int far = (int) (Canvas.WIDTH / 2F / step) + 2;
        for (int i = Math.max(0, at - far); i < Math.min(all.size(), at + far + 1); i++) {
            Photos.Shown small = phone.photos.small(all.get(i));
            float wide = i == at ? WIDE - (WIDE - NARROW) * Math.abs(moved) : NARROW, x = middle + (i - at) * step + (i > at ? edge : i < at ? -edge : 0) * (1 - Math.abs(moved)) - wide / 2;
            if (x > Canvas.RIGHT || x + wide < Canvas.X) continue;
            if (small == null) c.box(x, STRIP - TALL / 2, wide, TALL, 0.7F, Canvas.FILL);
            else PhotosPage.picture(c, small, x, STRIP - TALL / 2, wide, TALL, 0.7F);
        }
    }

    private void scrubber(Canvas c) {
        float y = STRIP - 5;
        c.glass(Canvas.X + 4, y, Canvas.WIDTH - 8, 10, 5, Canvas.bar(false));
        boolean plays = film != null && film.playing(), muted = film != null && film.muted;
        side(c, plays ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, Canvas.X + 9, () -> {
            if (film != null) film.toggle();
        });
        side(c, muted ? Canvas.Mark.MUTED : Canvas.Mark.SOUND, Canvas.RIGHT - 9, () -> {
            if (film != null) film.mute(!film.muted);
        });
        Slow slow = slow();
        frames(c, phone.photos, photo(), slow, LEFT, STRIP - 3.6F, ROOM, 7.2F, PICTURES);
        if (slow != null) {
            ticks.draw(c, slow, LEFT, TICKS, ROOM);
            y = TICKS - 1.4F;
        }
        if (film == null) return;
        double part = slow != null ? slow.raw(film.position() * 1000) / slow.length() : film.position() / Math.max(0.01, film.seconds());
        float x = LEFT + ROOM * (float) Math.min(1, part);
        c.box(x - 0.75F, STRIP - 4.6F, 1.5F, 9.2F, 0.75F, 0x59000000);
        c.box(x - 0.5F, STRIP - 4.5F, 1, 9, 0.5F, Canvas.WHITE);
        if (plays && grab != Grab.SCRUB && !slows) return;
        String time = slows ? Canvas.say("saving") : Grid.time(film.position(), true) + " / " + Grid.time(film.seconds(), false);
        float wide = c.boldWidth(time) * 0.34F + 5;
        c.box(Canvas.MIDDLE - wide / 2, y - 7, wide, 5, 2.5F, 0x80000000);
        c.boldCentered(time, Canvas.MIDDLE, y - 5.7F, 0.34F, Canvas.WHITE);
    }

    private static void side(Canvas c, Canvas.Mark mark, float middle, Runnable action) {
        boolean lit = c.lit(c.spot(middle - 5, STRIP - 5, 9.5F, 10, action));
        c.mark(mark, middle - 2.6F, STRIP - 2.6F, 5.2F, lit ? Canvas.SOFT : Canvas.INK);
    }

    /** What a video looks like from its start to its end. */
    static void frames(Canvas c, Photos photos, Path video, float x, float y, float wide, float high, int count) {
        frames(c, photos, video, null, x, y, wide, high, count);
    }

    /** @param slow if the row should be as long as what was filmed, and not as the slower video */
    private static void frames(Canvas c, Photos photos, Path video, @Nullable Slow slow, float x, float y, float wide, float high, int count) {
        Facts.Fact fact = photos.facts.of(video);
        int all = Math.max(1, Math.round(fact.length * 0.03F));
        c.box(x, y, wide, high, 1.4F, Canvas.GRAY);
        for (int i = 0; i < count; i++) {
            Photos.Shown one = photos.frame(video, slow == null ? all * i / count : (int) (slow.out((double) slow.length() * i / count) * 0.03));
            if (one == null) continue;
            float part = wide / count;
            // Only the ones at the ends have round corners, so the others go a little below their neighbors.
            PhotosPage.picture(c, one, x + i * part, y, part + (i < count - 1 ? 0.05F : 0), high, i == 0 || i == count - 1 ? 1 : 0);
        }
    }

    static String megabytes(long bytes) {
        return bytes < 1_000_000 ? Math.max(1, bytes / 1000) + " KB" : String.format(Locale.ROOT, "%.1f MB", bytes / 1e6);
    }
}
