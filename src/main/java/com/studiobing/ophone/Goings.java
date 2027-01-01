package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What goes on in the game around the player, for the island and the lock screen: something that's cooking, a raid, or an effect that runs out. It only
 * says what this game really knows, as no server helps with it, and nothing that goes on all the time.
 */
final class Goings {
    /** More important ones come first. */
    enum Kind {
        RAID(Canvas.Mark.FLAG, 0xFFFF453A, App.FITNESS), BOSS(Canvas.Mark.SWORD, 0xFFBF5AF2, App.FITNESS), SLEEP(Canvas.Mark.BED, 0xFF8E8BFF, App.CLOCK), FLIGHT(Canvas.Mark.PLANE, 0xFF64D2FF, App.FITNESS),
        EFFECT(Canvas.Mark.HOURGLASS, 0xFFFF6482, App.FITNESS), OVEN(Canvas.Mark.BONFIRE, 0xFFFF9F0A, App.MAPS), BREWING(Canvas.Mark.FLASK, 0xFFFF6482, App.MAPS), FIELD(Canvas.Mark.LEAF, 0xFF30D158, App.MAPS),
        FISHING(Canvas.Mark.FISH, 0xFF409CFF, App.FITNESS), WEAR(Canvas.Mark.TOOLS, 0xFFFFD60A, App.SETTINGS);

        final Canvas.Mark mark;
        final int color;
        /** Whose name its notifications have. */
        final App app;

        Kind(Canvas.Mark mark, int color, App app) {
            this.mark = mark;
            this.color = color;
            this.app = app;
        }

        String title() {
            return Canvas.say("goings." + name().toLowerCase(Locale.ROOT));
        }
    }

    final Phone phone;
    private final Map<Kind, Going> lives = new EnumMap<>(Kind.class);
    final Kitchen kitchen;
    final Fields fields;
    final Fights fights;
    final Moments moments;

    Goings(Phone phone, Path folder) {
        this.phone = phone;
        for (Kind kind : Kind.values()) if (kind != Kind.WEAR) lives.put(kind, new Going(this, kind));
        kitchen = new Kitchen(this);
        fields = new Fields(this, folder.resolve("fields.json"));
        fights = new Fights(this);
        moments = new Moments(this);
    }

    /** For the island, the most important one first. */
    List<Going> all() {
        return List.copyOf(lives.values());
    }

    Going of(Kind kind) {
        return lives.get(kind);
    }

    /** Whether somebody wants to know about those. */
    boolean shows(Kind kind) {
        return !phone.look().quietGoings.contains(kind);
    }

    void enter(@Nullable Path world) {
        for (Going one : lives.values()) one.rows = List.of();
        kitchen.leave();
        fields.enter(world);
        fights.leave();
        moments.leave();
    }

    void tick(MinecraftClient client) {
        if (client.player == null || client.world == null || client.isPaused()) return;
        kitchen.tick(client);
        fields.tick(client);
        fights.tick(client);
        moments.tick(client);
    }

    /** The player has clicked on a block, which might open it. */
    void touched(BlockPos pos) {
        kitchen.touched(pos);
    }

    /** A line above the hotbar. */
    void told(Text text) {
        moments.told(text);
    }

    // ---------------------------------------------------------------- telling

    /** Something is over, or needs the player. The newest about the same thing replaces the one before. */
    void post(Kind kind, String key, String title, String text, @Nullable Runnable open) {
        if (!shows(kind)) return;
        String whole = "going." + kind + "." + key;
        phone.notices.remove(kind.app, whole);
        phone.notices.post(kind.app, whole, title, text, open != null ? open : () -> phone.open(kind.app));
    }

    /** Shows a place on the map. */
    Runnable show(String name, String world, BlockPos at) {
        return () -> phone.place(new Places.Place(name, world, at.getX(), at.getZ(), at.getY()));
    }

    /** Whether something there really goes on: only what's close enough to a player does, and only this one's place is known. */
    static boolean runs(ClientWorld world, BlockPos eyes, BlockPos pos) {
        int x = pos.getX() >> 4, z = pos.getZ() >> 4;
        return Math.max(Math.abs((eyes.getX() >> 4) - x), Math.abs((eyes.getZ() >> 4) - z)) <= world.getSimulationDistance() && world.getChunkManager().getWorldChunk(x, z) != null;
    }

    // ---------------------------------------------------------------- the lock screen

    /** Room for as many as fit there: two, but only one with a song, and none if there's also something new. */
    List<Going> cards() {
        boolean song = phone.player().shows();
        if (song && !phone.notices.all().isEmpty()) return List.of();
        List<Going> on = new ArrayList<>();
        for (Going one : lives.values()) if (one.on() && on.size() < (song || !phone.notices.all().isEmpty() ? 1 : 2)) on.add(one);
        return on;
    }

    /** Whether it's one of those, so the island only has the lock and doesn't say it twice. */
    boolean carded(Island.Live live) {
        return live instanceof Going one && cards().contains(one);
    }

    /** How high they are together. */
    float room() {
        float high = 0;
        for (Going one : cards()) high += one.tall() + 2 + 1.5F;
        return high;
    }

    void cards(Canvas c, float from) {
        float y = from;
        for (Going one : cards()) {
            one.card(c, phone, Shade.CARD_X, y, Shade.CARD_WIDE);
            y += one.tall() + 2 + 1.5F;
        }
    }
}
