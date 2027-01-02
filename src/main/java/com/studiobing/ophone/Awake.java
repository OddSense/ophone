package com.studiobing.ophone;

import com.studiobing.ophone.mixin.LivingEntityAccessor;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;

/**
 * Whoever a phone films moves like everybody else. Mods that make the game faster only move players a little while they aren't on the screen, and on a call
 * that's nearly always the case: their head already is where it should be, but where it was a moment ago stays what it was long before. What's drawn between
 * those two would turn their head all the way from there, twenty times a second. So whatever was left out is made up for here, for the ones who are filmed.
 */
public final class Awake {
    /** For how many ticks after they were last filmed. */
    private static final int WATCHED = 40;

    private static final class Known {
        final LivingEntity who;
        float head, body, swing;
        int age, left = WATCHED;
        /** Whether the game has done all of it itself. */
        boolean whole;

        Known(LivingEntity who) {
            this.who = who;
            keep();
        }

        void keep() {
            head = who.headYaw;
            body = who.bodyYaw;
            swing = who.handSwingProgress;
            age = who.age;
            whole = false;
        }
    }

    private static final Map<LivingEntity, Known> ALL = new HashMap<>();

    private Awake() {
    }

    /** Somebody is in the picture. */
    static void filmed(LivingEntity who) {
        Known known = ALL.get(who);
        if (known != null) known.left = WATCHED;
        else {
            ALL.put(who, known = new Known(who));
            // Nobody knows yet since when it's been like that, so they hold still until the next tick.
            if (Math.abs(MathHelper.wrapDegrees(who.headYaw - who.lastHeadYaw)) > 1) {
                who.lastHeadYaw = who.headYaw;
                who.lastBodyYaw = who.bodyYaw;
            }
        }
    }

    /** The game does everything for them this time. Only for those in the player's own world. */
    public static void whole(LivingEntity who) {
        if (ALL.isEmpty()) return;
        Known known = ALL.get(who);
        if (known != null) known.whole = true;
    }

    /** Once a tick, after everybody has moved. */
    static void tick() {
        if (ALL.isEmpty()) return;
        ALL.values().removeIf(known -> known.left-- <= 0 || known.who.isRemoved());
        for (Known known : ALL.values()) {
            // Nothing moves while the game is paused.
            if (known.who.age != known.age && !known.whole) finish(known);
            known.keep();
        }
    }

    static void clear() {
        ALL.clear();
    }

    private static void finish(Known known) {
        LivingEntity who = known.who;
        who.lastHeadYaw = known.head;
        who.lastBodyYaw = known.body;
        who.lastHandSwingProgress = known.swing;
        turn(who);
        ((LivingEntityAccessor) who).ophone$lean();
        if (!(who instanceof OtherClientPlayerEntity player)) return;
        // Only for other players do legs and capes belong to what's left out.
        player.updateLimbs(false);
        player.getState().tick(new Vec3d(player.lastX, player.lastY, player.lastZ), player.getVelocity());
    }

    /** The body follows the way somebody goes, or their arm, and never stays too far behind the head. */
    private static void turn(LivingEntity who) {
        double x = who.getX() - who.lastX, z = who.getZ() - who.lastZ;
        float to = who.bodyYaw;
        if (x * x + z * z > 0.0025) {
            float way = (float) Math.toDegrees(MathHelper.atan2(z, x)) - 90, off = MathHelper.angleBetween(who.getYaw(), way);
            // Whoever goes backward doesn't turn around.
            to = off > 95 ? way + 180 : way;
        }
        if (who.handSwingProgress > 0) to = who.getYaw();
        who.bodyYaw += MathHelper.wrapDegrees(to - who.bodyYaw) * 0.3F;
        float off = MathHelper.wrapDegrees(who.headYaw - who.bodyYaw), most = 50;
        if (Math.abs(off) > most) who.bodyYaw += off - Math.signum(off) * most;
    }
}
