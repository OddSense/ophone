package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.util.Util;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Who a portrait is of: whoever's closest to the middle of the picture, and everybody right next to them. The game knows where they are, so nobody has to look
 * for faces. Without anybody it's of the thing in the middle. Whoever's invisible isn't noticed, or the camera would give them away.
 */
final class Sitter {
    /** What's in the way of a portrait, or not. */
    enum Trouble {
        NONE, NOBODY, FAR, NEAR;

        String title() {
            return Canvas.say("portrait." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** Somebody has to be this close, in blocks, and not closer than the other. */
    private static final float FAR = 8, NEAR = 0.65F, REACH = 40;
    /** How often to look for somebody, in milliseconds. Where they are is asked for every picture. */
    private static final int LOOKS = 140;
    /** How much of the picture's height the smallest one takes. */
    private static final float DOT = 0.05F;

    private final List<Entity> them = new ArrayList<>();
    private final List<Box> boxes = new ArrayList<>(), others = new ArrayList<>();
    private long looked;
    private boolean selfie, person;
    private float near = 1, far = 1000;
    private float[] rect = {0.3F, 0.2F, 0.7F, 1};
    private Trouble trouble = Trouble.NOBODY;
    /** Nothing's behind or in front of it yet that it could come from. */
    private boolean fresh = true;

    List<Box> them() {
        return boxes;
    }

    /** Blocks that they touch. */
    List<Box> others() {
        return others;
    }

    boolean person() {
        return person;
    }

    /** @param light only somebody can be in another one */
    Trouble trouble(Portrait.Light light) {
        return trouble != Trouble.NONE ? trouble : !person && light != Portrait.Light.NATURAL ? Trouble.NOBODY : trouble;
    }

    Portrait portrait(Portrait.Style style) {
        return new Portrait(near, far, person, rect[0], rect[1], rect[2], rect[3], style);
    }

    void forget() {
        them.clear();
        fresh = true;
        looked = 0;
    }

    /**
     * For every picture, right before it's needed.
     *
     * @param crop   how much closer it is than what the game has drawn
     * @param zoom   how close it is to what the player sees, as somebody farther away is fine then
     * @param before how long ago the last one was, in seconds
     */
    void look(@Nullable Sight sight, float crop, boolean selfie, float zoom, float before) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (sight == null || client.world == null || client.player == null) return;
        long now = Util.getMeasuringTimeMs();
        if (this.selfie != selfie) forget();
        this.selfie = selfie;
        float part = client.getRenderTickCounter().getTickProgress(true);
        them.removeIf(one -> one.isRemoved() || one.isInvisible());
        boolean looks = now - looked >= LOOKS;
        if (looks) {
            looked = now;
            find(client, sight, crop, part);
        }
        boxes.clear();
        for (Entity one : them) boxes.add(body(one, part));
        person = !them.isEmpty() && !(them.getFirst() instanceof ArmorStandEntity);
        float least, most;
        if (them.isEmpty()) {
            others.clear();
            float middle = thing(client, sight);
            least = middle * 0.93F;
            most = middle * 1.07F + 0.15F;
            trouble = selfie ? Trouble.NOBODY : middle > FAR * Math.max(1, zoom) ? Trouble.FAR : middle < NEAR ? Trouble.NEAR : Trouble.NONE;
            if (selfie || middle > REACH) most = 1000;
        } else {
            least = 1000;
            most = 0.1F;
            float close = 1000;
            float[] all = null;
            for (Box one : boxes) {
                float[] away = away(sight, one), at = sight.rect(one, crop, Photos.SHAPE);
                least = Math.min(least, away[0]);
                most = Math.max(most, away[1]);
                close = Math.min(close, (away[0] + away[1]) / 2);
                if (at != null) all = all == null ? at : new float[]{Math.min(all[0], at[0]), Math.min(all[1], at[1]), Math.max(all[2], at[2]), Math.max(all[3], at[3])};
            }
            if (all != null) rect = all;
            trouble = close > FAR * Math.max(1, zoom) && !selfie ? Trouble.FAR : close < NEAR && !selfie ? Trouble.NEAR : Trouble.NONE;
            if (looks) others(client.world);
            if (selfie) {
                // The arm that holds the phone belongs to them, up to the lens.
                Box self = boxes.getFirst();
                boxes.add(new Box(sight.eye(), new Vec3d(self.getCenter().x, self.maxY - 0.45, self.getCenter().z)).expand(0.3));
                least = 0.05F;
            }
        }
        least = Math.max(0.05F, least);
        most = Math.max(least + 0.02F, most);
        // It goes from one to the other, like a lens does.
        float step = fresh ? 1 : 1 - (float) Math.exp(-before * 11);
        fresh = false;
        near = 1 / (1 / near + (1 / least - 1 / near) * step);
        far = 1 / (1 / far + (1 / most - 1 / far) * step);
        if (far < near) far = near;
    }

    /** All of somebody, with the arms, which stick out of the box that the game has for them. */
    private static Box body(Entity one, float part) {
        Box box = one.getBoundingBox().offset(one.getLerpedPos(part).subtract(one.getEntityPos()));
        double side = Math.max(0.3, one.getWidth() * 0.25);
        return new Box(box.minX - side, box.minY + 0.012, box.minZ - side, box.maxX + side, box.maxY + 0.22, box.maxZ + side);
    }

    /** How far ahead the closest and the farthest corner is. */
    private static float[] away(Sight sight, Box box) {
        Matrix4f all = new Matrix4f(sight.through()).mul(sight.turned());
        float[] to = {1000, -1000};
        for (int i = 0; i < 8; i++) {
            Vector4f at = all.transform(new Vector4f((float) (((i & 1) == 0 ? box.minX : box.maxX) - sight.eye().x), (float) (((i & 2) == 0 ? box.minY : box.maxY) - sight.eye().y), (float) (((i & 4) == 0 ? box.minZ : box.maxZ) - sight.eye().z), 1));
            to[0] = Math.min(to[0], at.w);
            to[1] = Math.max(to[1], at.w);
        }
        return to;
    }

    private void find(MinecraftClient client, Sight sight, float crop, float part) {
        Entity best = null;
        float closest = 9;
        List<Entity> all = new ArrayList<>();
        for (Entity one : client.world.getEntities()) {
            if (!(one instanceof LivingEntity living) || one.isInvisible() || one.isSpectator() || living.isDead() || one == client.player && !selfie) continue;
            if (one.squaredDistanceTo(sight.eye()) > REACH * REACH) continue;
            Box box = body(one, part);
            float[] at = sight.rect(box, crop, Photos.SHAPE);
            if (at == null || at[2] < 0.04F || at[0] > 0.96F || at[3] < 0.04F || at[1] > 0.96F || at[3] - at[1] < DOT) continue;
            if (one != client.player && !sight.sees(box.contract(0.25, 0.1, 0.25), crop, Photos.SHAPE)) continue;
            all.add(one);
            // In a selfie it's always the player. Next to that, the middle counts, and a little how close they are.
            float right = Within.of(0.5F, at[0], at[2]) - 0.5F, down = Within.of(0.45F, at[1], at[3]) - 0.45F, off = (float) Math.hypot(right * Photos.SHAPE, down) + away(sight, box)[0] * 0.012F - (them.contains(one) ? 0.05F : 0);
            if (one == client.player) off = -1;
            if (off < closest) {
                closest = off;
                best = one;
            }
        }
        them.clear();
        if (best == null) return;
        them.add(best);
        float[] away = away(sight, body(best, part));
        float middle = (away[0] + away[1]) / 2;
        for (Entity one : all) {
            if (one == best || them.size() >= Gauge.THEM - 1) continue;
            float[] there = away(sight, body(one, part));
            if (Math.abs((there[0] + there[1]) / 2 - middle) < 0.5F + middle * 0.12F) them.add(one);
        }
    }

    /** The blocks right next to them are in their boxes too. */
    private void others(ClientWorld world) {
        others.clear();
        for (Box one : boxes) {
            for (var shape : world.getBlockCollisions(null, one)) {
                for (Box block : shape.getBoundingBoxes()) {
                    if (others.size() >= Gauge.OTHERS) return;
                    if (block.intersects(one)) others.add(block.expand(0.004));
                }
            }
        }
    }

    /** How far ahead whatever's in the middle is. */
    private static float thing(MinecraftClient client, Sight sight) {
        Vec3d way = sight.way(0.5F, 0.5F, 1, 1);
        HitResult hit = client.world.raycast(new RaycastContext(sight.eye(), sight.eye().add(way.multiply(120)), RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.ANY, client.player));
        return hit.getType() == HitResult.Type.MISS ? 1000 : (float) Math.max(0.05, hit.getPos().distanceTo(sight.eye()));
    }
}
