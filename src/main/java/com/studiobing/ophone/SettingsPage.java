package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.studiobing.ophone.update.Release;
import com.studiobing.ophone.update.Updater;
import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Everything about the phone that can be changed: a list of topics, and a page for each. */
final class SettingsPage extends Page {
    private enum Part {
        MAIN, CONNECTIONS, BATTERY, DISPLAY, HOME, WALLPAPER, GALLERY, PHOTOS, TRY, SIRI, BODY, HAND, CAPTURE, NOTICES, SOUNDS, MESSAGES, CAMERA, PRIVACY, ACCOUNTS, UPDATE, ABOUT;

        String title() {
            return Canvas.say("settings." + name().toLowerCase(Locale.ROOT));
        }
    }

    private final Turntable table = new Turntable();
    private final Deque<Part> way = new ArrayDeque<>();
    private final Map<Part, Scroll> scrolls = new EnumMap<>(Part.class);
    private Part before = Part.MAIN;
    private final Slide slide = new Slide();
    private @Nullable Ask ask;
    private long drawn = Util.getMeasuringTimeMs();
    private final Slider volume = new Slider(), light = new Slider(), size = new Slider();
    private final HandView hand;
    /** The wallpaper that's being looked at before it's used. */
    private String trying = Wallpaper.of(Wallpaper.USUAL);

    SettingsPage(Phone phone) {
        super(phone, App.SETTINGS);
        hand = new HandView(phone);
        way.push(Part.MAIN);
        for (Part part : Part.values()) scrolls.put(part, new Scroll());
    }

    // ---------------------------------------------------------------- getting around

    private Part part() {
        return way.peek();
    }

    private void go(Part to) {
        if (to == part()) return;
        before = part();
        way.push(to);
        scrolls.get(to).at = 0;
        slide.go(true);
        if (to == Part.UPDATE) phone.update.look();
    }

    @Override
    boolean back() {
        if (ask != null) {
            ask.close();
            return true;
        }
        if (way.size() < 2) return false;
        before = way.pop();
        slide.go(false);
        return true;
    }

    @Override
    void start(String how) {
        if (how.equals("wallpaper")) jump(Part.WALLPAPER);
        else if (how.equals("home")) jump(Part.HOME);
        else if (how.equals("battery")) jump(Part.BATTERY);
        else if (how.equals("siri")) jump(Part.SIRI);
        else if (how.equals("messages")) jump(Part.MESSAGES);
        else if (how.equals("body")) jump(Part.BODY);
        else if (how.equals("hand")) jump(Part.HAND);
        else if (how.equals("capture")) jump(Part.CAPTURE);
        else if (how.equals("update") || how.equals("install")) {
            jump(Part.UPDATE);
            // The page may still have been there from the last time.
            phone.update.look();
            if (how.equals("install")) phone.update.install();
        }
    }

    /** Right there, without a way in between. */
    private void jump(Part to) {
        way.clear();
        way.push(Part.MAIN);
        way.push(to);
        slide.stop();
        scrolls.get(to).at = 0;
    }

    @Override
    void opened() {
        phone.photos.refresh();
        for (String own : Wallpaper.OWN) Art.ahead(Wallpaper.file(own));
    }

    @Override
    void closed() {
        phone.settings.keep();
        table.close();
        ask = null;
    }

    @Override
    boolean pale() {
        return super.pale() && part() != Part.TRY;
    }

    @Override
    void slide(float by) {
        if (ask == null) scrolls.get(part()).by(by);
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return ask == null && (volume.has(at) || light.has(at) || size.has(at) || hand.has(at));
    }

    @Override
    void down(Vector2f at) {
        if (volume.has(at)) phone.settings.volume(volume.grab(at, phone.settings.muted() ? 0 : phone.settings.volume()));
        else if (light.has(at)) bright(light.grab(at, phone.look().brightness));
        else if (size.has(at)) large(size.grab(at, HandView.part(phone.look())));
        else hand.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (volume.held()) phone.settings.volume(volume.to(at));
        if (light.held()) bright(light.to(at));
        if (size.held()) large(size.to(at));
        hand.drag(at);
    }

    @Override
    void up(Vector2f at) {
        volume.let();
        light.let();
        size.let();
        hand.let();
        phone.settings.keep();
    }

    private void large(float to) {
        HandView.size(phone.look(), to);
        phone.settings.changed();
    }

    private void bright(float to) {
        phone.look().brightness = to;
        phone.settings.changed();
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        volume.gone();
        light.gone();
        size.gone();
        hand.gone();
        Part now = part(), was = before;
        slide.draw(c, () -> draw(c, was), () -> draw(c, now));
        long time = Util.getMeasuringTimeMs();
        float seconds = Math.min(0.1F, (time - drawn) / 1000F);
        drawn = time;
        if (ask == null) return;
        ask.draw(c, seconds);
        if (ask.gone()) ask = null;
    }

