package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Draws what's below the clock of the lock screen, all in the one color that the player chose for it. */
final class LockWidgets {
    /** How wide the place of a small one is. */
    static final float SPOT = 15;

    private LockWidgets() {
    }

    /** @param middle of it, and {@code color} the one the player chose for the clock */
    static void draw(Canvas c, Phone phone, LockWidget what, float middle, float y, int color) {
        var player = MinecraftClient.getInstance().player;
        int faint = color & 0xFFFFFF | (color >>> 24) / 4 << 24;
        switch (what) {
            case WEATHER -> {
                Weather w = phone.weather.now();
                gauge(c, middle, y, w.high == w.low ? 0.5F : (float) ((w.warm - w.low) / (w.high - w.low)), color, faint);
                c.boldCentered(phone.degrees(w.warm), middle + 0.3F, y + 3.6F, 0.38F, color);
            }
            case BATTERY -> {
                gauge(c, middle, y, phone.look().charge / 100, color, faint);
                c.boldCentered(String.valueOf(Math.round(phone.look().charge)), middle, y + 3.6F, 0.38F, color);
            }
            case RINGS -> Rings.plain(c, middle, y + 4.6F, 4.8F, phone.fitness.rings(), color);
            case STEPS -> number(c, Canvas.Mark.STEPS, short0(phone.fitness.steps()), middle, y, color);
            case CALENDAR -> {
                LocalDateTime now = LocalDateTime.now();
                c.boldCentered(now.format(java.time.format.DateTimeFormatter.ofPattern("EEE")).toUpperCase(java.util.Locale.getDefault()), middle, y + 0.6F, 0.25F, color);
                c.boldCentered(String.valueOf(now.getDayOfMonth()), middle, y + 3.4F, 0.66F, color);
            }
            case COMPASS -> number(c, Canvas.Mark.ARROW, player == null ? "-" : heading(player.getYaw()), middle, y, color);
            case HEIGHT -> number(c, Canvas.Mark.UP, player == null ? "-" : String.valueOf(player.getBlockY()), middle, y, color);
            case DAYS -> number(c, Canvas.Mark.SUN, player == null ? "-" : short0((int) (player.getEntityWorld().getTimeOfDay() / 24000)), middle, y, color);
            case SUN -> {
                // What comes next of the two, and when, in the time that the game's own clock shows.
                int now = player == null ? 0 : (int) Math.floorMod(player.getEntityWorld().getTimeOfDay(), 24_000L);
                boolean night = now >= Weather.SUNSET && now < Weather.SUNRISE;
                c.mark(Canvas.Mark.SUN, middle - 3.4F, y + 0.2F, 4.4F, color);
                c.mark(night ? Canvas.Mark.UP : Canvas.Mark.DOWN, middle + 0.9F, y + 1, 2.8F, color);
                c.boldCentered(WeatherPage.clock(night ? Weather.SUNRISE : Weather.SUNSET, true).replaceAll("[^0-9:]", ""), middle, y + 6, 0.38F, color);
            }
            case ALARM -> {
                Clock.Alarm next = phone.clock.soonest();
                number(c, Canvas.Mark.ALARM, next == null ? "-" : java.time.LocalTime.of(next.minute / 60, next.minute % 60).format(Canvas.TIME), middle, y, color);
            }
            case CITY -> {
                // The first one that isn't the time at the top anyway.
                String city = DayWidgets.elsewhere(phone);
                java.time.LocalTime time = city == null ? null : DayWidgets.time(city, java.time.ZonedDateTime.now());
                if (time == null) number(c, Canvas.Mark.GLOBE, "-", middle, y, color);
                else {
                    c.boldCentered(DayWidgets.brief(city), middle, y + 1.3F, 0.27F, color);
                    c.boldCentered(time.format(Canvas.TIME), middle, y + 4.4F, 0.44F, color);
                }
            }
            case UP_NEXT -> {
                number(c, Canvas.Mark.TODAY, DayWidgets.first(phone), middle, y, color);
            }
            case HEARTS -> number(c, Canvas.Mark.HEART, player == null ? "-" : hearts(player.getHealth() + player.getAbsorptionAmount()), middle, y, color);
            case FOOD -> {
                gauge(c, middle, y, player == null ? 0 : player.getHungerManager().getFoodLevel() / 20F, color, faint);
                c.mark(Canvas.Mark.FOOD, middle - 2.1F, y + 2.6F, 4.2F, color);
            }
            case ARMOR -> number(c, Canvas.Mark.SHIELD, player == null ? "-" : String.valueOf(player.getArmor()), middle, y, color);
            case LEVEL -> {
                gauge(c, middle, y, player == null ? 0 : player.experienceProgress, color, faint);
                String level = player == null ? "-" : short0(player.experienceLevel);
                c.boldCentered(level, middle, y + 3.6F, level.length() > 3 ? 0.3F : 0.38F, color);
            }
            case TOOL -> {
                // What's in the hand, and how much of it is left.
                var item = player == null ? ItemStack.EMPTY : player.getMainHandStack();
                boolean wears = item.isDamageable();
                gauge(c, middle, y, wears ? 1 - item.getDamage() / (float) item.getMaxDamage() : 0, color, faint);
                c.mark(Canvas.Mark.PICKAXE, middle - 1.9F, y + 2.8F, 3.8F, wears ? color : faint);
            }
            case GAME_TIME -> number(c, Canvas.Mark.CUBE, player == null ? "-" : WeatherPage.clock(player.getEntityWorld().getTimeOfDay(), true).replaceAll("[^0-9:]", ""), middle, y, color);
            case MOON -> moon(c, middle, y + 4.6F, 4.1F, phone.weather.now().moon(), color, faint);
            case BED -> {
                Places.Place bed = phone.reminders.bed();
                Toward way = bed == null || !bed.world().equals(MapsPage.world()) ? null : Toward.of(bed.x() + 0.5, player.getY(), bed.z() + 0.5);
                if (way == null) number(c, Canvas.Mark.BED, "-", middle, y, color);
                else {
                    if (way.here()) c.mark(Canvas.Mark.BED, middle - 2.2F, y + 0.2F, 4.4F, color);
                    else Toward.arrow(c, middle, y + 2.4F, 4.2F, way.turn(), color);
                    c.boldCentered(short0((int) Math.round(way.far())), middle, y + 6, 0.4F, color);
                }
            }
            case PLAYERS -> {
                var network = MinecraftClient.getInstance().getNetworkHandler();
                number(c, Canvas.Mark.PEOPLE, network == null ? "-" : String.valueOf(Math.max(1, network.getListedPlayerListEntries().size())), middle, y, color);
            }
            case TO_DO -> number(c, Canvas.Mark.CHECKLIST, String.valueOf(phone.reminders.count(Reminders.Smart.TODAY)), middle, y, color);
            case SCREEN -> number(c, Canvas.Mark.HOURGLASS, brief(phone.screen.total()), middle, y, color);
            default -> wide(c, phone, what, middle - SPOT + 1.2F, y, 2 * SPOT - 2.4F, color, faint);
        }
    }

