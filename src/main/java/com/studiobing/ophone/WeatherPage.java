package com.studiobing.ophone;

import net.minecraft.util.Util;
import net.minecraft.world.biome.Biome;
import org.joml.Vector2f;

import java.util.List;
import java.util.Random;

/** The weather in front of a sky that looks like the one outside. */
final class WeatherPage extends Page {
    private static final float SIDE = Canvas.X + 3, HEAD = 52, GAP = 3, STEP = 11.5F, SUN_STEP = 16, ROW = 11.5F;
    private static float WIDE, TILE;
    /** How many tiles are next to each other. */
    private static int TILES;

    static {
        Canvas.fit(() -> {
            WIDE = Canvas.WIDTH - 6;
            // There are six of them.
            TILES = Canvas.WIDTH > 200 ? 6 : 2;
            TILE = (WIDE + GAP) / TILES - GAP;
        });
    }

    private static final int SOFT = 0x99FFFFFF, WET = 0xFFA6E2FF;

    /** The hours go sideways. */
    private final Scroll along = new Scroll();
    private float hoursAt;
    private boolean sideways, decided;
    private final Vector2f start = new Vector2f(), last = new Vector2f();

    WeatherPage(Phone phone) {
        super(phone, App.WEATHER);
    }

    @Override
    void opened() {
        scroll.at = along.at = 0;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return at.y >= hoursAt && at.y < hoursAt + 38 && at.y > Canvas.TOP;
    }