    private void draw(Canvas c, Part part) {
        if (part == Part.TRY) {
            trying(c);
            return;
        }
        c.grouped();
        boolean main = part == Part.MAIN;
        float from = main ? Canvas.LARGE : Canvas.LIST;
        Scroll scroll = scrolls.get(part);
        c.clip(from, Canvas.BOTTOM);
        float start = from + 3 - scroll.at;
        Rows r = new Rows(c, start);
        switch (part) {
            case MAIN -> main(r);
            case CONNECTIONS -> connections(r);
            case BATTERY -> battery(r);
            case DISPLAY -> display(r);
            case HOME -> home(r);
            case WALLPAPER -> wallpaper(r);
            case GALLERY -> gallery(r);
            case PHOTOS -> photos(r);
            case SIRI -> siri(r);
            case BODY -> body(r);
            case HAND -> hand(r);
            case CAPTURE -> capture(r);
            case NOTICES -> notices(r);
            case SOUNDS -> sounds(r);
            case MESSAGES -> messages(r);
            case CAMERA -> camera(r);
            case PRIVACY -> privacy(r);
            case ACCOUNTS -> accounts(r);
            case UPDATE -> update(r);
            case ABOUT -> about(r);
            default -> {
            }
        }
        scroll.fit(r.y - start + 8, Canvas.BOTTOM - from - 3);
        c.clip();
        if (main) c.large(app.title());
        else c.title(part.title(), phone::back);
    }

    private Look look() {
        return phone.look();
    }

    /** Changes something about the look. */
    private Runnable set(Runnable change) {
        return () -> {
            change.run();
            phone.settings.changed();
        };
    }

    private Runnable to(Part part) {
        return () -> go(part);
    }

    private static String onOff(boolean on) {
        return Canvas.say(on ? "on" : "off");
    }

    private void main(Rows r) {
        Look look = look();
        Settings settings = phone.settings;
        MinecraftClient client = MinecraftClient.getInstance();
        Canvas c = r.c;
        // Whose phone it is.
        r.tall(17);
        String name = client.player != null ? client.player.getGameProfile().name() : client.getSession() == null ? "oPhone" : client.getSession().getUsername();
        if (c.lit(c.spot(Rows.LEFT, r.y, Rows.WIDE, 17, () -> phone.open(App.CONTACTS, "me")))) c.box(Rows.LEFT, r.y, Rows.WIDE, 17, Rows.ROUND, Canvas.GRAY);
        phone.contacts.faces.portrait(c, phone.contacts.me(), Rows.LEFT + 3.4F, r.y + 3, 11);
        c.bold(c.boldFit(name, 0.54F, 40), Rows.LEFT + 17.4F, r.y + 4.2F, 0.54F, Canvas.INK);
        c.text(Canvas.say("my_contact"), Rows.LEFT + 17.4F, r.y + 9.8F, 0.34F, Canvas.SOFT);
        c.mark(Canvas.Mark.NEXT, Rows.RIGHT - 5.8F, r.y + 6.5F, 4, Canvas.FAINT);
        r.end();
        if (phone.update.release() != null) r.card(1).waits(Canvas.say(phone.update.state() == Updater.State.READY ? "update.restart" : "update.available"), phone.update.waiting(), this::newer).end();

        r.card(4).toggle(Canvas.Mark.AIRPLANE, 0xFFFF9500, Control.AIRPLANE.title(), look.airplane, set(() -> look.airplane = !look.airplane))
            .more(Canvas.Mark.WIFI, 0xFF0A84FF, Control.WIFI.title(), onOff(look.wifi && !look.airplane), to(Part.CONNECTIONS))
            .more(Canvas.Mark.BLUETOOTH, 0xFF0A84FF, Control.BLUETOOTH.title(), onOff(look.bluetooth), to(Part.CONNECTIONS))
            .more(Canvas.Mark.BATTERY, 0xFF34C759, Part.BATTERY.title(), Math.round(look.charge) + "%", to(Part.BATTERY)).end();
        r.card(8).more(Canvas.Mark.CONTRAST_AA, 0xFF0A84FF, Part.DISPLAY.title(), "", to(Part.DISPLAY))
            .more(Canvas.Mark.APPS, 0xFF5856D6, Part.HOME.title(), "", to(Part.HOME))
            .more(Canvas.Mark.IMAGE, 0xFF32ADE6, Part.WALLPAPER.title(), "", to(Part.WALLPAPER))
            .more(Canvas.Mark.PHONE, 0xFF000000 | Canvas.mix(look.body.color, 0, 0.15F), Part.BODY.title(), look.body.title(), to(Part.BODY))
            .more(Canvas.Mark.CROP, 0xFFFF9500, Part.HAND.title(), "", to(Part.HAND))
            .more(Canvas.Mark.CAMERA, 0xFF5856D6, Part.CAPTURE.title(), "", to(Part.CAPTURE))
            .more(Canvas.Mark.LOCK, 0xFF48484C, Canvas.say("settings.lock"), "", phone::editLock)
            .more(Canvas.Mark.SIRI, 0xFFB04AE8, Part.SIRI.title(), "", to(Part.SIRI)).end();
        r.card(4).more(Canvas.Mark.BELL, 0xFFFF3B30, Part.NOTICES.title(), "", to(Part.NOTICES))
            .more(Canvas.Mark.SOUND, 0xFFFF2D55, Part.SOUNDS.title(), "", to(Part.SOUNDS))
            .toggle(Canvas.Mark.MOON, 0xFF5E5CE6, Canvas.say("quiet"), settings.quiet(), () -> settings.quiet(!settings.quiet()))
            .toggle(Canvas.Mark.THERMOMETER, 0xFFFF9500, Canvas.say("fahrenheit"), settings.fahrenheit(), () -> settings.fahrenheit(!settings.fahrenheit())).end();
        r.card(6).more(Canvas.Mark.CHAT, 0xFF34C759, Part.MESSAGES.title(), "", to(Part.MESSAGES))
            .more(Canvas.Mark.CAMERA, 0xFF8E8E93, Part.CAMERA.title(), "", to(Part.CAMERA))
            .more(Canvas.Mark.SHIELD, 0xFF0A84FF, Part.PRIVACY.title(), "", to(Part.PRIVACY))
            .more(Canvas.Mark.KEY, 0xFF8E8E93, Part.ACCOUNTS.title(), "", to(Part.ACCOUNTS))
            .more(Canvas.Mark.GEAR, 0xFF8E8E93, Part.UPDATE.title(), "", to(Part.UPDATE))
            .more(Canvas.Mark.INFO, 0xFF8E8E93, Part.ABOUT.title(), "", to(Part.ABOUT)).end();
    }

