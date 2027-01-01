package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MarkerEntity;
import net.minecraft.entity.decoration.InteractionEntity;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Everything a camera saw in one moment: whoever and whatever was there, also behind walls, and which block was where in the picture. Siri answers out of
 * one of these and never out of the world itself, so it knows as much about a photo from last week as about right now.
 */
final class Scene {
    /** How many blocks are looked at across the picture and down. There's always one in the very middle. */
    static final int WIDE = 19, HIGH = 25;
    private static final int MOST = 60;
    private static final double FAR = 160;
    static final double SOLID = 128;

    List<Thing> things = new ArrayList<>();
    /** Every kind of block in the picture once. */
    List<Thing> blocks = new ArrayList<>();
    /** Which of them is where, row after row, or -1 for the sky. Then where that one is in the world, next to the camera. */
    int[] cells = {}, spots = {};
    int fromX, fromY, fromZ;
    @Nullable Thing me;
    @Nullable String biome, dimension, home;
    /** The time in the world, in ticks, and in the real one. */
    long time, when;
    boolean rains, thunders;
    /** Whether the player is in it. */
    boolean selfie;
    /** Whether it's a photo, and not what's there right now. */
    transient boolean photo;

    // ---------------------------------------------------------------- looking

    /** @param kept the shape of the part of it that counts */
    static Scene of(@Nullable Sight sight, float crop, float kept, boolean selfie) {
        Scene to = now(selfie);
        ClientWorld world = MinecraftClient.getInstance().world;
        ClientPlayerEntity me = MinecraftClient.getInstance().player;
        if (world == null || me == null || sight == null) return to;
        List<Entity> all = new ArrayList<>();
        for (Entity one : world.getEntities()) if (counts(one) && one.squaredDistanceTo(sight.eye()) < FAR * FAR) all.add(one);
        all.sort(Comparator.comparingDouble(one -> one.squaredDistanceTo(sight.eye())));
        for (Entity one : all) {
            if (one == me && !selfie || to.things.size() >= MOST) continue;
            Thing thing = one == me ? to.me : Thing.of(one, me);
            place(thing, sight, one, crop, kept);
            // Dropped things and arrows behind a wall aren't worth a word.
            if (thing.seen || thing.kind.lives()) to.things.add(thing);
        }
        to.blocks(world, sight.eye(), (u, v) -> sight.block(u, v, crop, kept, SOLID));
        return to;
    }

