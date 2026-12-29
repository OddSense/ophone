package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.rule.GameRules;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What it's like outside, now and for the next days. The game has a sun, a moon, and a temperature for every biome, and all of that follows fixed rules,
 * so the forecast for it is always right. When it rains is up to the game's dice. In a world on this computer they've been thrown already and the
 * game keeps the result, so the next change is known. On a server only the odds are, and those are the game's own.
 */
final class Weather {
    static final int HOUR = 1000, DAY = 24 * HOUR;
    /** How far ahead it looks. */
    static final int HOURS = 24, DAYS = 10;
    /** When the sun is right on the horizon. */
    static final int SUNSET = 12_785, SUNRISE = 23_215;
    /** In hours, how long the game may choose to keep the sky clear, and how long rain may take. */
    private static final int CLEAR_LEAST = 12, CLEAR_MOST = 180, RAIN_LEAST = 12, RAIN_MOST = 24;

    enum Place { SKY, NETHER, END }

    record Hour(long time, Canvas.Sky sky, double warm, int chance) {
    }

    record Day(long number, Canvas.Sky sky, double low, double high, int chance) {
    }

    /** Which world and biome it's about, and where that is. */
    String title = "";
    Place place = Place.SKY;
    /** In ticks since the world began, where each day starts at six in the morning. */
    long time;
    Canvas.Sky sky = Canvas.Sky.SUN;
    /** What to call that. */
    String how = "";
    /** In degrees Celsius. */
    double warm, feels, low, high;
    /** In percent, and from 0 to 11. */
    int humidity, burns;
    /** How strong the rain is right now, from 0 to 1. */
    float rain, thunder;
    /** What comes down here when it rains. */
    Biome.Precipitation falls = Biome.Precipitation.RAIN;
    /** When rain starts or stops, if that's known. */
    long change = -1;
    boolean raining;
    final List<Hour> hours = new ArrayList<>();
    final List<Day> days = new ArrayList<>();
    private long looked = -10_000;
    private @Nullable World of;
    /** When it last started or stopped raining, as far as anybody saw. */
    private long since = -1;

