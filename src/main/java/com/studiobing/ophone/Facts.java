package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the phone knows about its photos: where each was taken, who was there, and what the player did with it. It's in a file next to them. */
final class Facts {
    static final class Fact {
        /** By the names the game has for them, like "minecraft:plains". */
        @Nullable String biome, dimension;
        int x, y, z;
        /** Players who were in front of the camera. */
        List<String> with = new ArrayList<>();
        boolean selfie, screen, imported, loved;
        float zoom = 1;
        /** Of a video, in milliseconds, or 0. */
        int length;
        int width, height;
        /** When it was thrown away, or 0. */
        long deleted;
        List<String> albums = new ArrayList<>();
        /** What it was changed to, as long as the one from before is still there. */
        @Nullable Edit edit;

        /** What's written under it, or nothing without a place. */
        String place() {
            return biome == null ? "" : name("biome", biome);
        }

        private static String name(String kind, String id) {
            Identifier found = Identifier.tryParse(id);
            return found == null ? id : net.minecraft.text.Text.translatable(found.toTranslationKey(kind)).getString();
        }

        String world() {
            if (dimension == null) return "";
            String path = dimension.substring(dimension.indexOf(':') + 1).replace('_', ' ');
            StringBuilder name = new StringBuilder();
            for (String word : path.split(" ")) if (!word.isEmpty()) name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            return name.toString();
        }

        /** Whether it's about these words, all of them small. */
        boolean has(String words) {
            String all = (place() + " " + world() + " " + String.join(" ", with) + " " + String.join(" ", albums)).toLowerCase(java.util.Locale.ROOT);
            return all.contains(words);
        }
    }

    private static final class Saved {
        Map<String, Fact> photos = new HashMap<>();
        List<String> albums = new ArrayList<>();
    }

    private static final Fact NOTHING = new Fact();
    private final Path file;
    private Saved saved = new Saved();

    Facts(Path folder) {
        file = folder.resolve("photos.json");
    }

    /** Never on the game's own thread, except for tests. */
    void read() {
        Saved read = Kept.read(file, Saved.class);
        if (read == null) return;
        if (read.photos == null) read.photos = new HashMap<>();
        if (read.albums == null) read.albums = new ArrayList<>();
        read.albums.removeIf(one -> one == null || one.isBlank());
        read.photos.values().removeIf(java.util.Objects::isNull);
        for (Fact fact : read.photos.values()) {
            if (fact.with == null) fact.with = new ArrayList<>();
            if (fact.albums == null) fact.albums = new ArrayList<>();
            if (fact.edit != null) fact.edit.mended();
        }
        synchronized (this) {
            saved = read;
        }
    }

    synchronized void write() {
        Kept.write(file, saved);
    }

    /** One to look at. Whatever's known of it, or that nothing is. */
    synchronized Fact of(Path photo) {
        return saved.photos.getOrDefault(photo.getFileName().toString(), NOTHING);
    }

    /** One to change. */
    synchronized Fact mine(Path photo) {
        return saved.photos.computeIfAbsent(photo.getFileName().toString(), name -> new Fact());
    }

    synchronized void put(Path photo, Fact fact) {
        saved.photos.put(photo.getFileName().toString(), fact);
    }

    synchronized void forget(Path photo) {
        saved.photos.remove(photo.getFileName().toString());
    }

    synchronized List<String> albums() {
        return List.copyOf(saved.albums);
    }

    synchronized void album(String name, boolean there) {
        if (there) {
            if (!saved.albums.contains(name)) saved.albums.add(name);
            return;
        }
        saved.albums.remove(name);
        for (Fact fact : saved.photos.values()) fact.albums.remove(name);
    }

    // ---------------------------------------------------------------- a new one

    /** Where the player is right now, and who's in front of them. Only on the game's own thread. */
    static Fact here(boolean selfie, float zoom) {
        Fact fact = new Fact();
        fact.selfie = selfie;
        fact.zoom = zoom;
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        if (client.player == null || world == null) return fact;
        BlockPos at = client.player.getBlockPos();
        fact.x = at.getX();
        fact.y = at.getY();
        fact.z = at.getZ();
        fact.dimension = world.getRegistryKey() == null ? null : world.getRegistryKey().getValue().toString();
        fact.biome = world.getBiome(at).getKey().map(key -> key.getValue().toString()).orElse(null);
        Vec3d eyes = client.player.getEyePos(), look = client.player.getRotationVector().multiply(selfie ? -1 : 1);
        for (var other : world.getPlayers()) {
            if (other == client.player || other.isInvisible()) continue;
            Vec3d to = other.getEyePos().subtract(eyes);
            // With a selfie the others are next to the player too.
            if (to.length() < 40 && (to.length() < 3 && selfie || to.normalize().dotProduct(look) > 0.8)) fact.with.add(other.getGameProfile().name());
        }
        return fact;
    }
}
