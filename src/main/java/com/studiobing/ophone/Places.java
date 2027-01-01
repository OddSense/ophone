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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    private static final String NUMBER = "([+-]?\\d{1,8}(?:\\.\\d{1,12})?)", NEXT = "(?:\\s*[,;/]\\s*|\\s+)", IS = "\\s*[:=]?\\s*";
    private static final Pattern FLAT = Pattern.compile("(?:xz?" + IS + ")?" + NUMBER + NEXT + "(?:z" + IS + ")?" + NUMBER, Pattern.CASE_INSENSITIVE),
        HIGH = Pattern.compile("(?:x(?:yz)?" + IS + ")?" + NUMBER + NEXT + "(?:y" + IS + ")?" + NUMBER + NEXT + "(?:z" + IS + ")?" + NUMBER, Pattern.CASE_INSENSITIVE);
    /** How far the world goes to every side, and how high anything in it could ever be. */
    private static final int WORLD = 30_000_000, TOP = 2032;

    /** Whether it could still become one, so it's no mistake yet. */
    static boolean typing(String text) {
        return text.strip().matches("(?i)[-+\\u2212\\d.,;/:=xyz\\s]*") && Places.typed(text + " 0", Pin.OVERWORLD) != null;
    }

    /** The place that somebody has typed the numbers of, like "120 -340", "120, 64, -340" or "X: 120 Z: -340", or null if they're something else. */
    static @Nullable Place typed(String text, String world) {
        String clean = text.strip().replace('\u2212', '-');
        Pin pin = Pin.read(clean);
        if (pin != null) return pin.place(pin.name() == null ? Canvas.say("dropped_pin") : pin.name());
        Matcher high = HIGH.matcher(clean), flat = FLAT.matcher(clean);
        boolean three = high.matches();
        if (!three && !flat.matches()) return null;
        Matcher found = three ? high : flat;
        double x = Double.parseDouble(found.group(1)), z = Double.parseDouble(found.group(three ? 3 : 2)), y = three ? Double.parseDouble(found.group(2)) : 0;
        if (Math.abs(x) > WORLD || Math.abs(z) > WORLD || Math.abs(y) > TOP) return null;
        return new Place(Canvas.say("dropped_pin"), world, (int) Math.floor(x), (int) Math.floor(z), three ? (int) Math.floor(y) : null);
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int THERE = 5;
    private final Phone phone;
    final Guides guides;
    private List<Place> all = new ArrayList<>();
    private @Nullable Path file;
    private @Nullable Place target;

    Places(Phone phone) {
        this.phone = phone;
        guides = new Guides(phone);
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
        guides.renamed(place, name);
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
        guides.enter(world);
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