    /** The ones with room for a few words. */
    private static void wide(Canvas c, Phone phone, LockWidget what, float x, float y, float wide, int color, int faint) {
        var player = MinecraftClient.getInstance().player;
        int soft = color & 0xFFFFFF | (color >>> 24) * 6 / 7 << 24;
        switch (what) {
            case FORECAST -> {
                Weather w = phone.weather.now();
                c.mark(mark(w.hours.isEmpty() ? Canvas.Sky.SUN : w.hours.getFirst().sky()), x - 0.3F, y - 0.7F, 4.8F, color);
                c.bold(phone.degrees(w.warm), x + 5.3F, y - 0.2F, 0.54F, color);
                lines(c, x, y + 4.7F, wide, w.title, Canvas.say("high_low", phone.degrees(w.high), phone.degrees(w.low)), color, soft);
            }
            case EVENT -> {
                String[] next = DayWidgets.soon(phone);
                if (next == null) {
                    c.bold(c.boldFit(LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d")), 0.32F, wide), x, y + 0.2F, 0.32F, color);
                    c.text(c.fit(Canvas.say("no_more_events"), 0.32F, wide), x, y + 3.8F, 0.32F, color);
                    c.text(c.fit(Canvas.say("day_clear"), 0.32F, wide), x, y + 7.4F, 0.32F, soft);
                    return;
                }
                heading(c, Canvas.Mark.CALENDAR, next[1], x, y, wide, soft);
                two(c, next[0], x, y + 4.4F, wide, color);
            }
            case DUTIES -> {
                List<Reminders.Line> all = phone.reminders.today();
                heading(c, Canvas.Mark.CHECKLIST, all.isEmpty() ? Canvas.say("today") : Canvas.say("due", all.size()), x, y, wide, soft);
                if (all.isEmpty()) c.text(c.fit(Canvas.say("no_reminders"), 0.31F, wide), x, y + 5.4F, 0.31F, color);
                for (int i = 0; i < Math.min(2, all.size()); i++) {
                    float at = y + 4.6F + i * 3.6F;
                    c.ring(x + 1.1F, at + 1.1F, 0.9F, 0.3F, 1, color);
                    c.bold(c.boldFit(all.get(i).title(), 0.28F, wide - 3.2F), x + 3.2F, at, 0.28F, color);
                }
            }
            case HEALTH -> {
                float health = player == null ? 0 : player.getHealth() / player.getMaxHealth(), food = player == null ? 0 : player.getHungerManager().getFoodLevel() / 20F, armor = player == null ? 0 : player.getArmor() / 20F;
                bar(c, Canvas.Mark.HEART, health, x, y, wide, color, faint);
                bar(c, Canvas.Mark.FOOD, food, x, y + 4, wide, color, faint);
                bar(c, Canvas.Mark.SHIELD, armor, x, y + 8, wide, color, faint);
            }
            case POSITION -> {
                heading(c, Canvas.Mark.PIN, player == null ? "-" : phone.weather.now().title, x, y, wide, soft);
                String[] names = {"X", "Y", "Z"};
                int[] at = player == null ? new int[3] : new int[]{player.getBlockX(), player.getBlockY(), player.getBlockZ()};
                // As large as the longest of them can be.
                float each = wide / 3, size = 0.36F;
                for (int one : at) size = Math.min(size, (each - 0.9F) / Math.max(1, c.boldWidth(String.valueOf(one))));
                for (int i = 0; i < 3; i++) {
                    float middle = x + each * (i + 0.5F);
                    c.boldCentered(String.valueOf(at[i]), middle, y + 5.6F - 3.5F * size + 1.2F, size, color);
                    c.boldCentered(names[i], middle, y + 8.9F, 0.22F, soft);
                }
            }
            case ACTIVITY -> {
                Rings.plain(c, x + 4.8F, y + 4.8F, 4.8F, phone.fitness.rings(), color);
                FitnessDay day = phone.fitness.today();
                for (int i = 0; i < 3; i++) {
                    Fitness.Ring ring = Fitness.Ring.values()[i];
                    c.bold(c.boldFit(Math.round(day.total(ring)) + "/" + day.goals[i], 0.32F, wide - 11), x + 11, y + 0.3F + i * 3.4F, 0.32F, color);
                }
            }
            case FRIEND -> {
                ToolWidgets.Close one = ToolWidgets.closest(phone);
                heading(c, Canvas.Mark.PEOPLE, Canvas.say("lock_widget.friend"), x, y, wide, soft);
                if (one == null) {
                    c.text(c.fit(Canvas.say("widget.nobody"), 0.31F, wide), x, y + 5.4F, 0.31F, color);
                    return;
                }
                boolean way = one.way() != null && !one.way().here();
                c.bold(c.boldFit(one.title(), 0.36F, wide - (way ? 6 : 0)), x, y + 4.2F, 0.36F, color);
                c.text(c.fit(one.under(), 0.29F, wide - (way ? 6 : 0)), x, y + 8, 0.29F, soft);
                if (way) Toward.arrow(c, x + wide - 2.4F, y + 6.8F, 4.6F, one.way().turn(), color);
            }
            case DAYLIGHT -> {
                // The way of the sun over the day, and where it is on it.
                long time = player == null ? 6000 : Math.floorMod(player.getEntityWorld().getTimeOfDay(), 24_000L);
                boolean night = time >= Weather.SUNSET && time < Weather.SUNRISE;
                float part = Math.floorMod(time - Weather.SUNRISE, 24_000L) / (float) (24_000 - Weather.SUNRISE + Weather.SUNSET), low = y + 7.2F, high = 6.4F;
                int steps = 22;
                for (int i = 0; i < steps; i++) {
                    float from = i / (float) steps, to = (i + 0.55F) / steps;
                    c.line(x + 1 + from * (wide - 2), low - (float) Math.sin(from * Math.PI) * high, x + 1 + to * (wide - 2), low - (float) Math.sin(to * Math.PI) * high, 0.4F, !night && from < part ? color : faint);
                }
                if (!night) c.disc(x + 1 + part * (wide - 2), low - (float) Math.sin(part * Math.PI) * high, 1.4F, color);
                c.bold(WeatherPage.clock(Weather.SUNRISE, true), x, y + 8.6F, 0.25F, soft);
                String end = WeatherPage.clock(Weather.SUNSET, true);
                c.bold(end, x + wide - c.boldWidth(end) * 0.25F, y + 8.6F, 0.25F, soft);
                c.mark(night ? Canvas.Mark.MOON : Canvas.Mark.SUN, x + wide / 2 - 1.9F, y + 2.9F, 3.8F, color);
            }
            case USAGE -> {
                heading(c, Canvas.Mark.HOURGLASS, ScreenTime.length(phone.screen.total()), x, y, wide, color);
                int[] hours = phone.screen.hours();
                float each = wide / hours.length;
                for (int i = 0; i < hours.length; i++) {
                    float tall = Math.max(0.7F, 6.2F * Math.min(1, hours[i] / 3_600_000F));
                    c.box(x + each * i + each * 0.14F, y + 10.6F - tall, each * 0.72F, tall, each * 0.3F, hours[i] > 0 ? color : faint);
                }
            }
            case CHARGE -> {
                float charge = phone.look().charge / 100, top = y + 5, high = 5;
                String much = Math.round(charge * 100) + "%", left = SettingsPage.length("battery_short", phone.battery.lasts());
                c.bold(much, x, y + 0.4F, 0.4F, color);
                float room = wide - c.boldWidth(much) * 0.4F - 2;
                String shown = c.fit(left, 0.29F, room);
                c.text(shown, x + wide - c.width(shown) * 0.29F, y + 1.1F, 0.29F, soft);
                c.box(x, top, wide, high, 2, faint);
                if (charge > 0) c.part(x, top, wide, high, 2, x, top, x + wide * charge, top + high, color);
            }
            default -> {
            }
        }
    }

    /** The sky without its colors. */
    static Canvas.Mark mark(Canvas.Sky sky) {
        return switch (sky) {
            case SUN, SUNRISE, SUNSET -> Canvas.Mark.SUN;
            case MOON -> Canvas.Mark.MOON;
            case CLOUD, CLOUD_SUN, CLOUD_MOON -> Canvas.Mark.CLOUD;
            case RAIN -> Canvas.Mark.UMBRELLA;
            case THUNDER -> Canvas.Mark.BOLT;
            case SNOW -> Canvas.Mark.DROP;
        };
    }

    /** A small symbol and a line next to it. */
    private static void heading(Canvas c, Canvas.Mark mark, String text, float x, float y, float wide, int color) {
        c.mark(mark, x - 0.3F, y, 3.4F, color);
        c.bold(c.boldFit(text, 0.29F, wide - 4), x + 4, y + 0.7F, 0.29F, color);
    }

    private static void lines(Canvas c, float x, float y, float wide, String first, String second, int color, int soft) {
        c.bold(c.boldFit(first, 0.28F, wide), x, y, 0.28F, color);
        c.text(c.fit(second, 0.27F, wide), x, y + 3.1F, 0.27F, soft);
    }

    /** One line, or two if it's too long for that. */
    private static void two(Canvas c, String text, float x, float y, float wide, int color) {
        var all = Letters.SEMIBOLD.wrap(text, wide / 0.31F);
        if (all.size() == 1) {
            c.text(all.getFirst(), x, y + 1, 0.31F, color);
            return;
        }
        c.text(all.getFirst(), x, y, 0.31F, color);
        String first = plain(all.getFirst());
        c.bold(c.boldFit(text.substring(Math.min(text.length(), first.length())).strip(), 0.31F, wide), x, y + 3.5F, 0.31F, color);
    }

    private static String plain(net.minecraft.text.OrderedText text) {
        StringBuilder all = new StringBuilder();
        text.accept((at, style, letter) -> {
            all.appendCodePoint(letter);
            return true;
        });
        return all.toString();
    }

    private static void bar(Canvas c, Canvas.Mark mark, float part, float x, float y, float wide, int color, int faint) {
        c.mark(mark, x - 0.2F, y - 0.4F, 3.4F, color);
        float left = x + 4.4F, room = wide - 4.4F, high = 1.7F;
        c.box(left, y + 0.45F, room, high, high / 2, faint);
        float much = Math.clamp(part, 0, 1) * room;
        if (much > 0) c.box(left, y + 0.45F, Math.max(high, much), high, high / 2, color);
    }

    /** Hearts, with a half if there is one. */
    private static String hearts(float health) {
        int halves = (int) Math.ceil(health);
        return halves / 2 + (halves % 2 == 0 ? "" : ".5");
    }

    /** Only how many minutes, or hours and minutes, like on a clock. */
    private static String brief(long millis) {
        long minutes = millis / 60_000;
        return minutes < 60 ? Canvas.say("span.minutes", minutes) : minutes / 60 + ":" + (minutes % 60 < 10 ? "0" : "") + minutes % 60;
    }

    /** How much of the moon there is, in one color: 0 is the full one, and 4 the new one. */
    private static void moon(Canvas c, float x, float y, float radius, int phase, int color, int faint) {
        c.disc(x, y, radius, faint);
        if (phase == 4) return;
        if (phase == 0) {
            c.disc(x, y, radius, color);
            return;
        }
        // Lines from its lit side to where the shadow starts, which is half of an ellipse.
        float lit = (float) Math.cos(phase * Math.PI / 4);
        int steps = 40, side = phase < 4 ? -1 : 1;
        for (int i = 0; i < steps; i++) {
            float from = -1 + 2F * i / steps, to = -1 + 2F * (i + 1) / steps, at = (from + to) / 2, half = (float) Math.sqrt(1 - at * at) * radius;
            float edge = side * half, shadow = -side * half * lit;
            c.free(x + Math.min(edge, shadow), y + from * radius, Math.abs(edge - shadow), 2 * radius / steps + 0.02F, 0, color);
        }
    }

    private static String short0(int number) {
        return number < 10_000 ? String.valueOf(number) : number / 1000 + "K";
    }

    /** North, northeast, and so on, in short. */
    static String heading(float yaw) {
        return Canvas.say("way." + Math.floorMod(Math.round(yaw / 45), 8));
    }

    private static void number(Canvas c, Canvas.Mark mark, String text, float middle, float y, int color) {
        c.mark(mark, middle - 2.2F, y + 0.2F, 4.4F, color);
        c.boldCentered(text, middle, y + 6, 0.4F, color);
    }

    /** Most of a circle, open at the bottom. In one piece, as the faint part would get spots wherever two pieces meet. */
    private static void gauge(Canvas c, float middle, float y, float part, int color, int faint) {
        float r = 4.3F, wide = 0.95F, line = y + 4.8F, from = -0.375F, to = from + 0.75F * Math.clamp(part, 0, 1);
        c.arc(middle, line, r, wide, to, 0.375F, faint, faint);
        if (to <= from) return;
        c.arc(middle, line, r, wide, from, to, color, color);
        for (float end : new float[]{from, to}) c.disc(middle + (float) Math.sin(end * Math.PI * 2) * r, line - (float) Math.cos(end * Math.PI * 2) * r, wide / 2, color);
    }
}