    private void connections(Rows r) {
        Look look = look();
        r.card(3).toggle(null, 0, Control.WIFI.title(), look.wifi, set(() -> look.wifi = !look.wifi))
            .toggle(null, 0, Control.CELLULAR.title(), look.cellular, set(() -> look.cellular = !look.cellular))
            .toggle(null, 0, Control.BLUETOOTH.title(), look.bluetooth, set(() -> look.bluetooth = !look.bluetooth)).end();
        r.gap(-4).foot(Canvas.say("connections_info"));
    }

    private void battery(Rows r) {
        Look look = look();
        Canvas c = r.c;
        r.tall(24);
        int color = look.charge <= 20 ? Canvas.RED : look.saver ? Canvas.YELLOW : Canvas.GREEN;
        c.bold(Math.round(look.charge) + "%", Rows.LEFT + 4, r.y + 4, 1.1F, Canvas.INK);
        String left = length(Math.round(look.charge / (look.saver ? Battery.OUT / 2 : Battery.OUT) / 60_000));
        c.text(left, Rows.LEFT + 4, r.y + 15.4F, 0.36F, Canvas.SOFT);
        float x = Rows.RIGHT - 29, wide = 22, high = 11;
        c.box(x, r.y + 6.5F, wide, high, 3.4F, Canvas.GRAY);
        c.part(x, r.y + 6.5F, wide, high, 3.4F, x, r.y, x + wide * look.charge / 100, r.y + 24, color);
        c.box(x + wide + 0.7F, r.y + 10.2F, 1.5F, 3.6F, 0.75F, Canvas.GRAY);
        r.end();
        r.card(2).toggle(null, 0, Canvas.say("battery_percent"), look.percent, set(() -> look.percent = !look.percent))
            .toggle(null, 0, Control.LOW_POWER.title(), look.saver, set(() -> look.saver = !look.saver)).end();
        r.gap(-4).foot(Canvas.say("battery_info"));
    }

    private static String length(int minutes) {
        return minutes < 60 ? Canvas.say("minutes_left", minutes) : Canvas.say("hours_left", minutes / 60, minutes % 60);
    }

    // ---------------------------------------------------------------- how it looks