    @Override
    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        decided = false;
    }

    @Override
    void drag(Vector2f at) {
        if (!decided && at.distance(start) > 1.5F) {
            decided = true;
            sideways = Math.abs(at.x - start.x) >= Math.abs(at.y - start.y);
        }
        if (decided) (sideways ? along : scroll).by(sideways ? last.x - at.x : last.y - at.y);
        last.set(at);
    }

    @Override
    void across(Vector2f at, double right) {
        if (touches(at)) along.by((float) right * 14);
    }

    // ---------------------------------------------------------------- the page

    private String warm(double degrees) {
        return phone.degrees(degrees);
    }

    @Override
    boolean night() {
        return true;
    }

    @Override
    boolean back(Canvas c) {
        Weather w = phone.weather.now();
        sky(c, w, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0);
        moving(c, w);
        return true;
    }

    @Override
    void draw(Canvas c) {
        Weather w = phone.weather.now();
        if (!backed) back(c);
        boolean outside = !w.hours.isEmpty();
        float length = HEAD + (outside ? 38 + GAP + 10 + Weather.DAYS * ROW + 2 + GAP + 6 / TILES * (TILE + GAP) : TILE + GAP) + Pose.HOME + 4;
        scroll.fit(length, Canvas.BOTTOM - Canvas.TOP);
        c.clip(Canvas.TOP, Canvas.BOTTOM);
        float y = Canvas.TOP + 5 - scroll.at;
        // Apple's title goes away under the first card.
        int fade = Math.clamp(Math.round(255 * (1 - scroll.at / 34)), 0, 255);
        if (fade > 8) head(c, w, y, fade << 24 | 0xFFFFFF);
        y += HEAD;
        int glass = glass(w);
        hoursAt = -1000;
        if (outside) {
            hoursAt = y;
            hours(c, w, y, glass);
            y += 38 + GAP;
            days(c, w, y, glass);
            y += 12 + Weather.DAYS * ROW + GAP;
        }
        for (int i = 0; i < (outside ? 6 : 2); i++) {
            float x = SIDE + i % TILES * (TILE + GAP), at = y + i / TILES * (TILE + GAP);
            switch (i) {
                case 0 -> feels(c, w, x, at, glass);
                case 1 -> water(c, w, x, at, glass);
                case 2 -> sun(c, w, x, at, glass);
                case 3 -> moon(c, w, x, at, glass);
                case 4 -> burns(c, w, x, at, glass);
                default -> next(c, w, x, at, glass);
            }
        }
        c.clip();
    }

    private void head(Canvas c, Weather w, float y, int color) {
        c.centered(c.fit(w.title, 0.72F, Canvas.WIDTH - 8), Canvas.MIDDLE, y, 0.72F, color);
        String warm = warm(w.warm);
        // The sign for degrees doesn't count, or the number wouldn't be in the middle.
        float size = 2.5F, wide = Letters.LIGHT.width(warm.replace("°", "")) * size;
        c.text(Letters.LIGHT.of(warm), Canvas.MIDDLE - wide / 2, y + 9, size, color);
        c.centered(w.how, Canvas.MIDDLE, y + 31, 0.5F, color);
        if (!w.days.isEmpty()) c.centered(Canvas.say("high_low", warm(w.high), warm(w.low)), Canvas.MIDDLE, y + 38, 0.5F, color);
    }

    private static void heading(Canvas c, Canvas.Mark mark, String key, float x, float y) {
        c.mark(mark, x + 2.5F, y + 2.4F, 4.2F, SOFT);
        c.bold(Canvas.say(key), x + 8, y + 3.4F, 0.32F, SOFT);
    }

    private void hours(Canvas c, Weather w, float y, int glass) {
        c.box(SIDE, y, WIDE, 38, 5, glass);
        heading(c, Canvas.Mark.CLOCK, "hourly", SIDE, y);
        c.rect(SIDE + 3, y + 8.6F, WIDE - 6, 0.25F, 0x33FFFFFF);
        // The sun's own times are in between.
        int count = w.hours.size() + 2;
        along.fit(count * STEP + 2 * (SUN_STEP - STEP) + 2, WIDE);
        float x = SIDE + 1 - along.at;
        c.sides(SIDE + 0.5F, SIDE + WIDE - 0.5F);
        for (int i = 0; i < w.hours.size(); i++) {
            Weather.Hour hour = w.hours.get(i);
            column(c, x, y, i == 0 ? Canvas.say("now_title") : clock(hour.time(), false), hour.sky(), hour.chance(), warm(hour.warm()));
            x += STEP;
            for (int edge : new int[]{Weather.SUNRISE, Weather.SUNSET}) {
                long in = Math.floorMod(edge - hour.time(), (long) Weather.DAY);
                if (in >= Weather.HOUR || i == 0 && Math.floorMod(w.time - hour.time(), (long) Weather.DAY) > in) continue;
                boolean up = edge == Weather.SUNRISE;
                column(c, x + (SUN_STEP - STEP) / 2, y, clock(edge, true), up ? Canvas.Sky.SUNRISE : Canvas.Sky.SUNSET, 0, Canvas.say(up ? "sunrise" : "sunset"));
                x += SUN_STEP;
            }
        }
        c.sides(Canvas.X, Canvas.RIGHT);
    }

    private static void column(Canvas c, float x, float y, String when, Canvas.Sky sky, int chance, String below) {
        float middle = x + STEP / 2;
        if (middle < SIDE - STEP || middle > SIDE + WIDE + STEP) return;
        c.boldCentered(when, middle, y + 11.5F, 0.36F, Canvas.WHITE);
        c.sky(sky, middle - 4.5F, y + (chance > 0 ? 15 : 16.2F), 9);
        if (chance > 0) c.boldCentered(chance + "%", middle, y + 24.7F, 0.28F, WET);
        c.boldCentered(below, middle, y + 30, below.length() > 5 ? 0.33F : 0.46F, Canvas.WHITE);
    }

    private void days(Canvas c, Weather w, float y, int glass) {
        c.box(SIDE, y, WIDE, 12 + Weather.DAYS * ROW, 5, glass);
        heading(c, Canvas.Mark.CALENDAR, "ten_days", SIDE, y);
        double least = 99, most = -99;
        for (Weather.Day day : w.days) {
            least = Math.min(least, day.low());
            most = Math.max(most, day.high());
        }
        double all = Math.max(1, most - least);
        float at = y + 10, from = SIDE + 37, wide = WIDE - 51;
        for (int i = 0; i < w.days.size(); i++) {
            Weather.Day day = w.days.get(i);
            c.rect(SIDE + 3, at - 0.6F, WIDE - 6, 0.25F, 0x33FFFFFF);
            c.bold(i == 0 ? Canvas.say("today") : Canvas.say("day", day.number()), SIDE + 3, at + 3.7F, 0.43F, Canvas.WHITE);
            c.sky(day.sky(), SIDE + 18.5F, at + (day.chance() > 0 ? 0.2F : 1.4F), 8);
            if (day.chance() > 0) c.boldCentered(day.chance() + "%", SIDE + 22.5F, at + 8, 0.25F, WET);
            float low = from + wide * (float) ((day.low() - least) / all), high = from + wide * (float) ((day.high() - least) / all);
            c.boldRight(warm(day.low()), from - 1.5F, at + 3.7F, 0.43F, SOFT);
            c.box(from, at + 4.4F, wide, 1.6F, 0.8F, 0x40000000);
            c.across(low, at + 4.4F, Math.max(1.6F, high - low), 1.6F, 0.8F, heat(day.low()), heat(day.high()));
            if (i == 0) {
                float now = Within.of(from + wide * (float) ((w.warm - least) / all), low + 0.8F, Math.max(low + 0.8F, high - 0.8F));
                c.disc(now, at + 5.2F, 1.3F, Canvas.mix(glass | 0xFF000000, 0xFF000000, 0.2F));
                c.disc(now, at + 5.2F, 0.85F, Canvas.WHITE);
            }
            c.boldRight(warm(day.high()), SIDE + WIDE - 2.5F, at + 3.7F, 0.43F, Canvas.WHITE);
            at += ROW;
        }
    }

    /** The same on a widget, with as many days as there's room for. */
    static void days(Canvas c, Phone phone, Weather w, float x, float y, float wide, float high) {
        double least = Double.MAX_VALUE, most = -Double.MAX_VALUE;
        for (Weather.Day day : w.days) {
            least = Math.min(least, day.low());
            most = Math.max(most, day.high());
        }
        double all = Math.max(1, most - least);
        float each = 6.2F, from = x + 27, room = wide - 36;
        for (int i = 0; i < Math.min((int) (high / each), w.days.size()); i++) {
            Weather.Day day = w.days.get(i);
            float at = y + i * each, low = from + room * (float) ((day.low() - least) / all), end = from + room * (float) ((day.high() - least) / all);
            c.rect(x, at - 0.3F, wide, 0.2F, 0x33FFFFFF);
            c.bold(i == 0 ? Canvas.say("today") : Canvas.say("day", day.number()), x, at + 1.7F, 0.34F, Canvas.WHITE);
            c.sky(day.sky(), x + 12, at + 0.3F, 5.2F);
            c.boldRight(phone.degrees(day.low()), from - 1.4F, at + 1.7F, 0.34F, SOFT);
            c.box(from, at + 2.4F, room, 1.2F, 0.6F, 0x40000000);
            c.across(low, at + 2.4F, Math.max(1.2F, end - low), 1.2F, 0.6F, heat(day.low()), heat(day.high()));
            c.boldRight(phone.degrees(day.high()), x + wide, at + 1.7F, 0.34F, Canvas.WHITE);
        }
    }

    private static final int[] HEAT = {0xFF4F7BFF, 0xFF5AC8FA, 0xFF7BE0B0, 0xFFC5E063, 0xFFFFD84A, 0xFFFF9F2E, 0xFFFF5A36};

    private static int heat(double degrees) {
        double at = Within.of((degrees + 12) / 52 * (HEAT.length - 1), 0, HEAT.length - 1.001);
        return Canvas.mix(HEAT[(int) at], HEAT[(int) at + 1], (float) (at - (int) at));
    }

    // ---------------------------------------------------------------- the small cards

    private static void tile(Canvas c, float x, float y, int glass, Canvas.Mark mark, String key) {
        c.box(x, y, TILE, TILE, 5, glass);
        heading(c, mark, key, x, y);
    }

    private static void value(Canvas c, String text, float x, float y) {
        c.text(text, x + 3, y + 10, 0.85F, Canvas.WHITE);
    }

    private static void under(Canvas c, String text, float x, float y) {
        List<net.minecraft.text.OrderedText> lines = Letters.REGULAR.wrap(text, (TILE - 5) / 0.36F);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x + 3, y + TILE - 5.5F - (lines.size() - 1 - i) * 4, 0.36F, Canvas.WHITE);
    }

    private void feels(Canvas c, Weather w, float x, float y, int glass) {
        tile(c, x, y, glass, Canvas.Mark.THERMOMETER, "feels_like");
        value(c, warm(w.feels), x, y);
        under(c, Canvas.say("actual", warm(w.warm)), x, y);
    }

    private void water(Canvas c, Weather w, float x, float y, int glass) {
        tile(c, x, y, glass, Canvas.Mark.DROP, "humidity");
        value(c, w.humidity + "%", x, y);
        c.box(x + 3, y + TILE - 6, TILE - 6, 1.6F, 0.8F, 0x40000000);
        c.across(x + 3, y + TILE - 6, Math.max(1.6F, (TILE - 6) * w.humidity / 100), 1.6F, 0.8F, 0xFF3FA2FF, 0xFF7FE3FF);
    }

    private static void sun(Canvas c, Weather w, float x, float y, int glass) {
        long day = Math.floorMod(w.time, (long) Weather.DAY);
        boolean night = day >= Weather.SUNSET && day < Weather.SUNRISE;
        tile(c, x, y, glass, Canvas.Mark.SUN, night ? "sunrise_title" : "sunset_title");
        c.text(clock(night ? Weather.SUNRISE : Weather.SUNSET, true), x + 3, y + 10, 0.62F, Canvas.WHITE);
        // Where the sun is on its way over the horizon.
        float left = x + 3, wide = TILE - 6, middle = y + 20.4F, high = 3.7F;
        float[] before = null;
        for (int i = 0; i <= 28; i++) {
            float px = left + wide * i / 28, py = middle - (float) Weather.height(Math.round(day - 12.0 * Weather.HOUR + 24.0 * Weather.HOUR * i / 28)) * high;
            if (before != null) c.line(before[0], before[1], px, py, 0.55F, Canvas.mix(glass | 0xFF000000, Canvas.WHITE, py < middle ? 0.62F : 0.28F));
            before = new float[]{px, py};
        }
        c.rect(left, middle - 0.12F, wide, 0.25F, 0x66FFFFFF);
        float at = middle - (float) Weather.height(day) * high;
        c.art(Art.GLOW, left + wide / 2 - 4, at - 4, 8, 8, 0, night ? 0x40FFFFFF : 0xB0FFF2C0);
        c.disc(left + wide / 2, at, 1.15F, night ? 0xFFB9C3DC : Canvas.WHITE);
        c.text(Canvas.say(night ? "sunset_at" : "sunrise_at", clock(night ? Weather.SUNSET : Weather.SUNRISE, true)), x + 3, y + TILE - 4.6F, 0.31F, Canvas.WHITE);
    }

    private static void moon(Canvas c, Weather w, float x, float y, int glass) {
        tile(c, x, y, glass, Canvas.Mark.MOON, "moon_title");
        int phase = w.moon();
        c.moon(x + TILE / 2, y + 16.6F, 6.6F, phase);
        c.centered(Canvas.say("moon_" + phase), x + TILE / 2, y + TILE - 5.4F, 0.36F, Canvas.WHITE);
    }

    private static void burns(Canvas c, Weather w, float x, float y, int glass) {
        tile(c, x, y, glass, Canvas.Mark.SUN, "uv_index");
        value(c, String.valueOf(w.burns), x, y);
        c.text(Canvas.say(w.burns < 3 ? "low" : w.burns < 6 ? "moderate" : w.burns < 8 ? "high" : "very_high"), x + 3, y + 18, 0.46F, Canvas.WHITE);
        float left = x + 3, wide = TILE - 6, at = y + TILE - 6;
        c.across(left, at, wide * 0.4F, 1.6F, 0.8F, 0xFF5BD65B, 0xFFFFD84A);
        c.across(left + wide * 0.62F, at, wide * 0.38F, 1.6F, 0.8F, 0xFFFF5A4A, 0xFFB05CFF);
        c.across(left + wide * 0.34F, at, wide * 0.33F, 1.6F, 0, 0xFFF8D64B, 0xFFFF6348);
        float dot = left + 0.8F + (wide - 1.6F) * Math.min(1, w.burns / 11F);
        c.disc(dot, at + 0.8F, 1.35F, Canvas.mix(glass | 0xFF000000, 0xFF000000, 0.2F));
        c.disc(dot, at + 0.8F, 0.9F, Canvas.WHITE);
    }

    /** When rain comes or goes, or how likely it is. */
    private static void next(Canvas c, Weather w, float x, float y, int glass) {
        boolean dry = w.falls == Biome.Precipitation.NONE, snow = w.falls == Biome.Precipitation.SNOW;
        tile(c, x, y, glass, Canvas.Mark.UMBRELLA, dry ? "clouds_title" : snow ? "snow_title" : "rain_title");
        long in = w.change - w.time;
        if (w.change >= 0) {
            boolean far = in > (long) Weather.DAYS * Weather.DAY;
            c.text(far ? Canvas.say(w.raining ? "nonstop" : "none") : in < Weather.DAY ? Canvas.say("hours", Math.max(1, Math.round(in / (float) Weather.HOUR))) : Canvas.say("days", Math.round(in / (float) Weather.DAY)), x + 3, y + 10, 0.72F, Canvas.WHITE);
            if (!far) under(c, Canvas.say(w.raining ? "until_clear" : dry ? "until_clouds" : snow ? "until_snow" : "until_rain"), x, y);
            return;
        }
        int most = 0;
        for (Weather.Hour hour : w.hours) most = Math.max(most, hour.chance());
        value(c, (w.raining && !dry ? 100 : most) + "%", x, y);
        under(c, Canvas.say(w.raining && !dry ? "now_title" : "next_day"), x, y);
    }

    /** A time in the world, as on a clock. */
    static String clock(long time, boolean minutes) {
        long day = Math.floorMod(time + 6 * Weather.HOUR, (long) Weather.DAY);
        int hour = (int) (day / Weather.HOUR), minute = (int) (day % Weather.HOUR * 60 / Weather.HOUR);
        boolean half = Canvas.HALVES;
        String text = String.valueOf(half ? (hour + 11) % 12 + 1 : hour);
        if (minutes) text += (minute < 10 ? ":0" : ":") + minute;
        return half ? text + (minutes ? " " : "") + (hour < 12 ? "AM" : "PM") : minutes ? text : hour < 10 ? "0" + text : text;
    }

    // ---------------------------------------------------------------- the sky

    /** From top to bottom, for each time of the day. */
    private static final int[] NIGHT = {0xFF050A1F, 0xFF131D42, 0xFF2B3866}, DAY = {0xFF1B63C4, 0xFF4390DF, 0xFF8AC4F2}, EDGE = {0xFF28366F, 0xFF8A5C8F, 0xFFF0A070};
    private static final int[] RAIN = {0xFF39424F, 0xFF566273, 0xFF7B8899}, NETHER = {0xFF1D0506, 0xFF5B1410, 0xFFB5401C}, END = {0xFF08060F, 0xFF1C1430, 0xFF3A2C58};

    static int[] colors(Weather w) {
        if (w.place == Weather.Place.NETHER) return NETHER;
        if (w.place == Weather.Place.END) return END;
        double height = Weather.height(w.time);
        int[] colors = new int[3];
        for (int i = 0; i < 3; i++) {
            int color = height > 0 ? Canvas.mix(EDGE[i], DAY[i], (float) Math.min(1, height / 0.35)) : Canvas.mix(EDGE[i], NIGHT[i], (float) Math.min(1, -height / 0.3));
            // As dark as the night, and gray.
            int gray = Canvas.mix(RAIN[i], 0xFF0A0E16, (float) (0.72 * Math.clamp(0.5 - height * 1.6, 0, 1)));
            colors[i] = Canvas.mix(Canvas.mix(color, gray, w.rain * 0.92F), 0xFF10131A, w.thunder * 0.35F);
        }
        return colors;
    }

    /** What the cards are made of. */
    private static int glass(Weather w) {
        int[] colors = colors(w);
        return 0x8C000000 | Canvas.mix(colors[0], colors[1], 0.5F) & 0xFFFFFF;
    }

    static void sky(Canvas c, Weather w, float x, float y, float width, float height, float radius) {
        c.fade(x, y, width, height, radius, colors(w));
    }

    /** Everything that moves in it. */
    private static void moving(Canvas c, Weather w) {
        double now = Util.getMeasuringTimeMs() / 1000.0;
        if (w.place != Weather.Place.SKY) {
            embers(c, now, w.place == Weather.Place.NETHER);
            return;
        }
        float height = (float) Weather.height(w.time), clear = 1 - w.rain;
        int dark = Math.round(255 * Math.clamp(-height * 4, 0, 1) * clear);
        if (dark > 4) stars(c, now, dark);
        if (height > -0.1F && clear > 0.02F) {
            float strong = Math.clamp(height * 5 + 0.5F, 0, 1) * clear, up = 26 - height * 16;
            int color = Canvas.mix(0xFFFFB46A, 0xFFFFF6D8, Math.clamp(height * 3, 0, 1)) & 0xFFFFFF;
            c.art(Art.GLOW, 60 - 46, up - 46, 92, 92, 0, Math.round(150 * strong) << 24 | color);
            c.art(Art.GLOW, 60 - 17, up - 17, 34, 34, 0, Math.round(255 * strong) << 24 | color);
        }
        // Clouds go slowly from left to right, and there are more when it rains.
        Random random = new Random(11);
        int count = w.rain > 0.05F ? 9 : 4, light = Canvas.mix(0xFF27304A, 0xFFFFFFFF, Math.clamp(height * 3 + 0.45F, 0, 1));
        light = Canvas.mix(light, Canvas.mix(light, 0xFF4A5566, 0.75F), w.rain);
        for (int i = 0; i < count; i++) {
            float size = 34 + random.nextFloat() * 26, high = 10 + random.nextFloat() * (count > 4 ? 40 : 62), speed = 0.5F + random.nextFloat() * 0.8F, first = random.nextFloat() * 130;
            float at = (float) ((first + now * speed) % (Canvas.WIDTH + size + 20)) - size - 10 + Canvas.X, strong = i < 4 ? 0.3F + 0.45F * w.rain : 0.75F * w.rain;
            c.art(Art.CLOUD, at, high, size, size * 0.62F, 0, Math.round(255 * strong) << 24 | light & 0xFFFFFF);
        }
        if (w.rain > 0.02F && w.falls != Biome.Precipitation.NONE) falling(c, now, w.rain, w.falls == Biome.Precipitation.SNOW);
        if (w.thunder > 0.5F) {
            // Two short flashes every few seconds.
            double in = now % 7.3;
            float flash = in < 0.09 ? 0.4F : in > 0.17 && in < 0.4 ? (float) (0.4 - in) * 1.6F : 0;
            if (flash > 0) c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(255 * flash) << 24 | 0xDDE6FF);
        }
    }

    private static void stars(Canvas c, double now, int strong) {
        Random random = new Random(5);
        for (int i = 0; i < 46; i++) {
            float x = Canvas.X + random.nextFloat() * Canvas.WIDTH, y = Canvas.Y + random.nextFloat() * random.nextFloat() * 130, size = 0.14F + random.nextFloat() * 0.2F;
            double blink = 0.65 + 0.35 * Math.sin(now * (0.6 + random.nextDouble()) + i);
            c.disc(x, y, size, (int) Math.round(strong * blink) << 24 | 0xF2F5FF);
        }
    }

    private static void falling(Canvas c, double now, float strong, boolean snow) {
        Random random = new Random(3);
        int count = Math.round((snow ? 60 : 54) * strong);
        for (int i = 0; i < count; i++) {
            float x = random.nextFloat() * (Canvas.WIDTH + 24), near = random.nextFloat(), first = random.nextFloat();
            if (snow) {
                float down = (float) ((first + now * (0.05 + near * 0.06)) % 1), sway = (float) Math.sin(now * 0.8 + i) * 2.5F;
                c.disc(Canvas.X + x % Canvas.WIDTH + sway, Canvas.Y - 2 + down * (Canvas.HEIGHT + 4), 0.3F + near * 0.45F, Math.round(120 + near * 110) << 24 | 0xFFFFFF);
            } else {
                float down = (float) ((first + now * (1.1 + near * 0.6)) % 1), long1 = 4 + near * 6, at = Canvas.Y - 12 + down * (Canvas.HEIGHT + 24);
                c.line(Canvas.X + x - down * 16, at, Canvas.X + x - down * 16 - long1 * 0.1F, at + long1, 0.16F + near * 0.12F, Math.round(50 + near * 70) << 24 | 0xDCE9FF);
            }
        }
    }

    private static void embers(Canvas c, double now, boolean hot) {
        Random random = new Random(9);
        for (int i = 0; i < 34; i++) {
            float x = Canvas.X + random.nextFloat() * Canvas.WIDTH, near = random.nextFloat(), up = (float) ((random.nextFloat() + now * (0.02 + near * 0.04)) % 1);
            float sway = (float) Math.sin(now * 0.7 + i * 2) * 2, glow = (float) Math.sin(Math.PI * up);
            c.disc(x + sway, Canvas.BOTTOM - up * Canvas.HEIGHT, 0.25F + near * 0.4F, Math.round(190 * glow) << 24 | (hot ? 0xFFA04A : 0xC9A6FF));
        }
    }
}
