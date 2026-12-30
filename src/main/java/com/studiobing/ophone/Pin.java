package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A place in a message. It goes as words that anybody understands, also in the game's chat, and phones make a card with a map out of them.
 *
 * @param y     null if nobody knows how high it is there
 * @param world the name of the dimension
 * @param name  what it's called on the map, or null if it's just where somebody is
 */
record Pin(int x, @Nullable Integer y, int z, String world, @Nullable String name) {
    static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether", END = "minecraft:the_end";
    private static final Pattern WRITTEN = Pattern.compile("(?:([^:\\n]{1,24}): )?X (-?\\d{1,8})(?:, Y (-?\\d{1,5}))?, Z (-?\\d{1,8})(?: in (the Nether|the End|[a-z0-9_.-]{1,60}:[a-z0-9_./-]{1,100}))?");

    Pin(int x, @Nullable Integer y, int z, String world) {
        this(x, y, z, world, null);
    }

    /** One from the map. Those who only pressed somewhere never said how high it is, but the map knows what's on top there. */
    static Pin of(Places.Place place, Atlas atlas) {
        Integer y = place.y(), top = y != null || !place.world().equals(MapsPage.world()) ? null : atlas.top(place.x(), place.z());
        return new Pin(place.x(), top == null ? y : Integer.valueOf(top + 1), place.z(), place.world(), place.name());
    }

    /** Where the player is right now. */
    static @Nullable Pin here() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client.player == null || client.world == null ? null : new Pin(client.player.getBlockX(), client.player.getBlockY(), client.player.getBlockZ(), Atlas.name(client.world));
    }

    /** Only if there's nothing else in the message. */
    static @Nullable Pin read(String text) {
        if (!text.contains("X ")) return null;
        Matcher found = WRITTEN.matcher(text);
        if (!found.matches()) return null;
        String high = found.group(3), in = found.group(5);
        return new Pin(Integer.parseInt(found.group(2)), high == null ? null : Integer.valueOf(high), Integer.parseInt(found.group(4)),
            in == null ? OVERWORLD : in.equals("the Nether") ? NETHER : in.equals("the End") ? END : in, found.group(1));
    }

    /** The numbers alone. */
    String at() {
        return y == null ? Canvas.say("location_flat", x, z) : Canvas.say("location_at", x, y, z);
    }

    /** Always the same words, whatever language the phone speaks, so the other one can read them. */
    String text() {
        String called = name == null ? "" : name.replaceAll("[:\\n]", "").strip();
        return (called.isEmpty() ? "" : called.substring(0, Math.min(24, called.length())).strip() + ": ") + "X " + x + (y == null ? "" : ", Y " + y) + ", Z " + z + switch (world) {
            case OVERWORLD -> "";
            case NETHER -> " in the Nether";
            case END -> " in the End";
            default -> " in " + world;
        };
    }

    /** What it's called where there's only room for that. */
    String title() {
        return name == null ? Canvas.say("location") : name;
    }

    /** What the dimension is called. */
    String where() {
        String path = world.substring(world.indexOf(':') + 1);
        return switch (world) {
            case OVERWORLD, NETHER, END -> Canvas.say("dimension." + path);
            default -> Facts.Fact.words(path);
        };
    }

    boolean near() {
        var in = MinecraftClient.getInstance().world;
        return in != null && Atlas.name(in).equals(world);
    }

    Places.Place place(String name) {
        return new Places.Place(name, world, x, z, y);
    }

    /** The one the player has saved there, if there is one. */
    Places.@Nullable Place saved(Places places) {
        for (Places.Place one : places.all()) if (one.x() == x && one.z() == z && one.world().equals(world) && (one.y() == null || y == null || one.y().equals(y))) return one;
        return null;
    }
}
