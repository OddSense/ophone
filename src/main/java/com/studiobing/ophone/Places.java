package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The places the player has saved in this world, and the one they're on their way to. */
final class Places {
    /**
     * @param world the name of the dimension
     * @param y how high it is, or null if nobody knows
     */
    record Place(String name, String world, int x, int z, @Nullable Integer y) {
        Place(String name, String world, int x, int z) {
            this(name, world, x, z, null);
        }

        Place named(String name) {
            return new Place(name.strip(), world, x, z, y);
        }

        /** The numbers of it. */
        String at() {
            return x + ", " + (y == null ? "" : y + ", ") + z;
        }

        double far(double fromX, double fromZ) {
            return Math.hypot(x + 0.5 - fromX, z + 0.5 - fromZ);
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int THERE = 5;
    private final Phone phone;
    private List<Place> all = new ArrayList<>();
    private @Nullable Path file;
    private @Nullable Place target;

    Places(Phone phone) {
        this.phone = phone;
    }

    List<Place> all() {
        return all;
    }

    void add(Place place) {
        all.add(place);
        save();
    }

    void remove(Place place) {
        all.remove(place);
        save();
    }

    void rename(Place place, String name) {
        int at = all.indexOf(place);
        if (at < 0 || name.isBlank()) return;
        all.set(at, place.named(name));
        save();
    }

    /** Where they died, as long as the game knows. */
    static @Nullable Place death() {
        var player = MinecraftClient.getInstance().player;
        var at = player == null ? null : player.getLastDeathPos().orElse(null);
        return at == null ? null : new Place(Canvas.say("last_death"), at.dimension().getValue().toString(), at.pos().getX(), at.pos().getZ(), at.pos().getY());
    }

    @Nullable Place target() {
        return target;
    }

    void go(@Nullable Place to) {
        target = to;
    }

    void tick(MinecraftClient client) {
        if (target == null || client.player == null || client.world == null || !Atlas.name(client.world).equals(target.world)) return;
        if (target.far(client.player.getX(), client.player.getZ()) > THERE) return;
        Place there = target;
        target = null;
        phone.notices.post(App.MAPS, "arrived", there.name, Canvas.say("arrived"), () -> phone.open(App.MAPS));
    }

    void enter(@Nullable Path world) {
        target = null;
        all = new ArrayList<>();
        file = world == null ? null : world.resolve("places.json");
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            List<Place> read = GSON.fromJson(Files.readString(file), new TypeToken<ArrayList<Place>>() {
            }.getType());
            if (read != null) for (Place one : read) if (one != null && one.name != null && one.world != null) all.add(one);
        } catch (IOException | JsonParseException e) {
            OPhone.LOG.warn("oPhone couldn't read the places", e);
        }
    }

    private void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(all));
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't save the places", e);
        }
    }
}