    private void display(Rows r) {
        Look look = look();
        Canvas c = r.c;
        r.tall(56);
        for (int i = 0; i < 2; i++) {
            boolean dark = i == 1, on = look.dark == dark;
            float middle = Canvas.MIDDLE + (i * 2 - 1) * 15, y = r.y + 4, wide = 18, high = 39;
            c.spot(middle - 14, r.y, 28, 50, () -> phone.dark(dark));
            Canvas.always(dark, () -> {
                Wallpaper.draw(c, phone, Wallpaper.now(phone), middle - wide / 2, y, wide, high, 3.4F, Canvas.WHITE);
                c.boldCentered(Canvas.TIME.format(LocalDateTime.now()), middle, y + 5, 0.5F, Canvas.WHITE);
                c.box(middle - 7.6F, y + 14, 15.2F, 8, 1.8F, Canvas.CARD);
                c.box(middle - 7.6F, y + 23.2F, 15.2F, 8, 1.8F, Canvas.CARD);
                for (int j = 0; j < 2; j++) {
                    c.box(middle - 6.4F, y + 15.6F + j * 9.2F, 7, 1.1F, 0.55F, Canvas.INK);
                    c.box(middle - 6.4F, y + 18F + j * 9.2F, 11, 1.1F, 0.55F, Canvas.GRAY);
                }
            });
            c.rim(middle - wide / 2, y, wide, high, 3.4F, 0.8F);
            c.centered(Canvas.say(dark ? "dark" : "light"), middle, y + high + 2.4F, 0.4F, Canvas.INK);
            c.mark(on ? Canvas.Mark.CHECKED : Canvas.Mark.CIRCLE, middle - 3, y + high + 6.6F, 6, on ? Canvas.BLUE : Canvas.FAINT);
        }
        r.end();
        r.card(1).toggle(null, 0, Canvas.say("automatic"), look.automatic, set(() -> look.automatic = !look.automatic)).end();
        r.head(Control.BRIGHTNESS.title()).card(1).slide(light, look.brightness, Canvas.Mark.SUN, Canvas.Mark.SUN, Canvas.BLUE).end();
        r.card(1).toggle(null, 0, Control.ROTATION.title(), look.upright, set(() -> look.upright = !look.upright)).end();
    }

    private void home(Rows r) {
        Look look = look();
        Canvas c = r.c;
        r.head(Canvas.say("icon_style")).tall(27);
        Look.Icons[] all = Look.Icons.values();
        for (int i = 0; i < all.length; i++) {
            Look.Icons one = all[i];
            float each = Rows.WIDE / all.length, middle = Rows.LEFT + (i + 0.5F) * each, y = r.y + 4;
            c.spot(middle - each / 2, r.y, each, 27, set(() -> look.icons = one));
            if (one == Look.Icons.CLEAR || one == Look.Icons.TINTED) c.frost(Canvas.wall, middle - 6, y - 0.5F, 12, 12, 3, Canvas.WHITE);
            c.dressed(App.WEATHER, one, look.tint, middle - 5.5F, y, 11);
            if (one == look.icons) c.box(middle - 6.8F, y + 13.4F, 13.6F, 5.4F, 2.7F, Canvas.BLUE);
            c.boldCentered(one.title(), middle, y + 14.9F, 0.33F, one == look.icons ? Canvas.WHITE : Canvas.SOFT);
        }
        r.end();
        r.card(3).toggle(null, 0, Canvas.say("large_icons"), look.large, set(() -> look.large = !look.large))
            .more(null, 0, Canvas.say("tint_color"), "", () -> {
                phone.home();
                phone.home.customize();
            })
            .toggle(null, 0, Canvas.say("blur_home"), look.blur, set(() -> look.blur = !look.blur)).end();
    }

    private void body(Rows r) {
        Look look = look();
        Look.Body[] all = Look.Body.values();
        Canvas c = r.c;
        // The phone itself, which turns slowly, so its back can be seen too.
        r.tall(58);
        if (!phone.again) {
            float turn = (Util.getMeasuringTimeMs() % 14_000) / 14_000F;
            // Longer on the back than on the front.
            float degrees = 360 * turn + 180 - 26 * MathHelper.sin(turn * MathHelper.TAU);
            table.draw(Math.round(Rows.WIDE * 12), 58 * 12, degrees, 9, 0, 0.86F, look.body.color, look.flashlight, phone.mirror);
        }
        if (table.view() != null) c.image(table.view(), FilterMode.LINEAR, Rows.LEFT, r.y, Rows.WIDE, 58, Rows.ROUND, 0, 1, 1, 0);
        r.end();
        float each = Rows.WIDE / 4, row = 19;
        int rows = (all.length + 3) / 4;
        r.tall(rows * row + 4);
        for (int i = 0; i < all.length; i++) {
            Look.Body one = all[i];
            float middle = Rows.LEFT + (i % 4 + 0.5F) * each, y = r.y + 3 + i / 4 * row;
            boolean lit = c.lit(c.spot(middle - each / 2, y, each, row, set(() -> look.body = one)));
            if (one == look.body || lit) c.disc(middle, y + 6, 6.2F, one == look.body ? Canvas.BLUE : Canvas.GRAY);
            if (one == look.body || lit) c.disc(middle, y + 6, 5.4F, Canvas.CARD);
            int color = 0xFF000000 | one.color;
            // The same shine as on the phone itself.
            c.fade(middle - 4.6F, y + 1.4F, 9.2F, 9.2F, 4.6F, Canvas.mix(color, Canvas.WHITE, 0.45F), color, Canvas.mix(color, Canvas.BLACK, 0.3F), Canvas.mix(color, Canvas.WHITE, 0.15F));
            c.centered(one.title(), middle, y + 13.4F, 0.33F, one == look.body ? Canvas.INK : Canvas.SOFT);
        }
        r.end();
    }