    /** Looks outside, at most once a second. */
    Weather now() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        ClientPlayerEntity player = client.player;
        if (world == null || player == null) return this;
        rain = world.getRainGradient(1);
        thunder = world.getThunderGradient(1);
        time = world.getTimeOfDay();
        if (of == world && Util.getMeasuringTimeMs() - looked < 1000) return this;
        looked = Util.getMeasuringTimeMs();
        if (of != world || raining != world.isRaining()) since = of == world ? time : -1;
        of = world;
        raining = world.isRaining();
        look(client, world, player.getBlockPos());
        return this;
    }

    private void look(MinecraftClient client, ClientWorld world, BlockPos at) {
        var entry = world.getBiome(at);
        Biome biome = entry.value();
        title = entry.getKey().map(key -> Text.translatable(key.getValue().toTranslationKey("biome")).getString()).orElse("");
        place = world.getRegistryKey() == World.NETHER ? Place.NETHER : world.getRegistryKey() == World.END ? Place.END : world.getDimension().hasSkyLight() ? Place.SKY : Place.NETHER;
        // Colder on mountains, the way the game decides where it snows.
        float base = biome.getTemperature() - Math.max(0, at.getY() - world.getSeaLevel() - 17) * 0.05F / 40;
        falls = biome.getPrecipitation(at, world.getSeaLevel());
        hours.clear();
        days.clear();
        if (place != Place.SKY) {
            boolean nether = place == Place.NETHER;
            sky = Canvas.Sky.CLOUD;
            how = Canvas.say(nether ? "scorching" : "dark");
            warm = low = high = nether ? degrees(base) + 18 : degrees(base) - 12;
            feels = nether ? warm + 6 : warm - 5;
            humidity = nether ? 2 : 0;
            burns = 0;
            change = -1;
            return;
        }
        boolean dry = falls == Biome.Precipitation.NONE;
        change = change(client);
        int ahead = DAYS * 24 + 24;
        double[] starts = new double[ahead + 1];
        double[] wet = odds(raining, raining ? RAIN_LEAST : CLEAR_LEAST, raining ? RAIN_MOST : CLEAR_MOST, change < 0 ? -1 : (int) ((change - time + HOUR - 1) / HOUR), since < 0 ? -1 : (int) ((time - since) / HOUR), starts);

        warm = warm(base, dry, time, raining ? 1 : 0);
        sky = sky(time, raining ? 100 : 0, raining && world.isThundering());
        how = Canvas.say(switch (sky) {
            case RAIN -> "rain";
            case THUNDER -> "thunder";
            case SNOW -> "snow";
            case CLOUD -> "cloudy";
            case MOON -> "clear";
            default -> "sunny";
        });
        double sun = Math.max(0, height(time));
        humidity = Math.clamp(Math.round((dry ? 14 : 62 - base * 8) + (raining && !dry ? 32 : 0) + (sun == 0 ? 9 : 0)), 4, 99);
        feels = warm + (warm > 20 ? (humidity - 45) / 12.0 : 0) - (raining ? 3 : 0) - (at.getY() > 110 ? 4 : 1);
        burns = (int) Math.round(sun * (dry ? 11 : 9) * (raining ? 0.25 : 1));

        long first = Math.floorDiv(time, HOUR) * HOUR;
        for (int i = 0; i < HOURS; i++) {
            int chance = percent(wet[i]);
            long then = first + (long) i * HOUR;
            hours.add(i == 0 ? new Hour(then, sky, warm, 0) : new Hour(then, sky(then, chance, false), warm(base, dry, then, wet[i]), dry ? 0 : chance));
        }
        // From midnight to midnight.
        long midnight = Math.floorDiv(time + 6 * HOUR, DAY) * DAY - 6 * HOUR;
        for (int i = 0; i < DAYS; i++) {
            double least = 99, most = -99, never = 1, any = 0;
            for (int h = 0; h < 24; h++) {
                long then = midnight + (long) i * DAY + h * HOUR;
                int from = (int) Math.floorDiv(then - first, HOUR);
                double part = wet[Math.clamp(from, 0, ahead)], here = warm(base, dry, then, part);
                least = Math.min(least, here);
                most = Math.max(most, here);
                if (from < 0) continue;
                if (from == 0 || h == 0) any += part;
                else any += starts[from];
            }
            int chance = percent(Math.min(1, any));
            days.add(new Day(Math.floorDiv(midnight + (long) i * DAY + 6 * HOUR, DAY) + 1, sky(6 * HOUR, chance, false), least, most, dry ? 0 : chance));
        }
        low = Math.min(warm, days.getFirst().low);
        high = Math.max(warm, days.getFirst().high);
    }

    /** When the weather changes next, which only this computer's own worlds tell. */
    private long change(MinecraftClient client) {
        var server = client.getServer();
        if (server == null || server.getOverworld() == null) return -1;
        if (!server.getOverworld().getGameRules().getValue(GameRules.ADVANCE_WEATHER)) return time + (long) (DAYS + 3) * DAY;
        var properties = server.getSaveProperties().getMainWorldProperties();
        int left = properties.getClearWeatherTime() > 0 ? properties.getClearWeatherTime() : properties.getRainTime();
        return left <= 0 ? -1 : time + left;
    }

    private Canvas.Sky sky(long at, int chance, boolean thunders) {
        long day = Math.floorMod(at, DAY);
        boolean night = day >= SUNSET && day < SUNRISE;
        if (chance >= 50) return falls == Biome.Precipitation.NONE ? Canvas.Sky.CLOUD : thunders ? Canvas.Sky.THUNDER : falls == Biome.Precipitation.SNOW ? Canvas.Sky.SNOW : Canvas.Sky.RAIN;
        if (chance >= 20) return night ? Canvas.Sky.CLOUD_MOON : Canvas.Sky.CLOUD_SUN;
        return night ? Canvas.Sky.MOON : Canvas.Sky.SUN;
    }

    // ---------------------------------------------------------------- the rules

    /** Steps of five, like in every forecast. */
    private static int percent(double part) {
        return (int) Math.round(part * 20) * 5;
    }

    /**
     * How likely it rains in each of the next hours.
     *
     * @param known  in how many hours that changes, or -1
     * @param seen   for how many hours it's been like this, or -1
     * @param starts gets how likely rain starts in each of them
     */
    static double[] odds(boolean raining, int least, int most, int known, int seen, double[] starts) {
        int hours = starts.length;
        double[] wet = new double[hours], stops = new double[hours];
        double[] ends = raining ? stops : starts;
        if (known >= 0) {
            if (known < hours) ends[known] = 1;
        } else {
            double all = 0;
            double[] left = new double[most + 1];
            for (int i = 1; i <= most; i++) {
                // The game picks any length equally often. A longer one is more likely to be the one that's going on.
                if (seen >= 0) left[i] = seen + i >= least && seen + i <= most ? 1 : 0;
                else left[i] = most - Math.max(least, i) + 1;
                all += left[i];
            }
            if (all == 0) all = left[1] = 1;
            for (int i = 1; i <= most && i < hours; i++) ends[i] = left[i] / all;
        }
        double now = raining ? 1 : 0;
        for (int i = 0; i < hours; i++) {
            if (starts[i] > 0) for (int d = RAIN_LEAST; d <= RAIN_MOST && i + d < hours; d++) stops[i + d] += starts[i] / (RAIN_MOST - RAIN_LEAST + 1);
            if (stops[i] > 0) for (int d = CLEAR_LEAST; d <= CLEAR_MOST && i + d < hours; d++) starts[i + d] += stops[i] / (CLEAR_MOST - CLEAR_LEAST + 1);
            now += starts[i] - stops[i];
            wet[i] = Math.clamp(now, 0, 1);
        }
        return wet;
    }

    /** From the game's own measure, where water freezes at 0.15, plains are 0.8, and deserts 2. */
    static double degrees(float base) {
        return base < 0.15F ? (base - 0.15F) * 30 : base < 0.8F ? (base - 0.15F) / 0.65F * 21 : 21 + (base - 0.8F) / 1.2F * 19;
    }

    /** How warm it is at a time: warmest at three in the afternoon, coldest at five in the morning, and a little different each day. */
    static double warm(float base, boolean dry, long time, double rain) {
        double hour = Math.floorMod(time + 6 * HOUR, DAY) / (double) HOUR;
        double after = hour < 5 ? hour + 24 : hour;
        double swing = after < 15 ? -Math.cos((after - 5) / 10 * Math.PI) : Math.cos((after - 15) / 14 * Math.PI);
        double here = degrees(base) + swing * (dry ? 11 : 5) + luck(time) - 3 * rain;
        // Where it snows, it's freezing.
        return base < 0.15F ? Math.min(here, 0) : here;
    }

    private static double luck(long time) {
        double days = (time + 6.0 * HOUR) / DAY;
        long day = (long) Math.floor(days);
        double part = days - day, smooth = part * part * (3 - 2 * part);
        return luckOf(day) * (1 - smooth) + luckOf(day + 1) * smooth;
    }

    private static double luckOf(long day) {
        return new Random(day * 7919 + 17).nextDouble() * 5 - 2.5;
    }

    /** How high the sun is, from -1 at midnight to 1 at noon. */
    static double height(long time) {
        long day = Math.floorMod(time, DAY);
        // The day is longer than the night.
        long up = Math.floorMod(day - SUNRISE, DAY), length = DAY - SUNRISE + SUNSET;
        return up < length ? Math.sin(Math.PI * up / length) : -Math.sin(Math.PI * (up - length) / (DAY - length));
    }

    /** From 0, which is a full moon, over the new moon at 4 and back. */
    int moon() {
        return (int) Math.floorMod(Math.floorDiv(time, DAY), 8L);
    }
}
