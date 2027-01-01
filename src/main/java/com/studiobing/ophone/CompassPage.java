package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Language;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The Compass app: a dial that turns with the player, and where they are in numbers below it. An arrow outside of the dial can point to a place from
 * the map. It shows the same everywhere, also where the game's own compass only spins around.
 */
final class CompassPage extends Page {
    private static final float Y = 57, OUT = 27.6F, NUMBERS = 32.2F, LETTERS = 18.6F;
    private static float X;

    static {
        Canvas.fit(() -> X = Canvas.MIDDLE);
    }

    private static final float WORDS = 95, NUMBERS_Y = 112.5F, PILL = Canvas.BOTTOM - 19, HIGH = 11;
    private static final int RED = 0xFFFF3B30, GRAY = 0xFF8E8E93;
    /** One tick every two degrees, as two steps of a circle for each: right and down. */
    private static final int TICKS = 180;
    private static final String[] LETTER = {"way.4", "way.6", "way.0", "way.2"};

    /** Where the dial is, on its way to where the player looks, and how fast it follows. */
    private float turned = Float.NaN, tilt;
    private long drawn, copied = -2000;
    /** The direction that's kept with a tap on the dial, or NaN. */
    private float kept = Float.NaN;
    private Places.@Nullable Place place;
    private boolean menu;
    private final Bloom bloom = new Bloom();
    /** The pill with the place's name, which the menu comes out of. */
    private Bloom.Plate button = Bloom.Plate.disc(0, 0, 0);

    /** What only changes when the player moves. */
    private @Nullable BlockPos at;
    private String where = "", high = "", numbers = "";
    private int looked;

    CompassPage(Phone phone) {
        super(phone, App.COMPASS);
    }

    @Override
    boolean night() {
        return true;
    }

    @Override
    void opened() {
        // It doesn't have to turn all the way from last time.
        turned = Float.NaN;
        at = null;
        look();
    }

    @Override
    void closed() {
        menu = false;
    }

    @Override
    boolean back() {
        if (!menu) return false;
        menu = false;
        return true;
    }

    @Override
    void tick() {
        if (looked++ % 4 == 0) look();
    }

