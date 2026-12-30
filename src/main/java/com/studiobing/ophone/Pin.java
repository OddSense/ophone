package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A place in a message. It goes as words that anybody understands, also in the game's chat, and phones make a card with a map out of them.
 *
 * @param world the name of the dimension
 */
record Pin(int x, int y, int z, String world) {
    static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether", END = "minecraft:the_end";
    private static final Pattern WRITTEN = Pattern.compile("X (-?\\d{1,8}), Y (-?\\d{1,5}), Z (-?\\d{1,8})(?: in (the Nether|the End|[a-z0-9_.-]{1,60}:[a-z0-9_./-]{1,100}))?");

    /** Where the player is right now. */
    static @Nullable Pin here() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client.player == null || client.world == null ? null : new Pin(client.player.getBlockX(), client.player.getBlockY(), client.player.getBlockZ(), Atlas.name(client.world));
    }

    /** Only if there's nothing else in the message. */
    static @Nullable Pin read(String text) {
        if (!text.startsWith("X ")) return null;
        Matcher found = WRITTEN.matcher(text);
        if (!found.matches()) return null;
        String in = found.group(4);
        return new Pin(Integer.parseInt(found.group(1)), Integer.parseInt(found.group(2)), Integer.parseInt(found.group(3)),
            in == null ? OVERWORLD : in.equals("the Nether") ? NETHER : in.equals("the End") ? END : in);
    }

    /** The numbers alone. */
    String at() {
        return Canvas.say("location_at", x, y, z);
    }

    /** Always the same words, whatever language the phone speaks, so the other one can read them. */
    String text() {
        return "X " + x + ", Y " + y + ", Z " + z + switch (world) {
            case OVERWORLD -> "";
            case NETHER -> " in the Nether";
            case END -> " in the End";
            default -> " in " + world;
        };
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
        for (Places.Place one : places.all()) if (one.x() == x && one.z() == z && one.world().equals(world) && (one.y() == null || one.y() == y)) return one;
        return null;
    }
}
