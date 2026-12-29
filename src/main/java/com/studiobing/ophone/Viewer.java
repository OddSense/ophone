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

    private enum Grab { NOTHING, UNCLEAR, PAGE, CLOSE, PAN, STRIP, SCRUB, INFO }

    private static final float GAP = 4, KEYS = 145, STRIP = 129.5F, TALL = 8, NARROW = 4.6F, WIDE = 7.4F, LEFT = Canvas.X + 14, ROOM = Canvas.WIDTH - 28, MOST = 8;
    private static final int LONG = 280, DOUBLE = 300, PICTURES = 9;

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
    private final Details sheet;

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
        } else at = Math.clamp(all.indexOf(now) >= 0 ? all.indexOf(now) : at, 0, all.size() - 1);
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
        if (film != null) film.close();
        film = null;
        filmed = null;
    }

    /** Something else is in front, so a video waits. */
    void pause() {
        if (film != null) film.pause();
    }

    boolean back() {
        if (details) details = false;
        else if (wanted > 1) rest();
        else close();
        return true;
    }

    private void rest() {
        wanted = 1;
        panX = panY = 0;
    }

    void go(int by) {
        int to = Math.clamp(at + by, 0, all.size() - 1);
        if (to == at) return;
        off += (to - at) * (Canvas.WIDTH + GAP);
        // Far away ones aren't passed one by one.
        off = Math.clamp(off, -Canvas.WIDTH - GAP, Canvas.WIDTH + GAP);
        at = to;
        zoom = 1;
        rest();
        stop();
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
        panX = Math.clamp(panX, -right, right);
        panY = Math.clamp(panY, -down, down);
    }

    // ---------------------------------------------------------------- the finger

    private boolean video() {
        return Photos.video(photo());
    }

    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        before = Util.getMeasuringTimeMs();
        speedX = speedY = 0;
        grabbed = 0;
        if (closing) grab = Grab.NOTHING;
        else if (details && at.y > sheet.top(info.part)) {
            grab = Grab.INFO;
            info.grab();
        } else if (!plain && !details && Math.abs(at.y - STRIP) < TALL / 2 + 2.5F) {
            grab = video() ? Grab.SCRUB : Grab.STRIP;
            if (video() && film != null && at.x > LEFT - 2 && at.x < LEFT + ROOM + 2) film.hold(second(at.x));
        } else grab = Grab.UNCLEAR;
    }

    private double second(float x) {
        return film == null ? 0 : Math.clamp((x - LEFT) / ROOM, 0, 1) * film.seconds();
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
            case STRIP -> {
                if (at.distance(start) < 2.5F) tapStrip(at.x);
            }
            case UNCLEAR -> tap(at);
            default -> {
            }
        }
    }

    private void tapStrip(float x) {
        float far = x - Canvas.MIDDLE;
        if (Math.abs(far) > WIDE / 2 + 1) go(Math.round((far - Math.signum(far) * (WIDE - NARROW) / 2) / (NARROW + 0.5F)));
    }

    private void tap(Vector2f at) {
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
            else closer(at, 2.5F);
            return;
        }
        tappedAt = now;
        tapped.set(at);
        plain = !plain;
    }

    /** What's under the finger stays there. */
    private void closer(Vector2f at, float times) {
        float to = Math.clamp(wanted * times, 1, MOST), grown = to / wanted;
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
        if (Math.abs(right) > 0.4 && off == 0) go(right > 0 ? 1 : -1);
    }

    boolean key(KeyInput input) {
        if (input.isLeft() || input.isRight()) go(input.isRight() ? 1 : -1);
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
        zoom = Math.abs(zoom - wanted) < 0.003F ? wanted : zoom + (wanted - zoom) * Math.min(1, seconds * 16);
        info.go(details, seconds * 14);
        bars.go(!plain && !closing && awayY < 4 && (part >= 1 || closing), seconds * 16);
        background = closing ? background * (1 - part) : part * (1 - Math.min(1, Math.max(0, awayY) / 90));
        if (part >= 1 && !closing && off == 0) film();

        // Everything below waits.
        c.cover();
        int dark = Canvas.mix(Canvas.BACK, Canvas.BLACK, plain || bars.part < 1 && !Canvas.isDark() ? 1 - bars.part : 0);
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
        if (bars.part > 0.02F) bars(c, bars.part);
        if (info.part > 0.005F) sheet.draw(c, photo(), info.part);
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
    }

    private void above(Canvas c, Path photo, float part) {
        int back = Canvas.BACK & 0xFFFFFF;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 30, 0, faded(0xD8000000 | back, part), faded(0xA0000000 | back, part), back);
        String place = phone.photos.facts.of(photo).place(), day = Shelf.date(phone.photos.when(photo).toLocalDate()), time = phone.photos.when(photo).format(Canvas.HOUR);
        String above = place.isEmpty() ? day : place, under = place.isEmpty() ? time : day + "  " + time;
        float wide = Math.min(44, Math.max(c.boldWidth(above) * 0.42F, c.width(under) * 0.33F) + 9);
        c.glass(Canvas.MIDDLE - wide / 2, Canvas.TOP + 0.9F, wide, 9.4F, 4.7F, Canvas.bar(false));
        c.boldCentered(c.boldFit(above, 0.42F, wide - 6), Canvas.MIDDLE, Canvas.TOP + 2.4F, 0.42F, Canvas.INK);
        c.centered(c.fit(under, 0.33F, wide - 6), Canvas.MIDDLE, Canvas.TOP + 6.2F, 0.33F, Canvas.SOFT);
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
        frames(c, phone.photos, photo(), LEFT, STRIP - 3.6F, ROOM, 7.2F, PICTURES);
        if (film == null) return;
        float x = LEFT + ROOM * (float) (film.position() / Math.max(0.01, film.seconds()));
        c.box(x - 0.75F, STRIP - 4.6F, 1.5F, 9.2F, 0.75F, 0x59000000);
        c.box(x - 0.5F, STRIP - 4.5F, 1, 9, 0.5F, Canvas.WHITE);
        if (plays && grab != Grab.SCRUB) return;
        String time = Grid.time(film.position(), true) + " / " + Grid.time(film.seconds(), false);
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
        Facts.Fact fact = photos.facts.of(video);
        int all = Math.max(1, Math.round(fact.length * 0.03F));
        c.box(x, y, wide, high, 1.4F, Canvas.GRAY);
        for (int i = 0; i < count; i++) {
            Photos.Shown one = photos.frame(video, all * i / count);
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