    // ---------------------------------------------------------------- wallpapers

    private void wallpaper(Rows r) {
        Look look = look();
        Canvas c = r.c;
        String now = Wallpaper.now(phone);
        r.tall(76);
        for (int i = 0; i < 2; i++) {
            boolean lock = i == 0;
            float wide = 25, high = 54, middle = Canvas.MIDDLE + (i * 2 - 1) * 15.6F, x = middle - wide / 2, y = r.y + 5;
            Runnable edit = lock ? phone::editLock : () -> {
                phone.home();
                phone.home.customize();
            };
            boolean lit = c.lit(c.spot(x, y, wide, high + 15, edit));
            if (!lock && look.blur) {
                c.frost(Canvas.wall, x, y, wide, high, 4.4F, Canvas.WHITE);
            } else Wallpaper.draw(c, phone, now, x, y, wide, high, 4.4F, Canvas.WHITE);
            if (lock) {
                c.centered(Canvas.DAY.format(LocalDateTime.now()), middle, y + 6.4F, 0.17F, Canvas.WHITE);
                LockScreen.clock(c, LocalDateTime.now(), look.font, middle, y + 9, 0.75F, look.color);
            } else {
                List<App> some = List.of(App.CALENDAR, App.PHOTOS, App.CAMERA, App.CLOCK, App.WEATHER, App.NOTES, App.MAPS, App.STORE, App.CALLS, App.MESSAGES, App.MUSIC, App.SETTINGS);
                for (int j = 0; j < some.size(); j++) c.home(some.get(j), x + 2.2F + j % 4 * 5.4F, j < 8 ? y + 5.5F + j / 4 * 6.6F : y + high - 7, 4.3F);
            }
            c.rim(x, y, wide, high, 4.4F, 0.9F);
            c.box(middle - 11, y + high + 3, 22, 8, 4, lit ? Canvas.GRAY : Canvas.FILL);
            c.boldCentered(Canvas.say("customize"), middle, y + high + 5.6F, 0.38F, Canvas.BLUE);
        }
        r.end();
        r.card(1).act(Canvas.say("add_wallpaper"), Canvas.BLUE, to(Part.GALLERY)).end();
        r.card(1).toggle(null, 0, Canvas.say("blur_home"), look.blur, set(() -> look.blur = !look.blur)).end();
    }

    private void attempt(String what) {
        trying = what;
        go(Part.TRY);
    }

    /** The round buttons at the top, and pictures in groups below them. */
    private void gallery(Rows r) {
        Canvas c = r.c;
        float middle = Canvas.MIDDLE, y = r.y + 1;
        kind(c, Canvas.Mark.PICTURES, 0xFF0A84FF, Canvas.say("app.photos"), middle - 22, y, to(Part.PHOTOS));
        kind(c, Canvas.Mark.CLOUD, 0xFF32ADE6, Canvas.say("app.weather"), middle, y, () -> attempt(Wallpaper.WEATHER));
        kind(c, Canvas.Mark.DOWNLOAD, 0xFF34C759, Canvas.say("import"), middle + 22, y, () -> {
            phone.photos.choose();
            go(Part.PHOTOS);
        });
        r.gap(24);
        List<Path> photos = phone.photos.pictures();
        if (!photos.isEmpty()) {
            r.head(Canvas.say("app.photos"));
            tiles(r, photos.stream().limit(3).map(photo -> photo.getFileName().toString()).toList(), 38, false);
        }
        r.head(Canvas.say("collection"));
        tiles(r, Wallpaper.OWN.stream().map(Wallpaper::of).toList(), 42, true);
        r.head(Canvas.say("colors"));
        List<String> colors = new ArrayList<>();
        for (int i = 0; i < Wallpaper.COLORED; i++) colors.add(Wallpaper.of(i));
        tiles(r, colors, 30, false);
    }