    /** One of a picture with another shape than a camera sees at once. Whatever's in it knows its place already, the closest first. */
    static Scene around(Vec3d eye, List<Thing> things, Look look) {
        Scene to = now(false);
        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null) return to;
        to.things.addAll(things);
        to.blocks(world, eye, look);
        return to;
    }

    /** Which block is at a place of the picture, or null for the sky. */
    interface Look {
        @Nullable BlockPos at(float u, float v);
    }

    /** What can be said without looking. */
    private static Scene now(boolean selfie) {
        Scene to = new Scene();
        to.selfie = selfie;
        to.when = System.currentTimeMillis();
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        ClientPlayerEntity me = client.player;
        if (world == null || me == null) return to;
        BlockPos at = me.getBlockPos();
        to.home = Facts.home();
        to.dimension = world.getRegistryKey() == null ? null : world.getRegistryKey().getValue().toString();
        to.biome = world.getBiome(at).getKey().map(key -> key.getValue().toString()).orElse(null);
        to.time = world.getTimeOfDay();
        to.rains = world.isRaining();
        to.thunders = world.isThundering();
        to.me = Thing.of(me, me);
        return to;
    }

    static boolean counts(Entity one) {
        return !(one instanceof DisplayEntity || one instanceof MarkerEntity || one instanceof InteractionEntity || one instanceof ExperienceOrbEntity);
    }

    static Box box(Entity one) {
        float part = MinecraftClient.getInstance().getRenderTickCounter().getTickProgress(true);
        return one.getBoundingBox().offset(one.getLerpedPos(part).subtract(one.getX(), one.getY(), one.getZ()));
    }

    /** Where it is in the picture, and whether anything's in front of it. */
    static void place(Thing thing, Sight sight, Entity one, float crop, float kept) {
        Box box = box(one);
        float[] in = sight.rect(box, crop, kept);
        if (in == null) return;
        thing.left = in[0];
        thing.top = in[1];
        thing.right = in[2];
        thing.bottom = in[3];
        thing.seen = in[0] < 1 && in[1] < 1 && in[2] > 0 && in[3] > 0 && !(one instanceof LivingEntity living && living.isSpectator()) && sight.sees(box, crop, kept);
    }

    private void blocks(ClientWorld world, Vec3d eye, Look look) {
        BlockPos from = BlockPos.ofFloored(eye);
        fromX = from.getX();
        fromY = from.getY();
        fromZ = from.getZ();
        cells = new int[WIDE * HIGH];
        spots = new int[WIDE * HIGH * 3];
        Map<Object, Integer> known = new HashMap<>();
        for (int i = 0; i < cells.length; i++) {
            BlockPos at = look.at((i % WIDE + 0.5F) / WIDE, (i / WIDE + 0.5F) / HIGH);
            cells[i] = -1;
            if (at == null) continue;
            BlockState state = world.getBlockState(at);
            // Signs and spawners look the same and aren't.
            Object key = world.getBlockEntity(at) != null ? at : state;
            Integer which = known.get(key);
            if (which == null) {
                known.put(key, which = blocks.size());
                blocks.add(block(world, at, eye));
            }
            cells[i] = which;
            spots[i * 3] = at.getX() - fromX;
            spots[i * 3 + 1] = at.getY() - fromY;
            spots[i * 3 + 2] = at.getZ() - fromZ;
        }
    }

    /** One that's really there, with how light it is on it. */
    static Thing block(ClientWorld world, BlockPos at, Vec3d eye) {
        Thing block = Thing.of(world, at, world.getBlockState(at));
        block.seen = true;
        block.far = (float) Vec3d.ofCenter(at).distanceTo(eye);
        block.light(world);
        return block;
    }

    // ---------------------------------------------------------------- what's where

    /** The block at a place of the picture, or null for the sky. */
    @Nullable Thing block(float u, float v) {
        if (cells.length < WIDE * HIGH || blocks.isEmpty()) return null;
        int at = Math.clamp((int) (v * HIGH), 0, HIGH - 1) * WIDE + Math.clamp((int) (u * WIDE), 0, WIDE - 1);
        if (cells[at] < 0 || cells[at] >= blocks.size()) return null;
        Thing block = blocks.get(cells[at]);
        double x = fromX + spots[at * 3], y = fromY + spots[at * 3 + 1], z = fromZ + spots[at * 3 + 2];
        if (block.x == x && block.y == y && block.z == z) return block;
        Thing same = GSON.fromJson(GSON.toJson(block), Thing.class);
        same.x = x;
        same.y = y;
        same.z = z;
        same.far = (float) Math.sqrt((x - fromX) * (x - fromX) + (y - fromY) * (y - fromY) + (z - fromZ) * (z - fromZ));
        return same;
    }

    /** What's at a place of the picture: somebody or something in front of the block there, or that block. */
    @Nullable Thing at(float u, float v) {
        Thing block = block(u, v), best = null;
        for (Thing one : things) {
            if (!one.seen || one.invisible && one.gear().isEmpty() || one.from(u, v) > 0.012F || block != null && one.far > block.far + 1.5F) continue;
            if (best == null || one.far < best.far) best = one;
        }
        return best != null ? best : block;
    }

    /** How many different blocks like these are in the picture. It's at least as many. */
    int count(Predicate<Thing> which) {
        java.util.Set<Long> all = new java.util.HashSet<>();
        for (int i = 0; i < cells.length; i++) if (cells[i] >= 0 && cells[i] < blocks.size() && which.test(blocks.get(cells[i]))) all.add(BlockPos.asLong(spots[i * 3], spots[i * 3 + 1], spots[i * 3 + 2]));
        return all.size();
    }

    /** The place in the picture where a block like that is, closest to the middle, or null. */
    float @Nullable [] where(Thing block) {
        int which = blocks.indexOf(block);
        float[] best = null;
        double least = 9;
        for (int i = 0; i < cells.length; i++) {
            if (which < 0 || cells[i] != which) continue;
            float u = (i % WIDE + 0.5F) / WIDE, v = (i / WIDE + 0.5F) / HIGH;
            double far = Math.hypot((u - 0.5) * Photos.SHAPE, v - 0.5);
            if (far >= least) continue;
            least = far;
            best = new float[]{u, v};
        }
        return best;
    }

    // ---------------------------------------------------------------- in a file

    private static final Gson GSON = new Gson();
    private static final JsonObject BLANK = GSON.toJsonTree(new Thing()).getAsJsonObject(), EMPTY = GSON.toJsonTree(new Thing.Stack()).getAsJsonObject();

    /** Without everything that nobody has changed, as most things aren't on fire. */
    private static void trim(JsonElement all) {
        if (all instanceof JsonArray list) list.forEach(Scene::trim);
        if (!(all instanceof JsonObject one)) return;
        for (String key : List.copyOf(one.keySet())) trim(one.get(key));
        JsonObject like = one.has("kind") ? BLANK : one.has("magic") || one.has("count") ? EMPTY : null;
        if (like == null) return;
        for (String key : List.copyOf(one.keySet())) if (!key.equals("kind") && !key.equals("count") && one.get(key).equals(like.get(key))) one.remove(key);
    }

    static Path file(Path folder, Path photo) {
        return folder.resolve(photo.getFileName() + ".json");
    }

    /** Never on the game's own thread. */
    void write(Path folder, Path photo) {
        try {
            JsonElement all = GSON.toJsonTree(this);
            trim(all);
            Files.createDirectories(folder);
            Path to = file(folder, photo), next = to.resolveSibling(to.getFileName() + ".new");
            Files.writeString(next, GSON.toJson(all));
            Files.move(next, to, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't remember what's in a photo", e);
        }
    }

    static @Nullable Scene read(Path folder, Path photo) {
        Path file = file(folder, photo);
        if (!Files.isRegularFile(file)) return null;
        try {
            Scene scene = GSON.fromJson(Files.readString(file), Scene.class);
            if (scene == null) return null;
            scene.photo = true;
            scene.mend();
            return scene;
        } catch (IOException | JsonParseException e) {
            OPhone.LOG.warn("oPhone doesn't know what's in a photo anymore: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /** Somebody could have changed the file. */
    private void mend() {
        if (things == null) things = new ArrayList<>();
        if (blocks == null) blocks = new ArrayList<>();
        if (cells == null || cells.length != WIDE * HIGH || spots == null || spots.length != cells.length * 3) cells = spots = new int[0];
        things.removeIf(one -> one == null || one.kind == null || one.id == null || one.name == null);
        // One that's missing would move all others to the wrong places.
        for (Thing one : blocks) if (one == null || one.kind != Thing.Kind.BLOCK || one.id == null || one.name == null) cells = spots = new int[0];
        if (cells.length == 0) blocks.clear();
        for (List<Thing> all : List.of(things, blocks, me == null ? List.<Thing>of() : List.of(me))) for (Thing one : all) {
            if (one.worn == null) one.worn = new ArrayList<>();
            if (one.effects == null) one.effects = new ArrayList<>();
            one.worn.removeIf(java.util.Objects::isNull);
            one.effects.removeIf(java.util.Objects::isNull);
        }
    }

    /** The same after the photo was edited: everything is where it's now, and what was cut off isn't in it anymore. */
    Scene edited(Edit edit, float shape) {
        Scene to = new Scene();
        to.me = me;
        to.biome = biome;
        to.dimension = dimension;
        to.home = home;
        to.time = time;
        to.when = when;
        to.rains = rains;
        to.thunders = thunders;
        to.selfie = selfie;
        to.photo = photo;
        to.fromX = fromX;
        to.fromY = fromY;
        to.fromZ = fromZ;
        to.blocks = blocks;
        float[] at = new float[2];
        if (cells.length > 0) {
            to.cells = new int[cells.length];
            to.spots = new int[spots.length];
            for (int i = 0; i < cells.length; i++) {
                edit.from((i % WIDE + 0.5F) / WIDE, (i / WIDE + 0.5F) / HIGH, shape, at);
                int from = Math.clamp((int) (at[1] * HIGH), 0, HIGH - 1) * WIDE + Math.clamp((int) (at[0] * WIDE), 0, WIDE - 1);
                to.cells[i] = cells[from];
                System.arraycopy(spots, from * 3, to.spots, i * 3, 3);
            }
        }
        for (Thing one : things) {
            Thing now = GSON.fromJson(GSON.toJson(one), Thing.class);
            float left = 9, top = 9, right = -9, bottom = -9;
            for (int i = 0; i < 4; i++) {
                edit.to(i % 2 == 0 ? one.left : one.right, i < 2 ? one.top : one.bottom, shape, at);
                left = Math.min(left, at[0]);
                right = Math.max(right, at[0]);
                top = Math.min(top, at[1]);
                bottom = Math.max(bottom, at[1]);
            }
            now.left = left;
            now.top = top;
            now.right = right;
            now.bottom = bottom;
            now.seen = one.seen && left < 1 && top < 1 && right > 0 && bottom > 0;
            to.things.add(now);
        }
        return to;
    }

    /** What a ray hits, if it's a block. */
    static @Nullable BlockPos hit(@Nullable BlockHitResult hit) {
        return hit == null || hit.getType() != HitResult.Type.BLOCK ? null : hit.getBlockPos();
    }
}
