package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Formatting;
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
        /** What the server or the world was called. The first photos don't know that. */
        @Nullable String home;
        int x, y, z;
        /** Players who were in front of the camera. */
        List<String> with = new ArrayList<>();
        /** Who can really be seen in it, and where, before it was edited. */
        List<Bit.Tag> seen = new ArrayList<>();
        /** How wide it is for its height, before it was edited. */
        float shape = Photos.SHAPE;
        boolean selfie, screen, imported, loved;
        /** Put together in Clips, and only out of things from the game. */
        boolean made;
        float zoom = 1;
        /** Only for a portrait, a slow video, and a panorama, which knows how many degrees it goes around. */
        @Nullable Portrait portrait;
        @Nullable Slow slow;
        float around;
        boolean lapse;
        /** Only for a Live Photo: what it does with what happened around it, and when in there it was taken, in milliseconds. */
        @Nullable Motion live;
        int still;
        /** Of a video, in milliseconds, or 0. */
        int length;
        int width, height;
        /** When it was thrown away, or 0. */
        long deleted;
        List<String> albums = new ArrayList<>();
        /** What it was changed to, as long as the one from before is still there. */
        @Nullable Edit edit;
        /** Everything the camera saw, on its way to a file of its own. It's never sent to anybody. */
        transient @Nullable Scene scene;

        /** What's written under it, or nothing without a place. For old ones that's still where in the world it was. */
        String place() {
            return home != null ? home : biome();
        }

        private String biome() {
            return biome == null ? "" : name("biome", biome);
        }

        /** Whether anything's known about where it was. */
        boolean placed() {
            return home != null || biome != null;
        }

        /** Whether all of it was made in the game: with the phone's camera, or out of what that has made. */
        boolean game() {
            return (dimension != null || made) && !imported && !screen;
        }

        /** Who can be seen, and where they are now that it's edited. Whoever was cut off isn't in it anymore. */
        List<Bit.Tag> tags() {
            if (edit == null || edit.plain()) return List.copyOf(seen);
            List<Bit.Tag> all = new ArrayList<>();
            float[] to = new float[2];
            for (Bit.Tag one : seen) {
                if (one.placed()) {
                    edit.to(one.x(), one.y(), shape, to);
                    if (to[0] < 0 || to[0] > 1 || to[1] < 0 || to[1] > 1) continue;
                    all.add(one.at(to[0], to[1]));
                } else all.add(one);
            }
            return all;
        }

        private static String name(String kind, String id) {
            Identifier found = Identifier.tryParse(id);
            return found == null ? id : net.minecraft.text.Text.translatable(found.toTranslationKey(kind)).getString();
        }

        String world() {
            if (dimension == null) return "";
            return words(dimension.substring(dimension.indexOf(':') + 1));
        }

        /** The name of something in the game as ordinary words. */
        static String words(String path) {
            StringBuilder name = new StringBuilder();
            for (String word : path.replace('_', ' ').split(" ")) if (!word.isEmpty()) name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            return name.toString();
        }

        /** Whether it's about these words, all of them small. */
        boolean has(String words) {
            String all = (place() + " " + (home == null ? "" : biome() + " ") + world() + " " + String.join(" ", with) + " " + String.join(" ", albums)).toLowerCase(java.util.Locale.ROOT);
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
            if (fact.seen == null) fact.seen = new ArrayList<>();
            fact.seen.removeIf(one -> one == null || !one.fine());
            if (fact.edit != null) fact.edit.mended();
            if (fact.portrait != null && !fact.portrait.fine()) fact.portrait = null;
            if (fact.slow != null && !fact.slow.fine()) fact.slow = null;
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

    /** What the server or the world that the player's in is called in the game's own lists, or null in none. */
    static @Nullable String home() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getServer() != null) return named(client.getServer().getSaveProperties().getLevelName());
        ServerInfo server = client.getCurrentServerEntry();
        if (server == null) return null;
        String name = named(server.name);
        // Nobody has named one that was only joined by its address.
        return name == null || name.equals(I18n.translate("selectServer.defaultName")) ? named(server.address) : name;
    }

    private static @Nullable String named(@Nullable String name) {
        String clean = name == null ? "" : Formatting.strip(name).strip();
        return clean.isEmpty() ? null : clean;
    }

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
        fact.home = home();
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