    private static void kind(Canvas c, Canvas.Mark mark, int color, String text, float middle, float y, Runnable action) {
        boolean lit = c.lit(c.spot(middle - 10, y, 20, 21, action));
        c.disc(middle, y + 7, 7, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        c.mark(mark, middle - 3.8F, y + 3.2F, 7.6F, Canvas.WHITE);
        c.centered(c.fit(text, 0.34F, 21), middle, y + 16, 0.34F, Canvas.INK);
    }

    private void tiles(Rows r, List<String> all, float high, boolean named) {
        Canvas c = r.c;
        float gap = 2.4F, wide = (Rows.WIDE - 2 * gap) / 3, row = high + (named ? 7 : 2.4F);
        String now = Wallpaper.now(phone);
        for (int i = 0; i < all.size(); i++) {
            String one = all.get(i);
            float x = Rows.LEFT + i % 3 * (wide + gap), y = r.y + i / 3 * row;
            if (y > Canvas.BOTTOM || y + row < Canvas.LIST) continue;
            boolean lit = c.lit(c.spot(x, y, wide, high, () -> attempt(one)));
            if (one.equals(now)) c.box(x - 0.9F, y - 0.9F, wide + 1.8F, high + 1.8F, 4.6F, Canvas.BLUE);
            Wallpaper.draw(c, phone, one, x, y, wide, high, 3.8F, Canvas.WHITE);
            if (named) c.boldCentered(Canvas.TIME.format(LocalDateTime.now()), x + wide / 2, y + 5, 0.5F, 0xF2FFFFFF);
            c.rim(x, y, wide, high, 3.8F, 0.7F);
            if (lit) c.box(x, y, wide, high, 3.8F, 0x26FFFFFF);
            if (named) c.centered(Wallpaper.title(one), x + wide / 2, y + high + 1.6F, 0.33F, Canvas.SOFT);
        }
        r.gap((all.size() + 2) / 3 * row + 4);
    }

    /** The whole library, to choose one. */
    private void photos(Rows r) {
        Canvas c = r.c;
        List<Path> all = phone.photos.pictures();
        if (all.isEmpty()) c.lines(Canvas.say("no_photos"), 80, 0.5F, Canvas.SOFT);
        float gap = 0.6F, wide = (Canvas.WIDTH - 2 * gap) / 3;
        for (int i = 0; i < all.size(); i++) {
            float x = Canvas.X + i % 3 * (wide + gap), y = r.y - 3 + i / 3 * (wide + gap);
            if (y > Canvas.BOTTOM || y + wide < Canvas.LIST) continue;
            Path photo = all.get(i);
            boolean lit = c.lit(c.spot(x, y, wide, wide, () -> attempt(photo.getFileName().toString())));
            c.rect(x, y, wide, wide, Canvas.CARD);
            Photos.Shown small = phone.photos.small(photo);
            if (small != null) PhotosPage.picture(c, small, x, y, wide, wide, 0);
            if (lit) c.rect(x, y, wide, wide, 0x40FFFFFF);
        }
        r.gap((all.size() + 2) / 3 * (wide + gap));
    }

    /** As large as it's going to be, with the clock on it. */
    private void trying(Canvas c) {
        Look look = look();
        Wallpaper.draw(c, phone, trying, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0x40000000, 0x0D000000, 0x0D000000, 0x66000000);
        c.boldCentered(Canvas.DAY.format(LocalDateTime.now()), Canvas.MIDDLE, 27, 0.44F, look.color);
        LockScreen.clock(c, LocalDateTime.now(), look.font, Canvas.MIDDLE, 34, 2.25F, look.color);
        String title = Wallpaper.title(trying);
        if (!title.isEmpty()) c.label(title, Canvas.MIDDLE, 128, 0.42F);
        glass(c, Canvas.say("cancel"), Canvas.X + 5, 0x66505058, Canvas.WHITE, phone::back);
        glass(c, Canvas.say("set"), Canvas.MIDDLE + 2, 0xF2FFFFFF, Canvas.BLACK, () -> {
            phone.settings.wallpaper(trying);
            // Back to where the choice started.
            before = Part.TRY;
            way.clear();
            way.push(Part.MAIN);
            way.push(Part.WALLPAPER);
            slide.go(false);
        });
    }

    private static void glass(Canvas c, String text, float x, int color, int ink, Runnable action) {
        float wide = Canvas.WIDTH / 2F - 7, y = 137;
        boolean lit = c.lit(c.spot(x, y, wide, 12, action));
        c.glass(x, y, wide, 12, 6, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        c.boldCentered(text, x + wide / 2, y + 4.3F, 0.48F, ink);
    }

    // ---------------------------------------------------------------- the rest

    private void siri(Rows r) {
        Look look = look();
        r.card(2).toggle(null, 0, Canvas.say("siri_listens"), look.siri, set(() -> look.siri = !look.siri))
            .toggle(null, 0, Canvas.say("siri_speaks"), look.speaks, set(() -> look.speaks = !look.speaks)).end();
        phone.siri.settings(r);
    }

    /** Where the phone is in the window while somebody plays, and how large. */
    private void hand(Rows r) {
        Look look = look();
        float high = hand.high(Rows.WIDE);
        hand.draw(r.c, Rows.LEFT, r.y, Rows.WIDE, high);
        r.gap(high + 5);
        r.head(Canvas.say("size")).card(1).slide(size, HandView.part(look), Canvas.Mark.PHONE, Canvas.Mark.PHONE, Canvas.BLUE).end();
        if (look.sideX != 0 || look.sideY != 0 || look.sideSize != 1) r.card(1).act(Canvas.say("reset"), Canvas.BLUE, set(() -> {
            look.sideX = look.sideY = 0;
            look.sideSize = 1;
        })).end();
    }

    private void capture(Rows r) {
        Look look = look();
        r.head(Canvas.say("screenshot")).card(1).toggle(null, 0, Canvas.say("both_buttons"), look.snaps, set(() -> look.snaps = !look.snaps)).end();
    }

    private void notices(Rows r) {
        Look look = look();
        Settings settings = phone.settings;
        boolean discord = phone.has(App.DISCORD);
        r.card(discord ? 3 : 2).toggle(null, 0, Canvas.say("quiet"), settings.quiet(), () -> settings.quiet(!settings.quiet()))
            .toggle(null, 0, Canvas.say("previews"), look.previews, set(() -> look.previews = !look.previews));
        if (discord) r.toggle(null, 0, Canvas.say("discord_notes"), settings.discord(), () -> phone.discord(!settings.discord()));
        r.end();
        r.head(Canvas.say("not_contact")).card(2).toggle(null, 0, Canvas.say("unknown_callers"), look.unknownCalls, set(() -> look.unknownCalls = !look.unknownCalls))
            .toggle(null, 0, Canvas.say("unknown_senders"), look.unknownMessages, set(() -> look.unknownMessages = !look.unknownMessages)).end();
    }

    private void sounds(Rows r) {
        Look look = look();
        Settings settings = phone.settings;
        r.head(Control.VOLUME.title()).card(2).slide(volume, settings.muted() ? 0 : settings.volume(), Canvas.Mark.SPEAKER, Canvas.Mark.SOUND, Canvas.BLUE)
            .toggle(null, 0, Canvas.say("silent"), settings.muted(), () -> settings.muted(!settings.muted())).end();
        r.head(Canvas.say("ringtone")).card(Look.RINGTONES);
        for (int i = 0; i < Look.RINGTONES; i++) {
            int one = i;
            r.check(Canvas.say("ringtone." + i), look.ringtone == i, set(() -> {
                look.ringtone = one;
                Notices.ring(one);
            }));
        }
        r.end();
    }

    private void messages(Rows r) {
        Look look = look();
        r.card(1).toggle(null, 0, Canvas.say("anywhere"), look.anywhere, set(() -> {
            look.anywhere = !look.anywhere;
            look.invited = true;
        })).end();
        r.gap(-4).foot(Canvas.say(look.anywhere && !phone.chats.far.able() ? "not_available" : "anywhere_info")).gap(3);
        if (look.anywhere && phone.chats.far.able()) {
            boolean listed = look.listed && look.toldListed;
            r.card(1).toggle(null, 0, Canvas.say("in_list"), listed, set(() -> {
                look.listed = !listed;
                look.toldListed = true;
            })).end();
            r.gap(-4).foot(Canvas.say("player_list_info")).gap(3);
        }
        r.card(1).toggle(null, 0, Canvas.say("receipts"), look.receipts, set(() -> look.receipts = !look.receipts)).end();
    }

    private void camera(Rows r) {
        Look look = look();
        boolean videos = Boolean.TRUE.equals(look.voiceInVideos), screen = Boolean.TRUE.equals(look.voiceOnScreen);
        r.head(Canvas.say("record_voice")).card(2).toggle(null, 0, Canvas.say("videos"), videos, set(() -> look.voiceInVideos = !videos))
            .toggle(null, 0, Canvas.say("recordings"), screen, set(() -> look.voiceOnScreen = !screen)).end();
    }

    private void privacy(Rows r) {
        Look look = look();
        r.card(1).toggle(Canvas.Mark.EYE, 0xFF34C759, Canvas.say("shown"), look.shown, set(() -> look.shown = !look.shown)).end();
        r.gap(-4).foot(Canvas.say("shown_info"));
        // Only the ones that wanted it at some point, like on an iPhone.
        for (Web.Wish wish : Web.Wish.values()) {
            List<App> who = new ArrayList<>();
            for (App one : App.values()) if (one.site != null && phone.has(one) && phone.settings.allowed(one.site, wish) != null) who.add(one);
            if (who.isEmpty()) continue;
            r.head(Canvas.say(wish == Web.Wish.CAMERA ? "camera" : "microphone")).card(who.size());
            for (App one : who) {
                boolean may = Boolean.TRUE.equals(phone.settings.allowed(one.site, wish));
                r.app(one, may, () -> phone.allow(one.site, wish, !may));
            }
            r.end();
        }
    }

    private void accounts(Rows r) {
        List<App> who = new ArrayList<>();
        List<Site> seen = new ArrayList<>();
        for (App one : App.values()) {
            // The same account, so once is enough.
            if (one.site == null || !one.site.hasAccounts() || !phone.has(one) || seen.contains(one.site.account())) continue;
            seen.add(one.site.account());
            who.add(one);
        }
        r.card(who.size());
        for (App one : who) r.app(one, Canvas.say(phone.settings.linked(one.site) ? "linked" : "link"), () -> phone.account(one));
        r.end();
    }

    // ---------------------------------------------------------------- newer versions

    /** A press on what the phone says about it is already the yes. */
    private void newer() {
        go(Part.UPDATE);
        phone.update.install();
    }

    boolean updating() {
        return part() == Part.UPDATE;
    }

    private void update(Rows r) {
        SoftwareUpdate update = phone.update;
        Updater.State state = update.state();
        Release release = update.release();
        Canvas c = r.c;
        if (release == null) {
            boolean looks = state == Updater.State.LOOKS, fine = state == Updater.State.CURRENT;
            float middle = (Canvas.LIST + Canvas.BOTTOM) / 2;
            if (looks) {
                c.centered(Canvas.say("update.looks"), Canvas.MIDDLE, middle - 2, 0.44F, Canvas.SOFT);
                return;
            }
            c.boldCentered(fine ? "oPhone " + version() : Canvas.say(phone.online() ? "update.unknown" : "no_connection"), Canvas.MIDDLE, middle - 6, fine ? 0.52F : 0.46F, Canvas.INK);
            if (fine) c.centered(Canvas.say("update.current"), Canvas.MIDDLE, middle + 1, 0.42F, Canvas.SOFT);
            else c.link(Canvas.say("retry"), middle + 3, update::again);
            return;
        }
        boolean loads = state == Updater.State.LOADS, ready = state == Updater.State.READY, failed = state == Updater.State.FAILED;
        var notes = new ArrayList<OrderedText>();
        for (String line : release.notes().split("\\R")) if (!line.isBlank()) notes.addAll(c.wrap(line.strip(), 0.38F, Rows.WIDE - 8));
        float text = notes.isEmpty() ? 0 : notes.size() * 4.3F + 3;
        r.tall(18 + text + (loads ? 15 : failed ? 24 : 18));
        c.icon(App.SETTINGS, Rows.LEFT + 4, r.y + 4, 11);
        c.bold(c.boldFit("oPhone " + release.version(), 0.5F, Rows.WIDE - 23), Rows.LEFT + 18.6F, r.y + 5.4F, 0.5F, Canvas.INK);
        c.text("OddSense \u2022 " + size(release.size()), Rows.LEFT + 18.6F, r.y + 10.6F, 0.36F, Canvas.SOFT);
        float y = r.y + 19;
        for (OrderedText line : notes) {
            c.text(line, Rows.LEFT + 4, y, 0.38F, Canvas.INK);
            y += 4.3F;
        }
        if (!notes.isEmpty()) y += 3;
        float left = Rows.LEFT + 4, wide = Rows.WIDE - 8;
        if (loads) {
            float part = Math.clamp(update.part(), 0, 1);
            c.box(left, y + 0.6F, wide, 2.2F, 1.1F, Canvas.GRAY);
            c.box(left, y + 0.6F, Math.max(2.2F, wide * part), 2.2F, 1.1F, Canvas.BLUE);
            c.text(Canvas.say(part < 0.98F ? "update.loads" : "update.installs"), left, y + 5.4F, 0.36F, Canvas.SOFT);
            c.right(Math.round(part * 100) + "%", left + wide, y + 5.4F, 0.36F, Canvas.SOFT);
        } else {
            if (failed) {
                c.text(Canvas.say(phone.online() ? "update.failed" : "no_connection"), left, y, 0.4F, Canvas.INK);
                y += 6;
            }
            String way = update.way();
            c.button(Canvas.say(ready ? "update." + way : failed ? "retry" : "update.now"), left, y, wide, 13, Canvas.BLUE, ready
                ? () -> ask = Ask.sure(Canvas.say("update." + way + "_sure"), Canvas.say("update." + way + "_info"), Canvas.say("update." + way + "_yes"), update::restart) : update::install);
        }
        r.end();
        if (ready) r.gap(-4).foot(Canvas.say("update.ready"));
    }

    private static String size(long bytes) {
        return bytes < 1_000_000 ? Math.max(1, bytes / 1000) + " KB" : String.format(Locale.ROOT, "%.1f MB", bytes / 1e6);
    }

    private void about(Rows r) {
        int apps = 0;
        for (App one : App.values()) if (phone.has(one)) apps++;
        MinecraftClient client = MinecraftClient.getInstance();
        r.card(3).fact(Canvas.say("name"), client.player == null ? "oPhone" : client.player.getGameProfile().name()).fact(Canvas.say("version"), version()).fact(Canvas.say("model"), "oPhone 17 Pro").end();
        r.card(4).fact(Canvas.say("songs"), String.valueOf(phone.music.songs().size())).fact(Canvas.say("app.photos"), String.valueOf(phone.photos.pictures().size()))
            .fact(Canvas.say("videos"), String.valueOf(phone.photos.all().size() - phone.photos.pictures().size())).fact(Canvas.say("apps"), String.valueOf(apps)).end();
    }

    private static @Nullable String found;

    static String version() {
        if (found == null) found = FabricLoader.getInstance().getModContainer(OPhone.ID).map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");
        return found;
    }
}