    private void look() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null) return;
        BlockPos now = player.getBlockPos();
        if (now.equals(at)) return;
        at = now;
        numbers = "X " + number(now.getX()) + "   Y " + number(now.getY()) + "   Z " + number(now.getZ());
        String biome = client.world.getBiome(now).getKey().map(key -> Text.translatable(key.getValue().toTranslationKey("biome")).getString()).orElse("");
        String world = dimension(Atlas.name(client.world));
        where = biome.isEmpty() ? world : biome + ", " + world;
        int above = now.getY() - client.world.getSeaLevel();
        high = above == 0 ? Canvas.say("at_sea_level") : Canvas.say(above > 0 ? "above_sea_level" : "below_sea_level", Math.abs(above));
    }

    private static String number(int number) {
        return number < 0 ? "−" + -(long) number : String.valueOf(number);
    }

    /** "The Nether". One from another mod gets its name from what it's called in the files. */
    static String dimension(String id) {
        String path = id.substring(id.indexOf(':') + 1), key = "ophone.dimension." + path;
        if (Language.getInstance().hasTranslation(key)) return Canvas.say("dimension." + path);
        return Arrays.stream(path.substring(path.lastIndexOf('/') + 1).split("_")).filter(word -> !word.isEmpty())
            .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1)).collect(Collectors.joining(" "));
    }

    /** From -180 to 180. */
    private static float between(float from, float to) {
        return (float) (Math.IEEEremainder(to - from, 360));
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long time = Util.getMeasuringTimeMs();
        float seconds = Math.min((time - drawn) / 1000F, 0.1F);
        drawn = time;
        c.back(Canvas.BLACK);
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null) return;
        if (at == null) look();
        // North is 0 here, and it's 180 in the game.
        float part = client.getRenderTickCounter().getTickProgress(false), heading = ((player.getYaw(part) + 180) % 360 + 360) % 360;
        if (Float.isNaN(turned)) {
            turned = heading;
            tilt = player.getPitch(part);
        }
        float follow = 1 - (float) Math.exp(-seconds * 16);
        turned = ((turned + between(turned, heading) * follow) % 360 + 360) % 360;
        tilt += (player.getPitch(part) - tilt) * follow;
        c.spot(X - OUT, Y - OUT, 2 * OUT, 2 * OUT, () -> kept = Float.isNaN(kept) ? heading(player) : Float.NaN);
        Places.Place to = there(client);
        float way = to == null ? Float.NaN : way(to, player);
        dial(c, way);
        // On the ring of the numbers, where it takes the place of the one that's there.
        if (to != null) triangle(c, between(turned, way), OUT + 1.2F, 4.6F, 2.4F, color(to));
        words(c);
        pill(c, to, player);
        if (bloom.go(menu)) menu(c, client);
    }

    private static float heading(ClientPlayerEntity player) {
        return ((player.getYaw() + 180) % 360 + 360) % 360;
    }

    /** @param way to the place that was chosen, or NaN */
    private void dial(Canvas c, float way) {
        // The red part is how far it's away from what's kept.
        if (!Float.isNaN(kept)) {
            float far = between(turned, kept);
            int steps = Math.max(1, Math.round(Math.abs(far) / 3));
            for (int i = 0; i < steps; i++) {
                double from = Math.toRadians(far * i / steps), end = Math.toRadians(far * (i + 1.05F) / steps);
                float middle = OUT - 2;
                c.line(X + (float) Math.sin(from) * middle, Y - (float) Math.cos(from) * middle, X + (float) Math.sin(end) * middle, Y - (float) Math.cos(end) * middle, 4, 0xB3FF3B30);
            }
        }
        for (int i = 0; i < TICKS; i++) {
            boolean strong = i % 15 == 0;
            WatchTab.tick(c, X, Y, (i * 2 - turned) / 360, OUT, 4, strong ? 0.62F : 0.26F, strong ? Canvas.WHITE : GRAY);
        }
        for (int i = 0; i < 12; i++) {
            double turn = Math.toRadians(i * 30 - turned);
            float x = X + (float) Math.sin(turn) * NUMBERS, y = Y - (float) Math.cos(turn) * NUMBERS;
            // The white mark is there.
            float near = Math.abs(between(turned, i * 30));
            if (!Float.isNaN(way)) near = Math.min(near, Math.abs(between(way, i * 30)) - 4);
            int color = Math.round(255 * Math.clamp((near - 3) / 5, 0, 1)) << 24 | 0xA9A9AF;
            c.centered(String.valueOf(i * 30), x, y - 1.2F, 0.35F, color);
        }
        for (int i = 0; i < 4; i++) {
            double turn = Math.toRadians(i * 90 - turned);
            c.boldCentered(Canvas.say(LETTER[i]), X + (float) Math.sin(turn) * LETTERS, Y - (float) Math.cos(turn) * LETTERS - 2.9F, 0.82F, Canvas.WHITE);
        }
        // North has a red triangle on the edge.
        triangle(c, -turned, OUT + 0.4F, 2.4F, 1.5F, RED);
        c.box(X - 0.45F, Y - OUT - 5.4F, 0.9F, 9.9F, 0.45F, Canvas.WHITE);
        // The cross shows how level the phone is, and with the player looking straight ahead it's in the middle.
        float down = Math.clamp(tilt / 90, -1, 1) * 7.5F;
        c.disc(X, Y + down, 5.4F, 0x33FFFFFF);
        c.rect(X - 3, Y + down - 0.13F, 6, 0.26F, 0xB3FFFFFF);
        c.rect(X - 0.13F, Y + down - 3, 0.26F, 6, 0xB3FFFFFF);
        c.rect(X - 12, Y - 0.13F, 24, 0.26F, 0x80FFFFFF);
        c.rect(X - 0.13F, Y - 12, 0.26F, 24, 0x80FFFFFF);
    }

    /** Points outward from the dial, this many degrees from the top. */
    private static void triangle(Canvas c, float degrees, float from, float high, float half, int color) {
        double turn = Math.toRadians(degrees);
        float sin = (float) Math.sin(turn), cos = (float) Math.cos(turn), far = from + high;
        c.shape(new float[]{X + sin * far, X + sin * from + cos * half, X + sin * from - cos * half}, new float[]{Y - cos * far, Y - cos * from + sin * half, Y - cos * from - sin * half}, color);
    }

    private void words(Canvas c) {
        int degrees = Math.floorMod(Math.round(turned), 360);
        String number = String.valueOf(degrees), way = Canvas.say("way." + Math.floorMod(Math.round((degrees - 180) / 45F), 8));
        float size = 1.72F, first = Digits.width(Letters.LIGHT, number) * size, ring = 3.4F, second = Letters.LIGHT.width(way) * size;
        // The number stays in its place while the letters behind it change.
        float x = X - (first + ring + 3 + second) / 2;
        Digits.draw(c, Letters.LIGHT, number, x, WORDS, size, Canvas.WHITE);
        circle(c, x + first + 2, WORDS + 1.6F, 1.3F, 0.42F);
        c.text(Letters.LIGHT.of(way), x + first + ring + 3, WORDS, size, Canvas.WHITE);

        boolean lit = c.lit(c.spot(X - 30, NUMBERS_Y - 2.5F, 60, 8, () -> {
            MinecraftClient.getInstance().keyboard.setClipboard(at == null ? "" : at.getX() + " " + at.getY() + " " + at.getZ());
            copied = Util.getMeasuringTimeMs();
        }));
        boolean done = Util.getMeasuringTimeMs() - copied < 1400;
        c.centered(done ? Canvas.say("copied") : numbers, X, NUMBERS_Y, 0.48F, lit || done ? Canvas.WHITE : 0xFFE3E3E8);
        c.centered(c.fit(where, 0.44F, 64), X, NUMBERS_Y + 6.8F, 0.44F, GRAY);
        c.centered(high, X, NUMBERS_Y + 12.6F, 0.44F, GRAY);
    }

    private static void circle(Canvas c, float x, float y, float radius, float wide) {
        for (int i = 0; i < 16; i++) {
            double from = Math.PI * i / 8, to = Math.PI * (i + 1.1) / 8;
            c.line(x + (float) Math.sin(from) * radius, y - (float) Math.cos(from) * radius, x + (float) Math.sin(to) * radius, y - (float) Math.cos(to) * radius, wide, Canvas.WHITE);
        }
    }

    // ---------------------------------------------------------------- the way to a place

    /** The one that was chosen, if it's in this world. The last death can move. */
    private Places.@Nullable Place there(MinecraftClient client) {
        if (place == null) return null;
        if (!place.world().equals(Atlas.name(client.world))) return null;
        Places.Place death = Places.death();
        if (place.name().equals(Canvas.say("last_death")) && !phone.places.all().contains(place)) return death;
        return phone.places.all().contains(place) ? place : null;
    }

    /** Which direction that is, with north as 0. */
    private static float way(Places.Place to, ClientPlayerEntity player) {
        return (float) Math.toDegrees(Math.atan2(to.x() + 0.5 - player.getX(), player.getZ() - to.z() - 0.5));
    }

    private int color(Places.Place to) {
        return phone.places.all().contains(to) ? 0xFF0A84FF : 0xFFFF9F0A;
    }

    private void pill(Canvas c, Places.@Nullable Place to, ClientPlayerEntity player) {
        String text = Canvas.say("waypoint"), far = "";
        if (to != null) {
            text = to.name();
            far = Canvas.say("blocks", Math.round(to.far(player.getX(), player.getZ())));
        }
        float size = 0.43F, room = far.isEmpty() ? 0 : c.width(far) * size + 3;
        text = c.boldFit(text, size, 48 - room);
        float wide = c.boldWidth(text) * size + room + 15, x = X - wide / 2, line = PILL + HIGH / 2;
        boolean lit = c.lit(c.spot(x - 1, PILL - 1, wide + 2, HIGH + 1, () -> menu = true));
        button = new Bloom.Plate(x, PILL, wide, HIGH, HIGH / 2);
        c.glass(x, PILL, wide, HIGH, HIGH / 2, Canvas.bar(lit));
        c.mark(to == null ? Canvas.Mark.PIN : color(to) == 0xFFFF9F0A ? Canvas.Mark.DEATH : Canvas.Mark.PIN, x + 3.4F, line - 2.7F, 5.4F, to == null ? Canvas.WHITE : color(to));
        c.bold(text, x + 10.6F, line - 3.5F * size, size, Canvas.WHITE);
        if (to != null) c.right(far, x + wide - 4.4F, line - 3.5F * size, size, 0xFFAEAEB4);
    }

    /** All places in this world, the closest first. */
    private void menu(Canvas c, MinecraftClient client) {
        String world = Atlas.name(client.world);
        List<Pieces.Choice> all = new ArrayList<>();
        Places.Place on = there(client), death = Places.death();
        all.add(new Pieces.Choice(null, Canvas.say("none"), on == null, () -> place = null));
        if (death != null && death.world().equals(world)) all.add(new Pieces.Choice(Canvas.Mark.DEATH, death.name(), death.equals(on), () -> place = death));
        phone.places.all().stream().filter(one -> one.world().equals(world)).sorted(java.util.Comparator.comparingDouble(one -> one.far(client.player.getX(), client.player.getZ()))).limit(8 - all.size())
            .forEach(one -> all.add(new Pieces.Choice(Canvas.Mark.PIN, one.name(), one.equals(on), () -> place = one)));
        Pieces.menu(c, bloom, button, all, X - 25, PILL - 5 - all.size() * 11.4F, 50, () -> menu = false);
    }
}
