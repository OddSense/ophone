package com.studiobing.ophone;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Util;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * The flashlight: where its light comes from, where it goes, and what's in it. It's a real cone of light on everything it reaches, and the dark next to it
 * stays dark. Only this player sees it, and none of the world's own light changes, because then the blocks around the player would have to be built again
 * with every step.
 */
public final class Beam {
    /** How far it gets, in blocks. */
    static final float FAR = 30;
    /** Half as wide as the cone is, in radians. */
    private static final float WIDE = 0.8F, SPOT = 0.3F;
    private final Phone phone;
    private @Nullable Glow glow;
    /** How much of it is on, and where it points, which is a little late like everything in a hand. */
    private float strong;
    private final Vector3f aim = new Vector3f(0, 0, 1);
    private Vec3d from = Vec3d.ZERO;
    /** Seen from outside, it could reach around corners, so there it ends at whatever it hits. */
    private float reach = FAR;
    private long last;
    private @Nullable Matrix4f projection;

    Beam(Phone phone) {
        this.phone = phone;
    }

    boolean shines() {
        return strong > 0;
    }

    Vec3d from() {
        return from;
    }

    void tick() {
        // The blocks take a lot of memory, so they're gone a moment after it's off.
        if (glow != null && strong == 0 && Util.getMeasuringTimeMs() - last > 15_000) {
            glow.close();
            glow = null;
        }
    }

    void leave() {
        strong = 0;
        if (glow != null) glow.close();
        glow = null;
    }

    /** Where it is for this picture. */
    private boolean follow(MinecraftClient client) {
        long now = Util.getMeasuringTimeMs();
        boolean on = phone.look().flashlight && client.player != null && !client.player.isSpectator();
        float seconds = Math.min((now - last) / 1000F, 0.1F);
        if (strong == 0 && !on) return false;
        boolean fresh = strong == 0;
        last = now;
        strong = Phone.toward(strong, on ? 1 : 0, seconds * 22);
        if (strong == 0 || client.player == null) return false;
        Camera camera = client.gameRenderer.getCamera();
        float part = client.getRenderTickCounter().getTickProgress(true);
        Vec3d look = client.player.getRotationVec(part);
        Vec3d eyes = camera.isThirdPerson() ? client.player.getCameraPosVec(part) : camera.getCameraPos();
        // It's in the hand that isn't used for anything else.
        float side = client.options.getMainArm().getValue() == net.minecraft.util.Arm.RIGHT ? -1 : 1, yaw = client.player.getYaw(part) * MathHelper.RADIANS_PER_DEGREE;
        from = eyes.add(-MathHelper.cos(yaw) * 0.3 * side, -0.28, -MathHelper.sin(yaw) * 0.3 * side);
        // It's held next to the eyes, but points at what they look at.
        Vec3d at = eyes.add(look.multiply(9)).subtract(from).normalize();
        Vector3f to = new Vector3f((float) at.x, (float) at.y, (float) at.z);
        aim.lerp(to, fresh || aim.dot(to) < 0 ? 1 : 1 - (float) Math.exp(-seconds * 20)).normalize();
        reach = FAR;
        if (camera.isThirdPerson() && client.world != null) {
            HitResult hit = client.world.raycast(new RaycastContext(eyes, eyes.add(look.multiply(FAR)), RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, client.player));
            if (hit.getType() != HitResult.Type.MISS) reach = Math.min(FAR, (float) hit.getPos().distanceTo(from) * 1.35F + 2);
        }
        return true;
    }

    // ---------------------------------------------------------------- on the blocks

    /** Before water and glass, so what's behind them is lit too. A shader pack has its own way to draw all of that, and gets the light on top of it at the end. */
    void between() {
        if (!packed()) shine(false);
    }

    /** The world is done, but not the hand in front of it. */
    public void after() {
        shine(packed());
    }

    /** Remembers how the world is drawn, which nobody can be asked about later. */
    public void drawn(Matrix4f projection) {
        this.projection = projection == null ? null : new Matrix4f(projection);
    }

    /** @param all or only what couldn't be drawn before */
    private void shine(boolean all) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        if (world == null || projection == null) return;
        // Once for each picture.
        if (all || !after) shines = follow(client);
        after = !all && !after;
        if (!shines) return;
        if (glow == null) glow = new Glow();
        var to = client.getFramebuffer();
        Camera camera = client.gameRenderer.getCamera();
        glow.draw(world, camera.getCameraPos(), new Matrix4f().rotation(camera.getRotation().conjugate(new org.joml.Quaternionf())), projection, to.getColorAttachmentView(), to.getDepthAttachmentView(),
            from, aim, reach, strong, all || after, all || !after);
    }

    private boolean shines, after;

    /** A block has changed, so it isn't lit the way it was. */
    public void changed(int x, int y, int z) {
        if (glow != null) glow.scenery.changed(x, y, z);
    }

    // ---------------------------------------------------------------- on everybody

    /** How light somebody is that it falls on, together with the light they're in already. */
    public int on(int light, Vec3d at, float high) {
        if (strong == 0) return light;
        float much = much(at.add(0, high / 2, 0));
        if (much < 0.03F) return light;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return light;
        Vec3d head = at.add(0, high * 0.8, 0);
        if (client.world.raycast(new RaycastContext(from, head, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, client.player)).getType() != HitResult.Type.MISS) return light;
        int block = Math.round(15 * Math.min(1, much * 1.25F));
        return LightmapTextureManager.pack(Math.max(LightmapTextureManager.getBlockLightCoordinates(light), block), LightmapTextureManager.getSkyLightCoordinates(light));
    }

    /** How much of it gets there, if nothing's in the way. */
    float much(Vec3d at) {
        Vector3f way = new Vector3f((float) (at.x - from.x), (float) (at.y - from.y), (float) (at.z - from.z));
        float away = way.length();
        if (away > reach || away < 0.4F) return 0;
        // Whoever is close fills more of it.
        float off = (float) Math.acos(Math.clamp(way.div(away).dot(aim), -1, 1)) - Math.min(0.35F, 0.4F / away);
        float spot = 1 - Math.clamp((off - SPOT / 2) / (SPOT / 2), 0, 1), spill = (1 - Math.clamp((off - SPOT) / (WIDE - SPOT), 0, 1)) * 0.3F;
        return Math.min(1, spot + spill) * Math.clamp((reach - away) / (reach * 0.55F), 0, 1) * strong;
    }

    // ---------------------------------------------------------------- next to shader packs

    private static @Nullable Object iris;
    private static @Nullable Method inUse;

    static {
        try {
            if (FabricLoader.getInstance().isModLoaded("iris")) {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                iris = api.getMethod("getInstance").invoke(null);
                inUse = api.getMethod("isShaderPackInUse");
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            OPhone.LOG.warn("oPhone can't tell whether a shader pack is on", e);
        }
    }

    static boolean packed() {
        try {
            return inUse != null && (boolean) inUse.invoke(iris);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
