package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Bit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Takes a panorama while the player turns their head: the small picture that grows along its line, the arrow at its end, and what to do better. It also
 * remembers who and what went by on the way, so a panorama can be asked about like any other photo.
 */
final class Sweep implements AutoCloseable {
    static final float BAND = 14.3F, LEFT = Canvas.X + 4;
    private static final float ARROW = 5.6F;
    private static final double TURN = Math.PI * 2;
    /** Faster than this, in radians a second, it's hard to stay on the line. */
    private static final double FAST = 1.9;
    /** How often to look who's there, in milliseconds. */
    private static final int LOOKS = 120;

    /** What the player should do about it. */
    enum Hint {
        TURN, LINE, SLOW, BACK;

        String title() {
            return Canvas.say("pano." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** Somebody or something that went by, which way it was, and how far that was from the middle. */
    private record Passed(Thing thing, double from, double to, float low, float high) {
    }

    private record Met(Bit.Tag who, double way, float up, double off) {
    }

    boolean right = true;
    private @Nullable Panorama canvas;
    /** The way the player looked at first and looks now, and where the next part starts, all without ever jumping back to zero. */
    private double start, now, edge, half, looked;
    private float level, up, low = -0.7F, high = 0.7F;
    /** How much of that shows in the band: what there is at the edges too, which is a little less than in the middle. */
    private float under = -0.65F, over = 0.65F;
    private double speed;
    private boolean lost;
    private long before, lookedAt;
    private Vec3d eye = Vec3d.ZERO;
    private Facts.@Nullable Fact fact;
    private final Map<Integer, Passed> passed = new HashMap<>();
    private final Map<UUID, Met> met = new HashMap<>();

    boolean runs() {
        return canvas != null;
    }

    /** How far around it goes by now, in degrees. */
    double around() {
        return canvas == null ? 0 : Math.toDegrees(Math.abs(edge - start) + 2 * half);
    }

    private static double yaw(Vec3d way) {
        return Math.atan2(-way.x, way.z);
    }

    private static float up(Vec3d way) {
        return (float) (way.y / Math.max(1e-4, Math.hypot(way.x, way.z)));
    }

    /** The same way, as close as possible to another one. */
    private static double close(double angle, double to) {
        return angle + Math.round((to - angle) / TURN) * TURN;
    }

    private static Matrix4f all(Sight sight) {
        return new Matrix4f(sight.through()).mul(sight.turned());
    }

    /** Half as wide as the piece it starts and ends with. */
    private static double half(Sight sight) {
        return Math.min(0.42, Math.atan(Photos.SHAPE / Math.abs(sight.through().m11())) * 0.8);
    }

    private void size(Matrix4f all, float[] range) {
        low = Math.max(-3.2F, range[0]);
        high = Math.min(3.2F, range[1]);
        float[] first = Panorama.range(all, edge - half), last = Panorama.range(all, edge + half);
        under = low;
        over = high;
        for (float[] one : new float[][]{first, last}) {
            if (one == null) continue;
            under = Math.max(under, one[0]);
            over = Math.min(over, one[1]);
        }
        if (over - under < 0.05F) {
            under = low;
            over = high;
        }
    }

    // ---------------------------------------------------------------- taking it

    void begin(Viewfinder finder, Facts.Fact fact) {
        Sight sight = finder.sight();
        GpuTextureView color = finder.seen();
        if (canvas != null || sight == null || color == null) return;
        Vec3d way = sight.way(0.5F, 0.5F, 1, 1);
        Matrix4f all = all(sight);
        start = now = edge = yaw(way);
        float[] range = Panorama.range(all, start);
        // Straight up or down there's nothing to go around.
        if (range == null || Math.abs(up(way)) > 2.2F) return;
        this.fact = fact;
        eye = sight.eye();
        level = up = up(way);
        half = half(sight);
        size(all, range);
        canvas = new Panorama(color.texture().getHeight(0) / 2F * Math.abs(sight.through().m11()), right ? start - half : start + half - TURN, low, high);
        passed.clear();
        met.clear();
        lost = false;
        speed = 0;
        before = Util.getMeasuringTimeMs();
        looked = right ? start - half : start + half;
        lookedAt = 0;
        if (right) canvas.add(color, all, start - half, start, 0);
        else canvas.add(color, all, start, start + half, 0);
        look(sight, true);
    }

    /** @return whether that was all of it, so it has to be saved */
    boolean see(Viewfinder finder) {
        Sight sight = finder.sight();
        GpuTextureView color = finder.seen();
        if (canvas == null || sight == null || color == null) return false;
        Vec3d way = sight.way(0.5F, 0.5F, 1, 1);
        long time = Util.getMeasuringTimeMs();
        double was = now, seconds = Math.max(0.001, (time - before) / 1000.0);
        now = close(yaw(way), now);
        up = up(way);
        eye = sight.eye();
        speed += (Math.abs(now - was) / seconds - speed) * Math.min(1, seconds * 6);
        before = time;
        double more = right ? now - edge : edge - now, left = TURN - 2 * half - Math.abs(edge - start), wide = Math.atan(sight.shape() / Math.abs(sight.through().m11())) * 0.9;
        lost = more > wide;
        if (lost || more < 1e-4) return false;
        boolean full = more >= left;
        double to = right ? edge + Math.min(more, left) : edge - Math.min(more, left);
        if (right) canvas.add(color, all(sight), edge, to, 1);
        else canvas.add(color, all(sight), to, edge, -1);
        edge = to;
        look(sight, full);
        // With only a thin line left there's no use in going on.
        return full || canvas.top() - canvas.bottom() < (high - low) * 0.42F;
    }

    /** Ends it with what's still ahead, and brings what it has become. */
    void end(Viewfinder finder, Done done) {
        Sight sight = finder.sight();
        GpuTextureView color = finder.seen();
        Panorama made = canvas;
        Facts.Fact fact = this.fact;
        canvas = null;
        this.fact = null;
        if (made == null || fact == null) return;
        // Only if the player still looks there.
        if (sight != null && color != null && !lost) {
            if (right) made.add(color, all(sight), edge, edge + half, 1);
            else made.add(color, all(sight), edge - half, edge, -1);
            edge += right ? half : -half;
            look(sight, true);
        }
        Panorama.Part part = made.part();
        fact.around = (float) Math.toDegrees(part.to() - part.from());
        fact.shape = (float) part.width() / part.height();
        for (Met one : met.values()) {
            float[] at = part.place(one.way, one.up);
            if (at[0] >= 0 && at[0] <= 1 && at[1] >= 0 && at[1] <= 1 && fact.seen.size() < Bit.Tag.MOST) fact.seen.add(one.who.at(at[0], at[1]));
        }
        fact.scene = scene(part);
        made.take(part, image -> done.done(image, fact));
        made.close();
    }

    interface Done {
        void done(net.minecraft.client.texture.NativeImage image, Facts.Fact fact);
    }

    // ---------------------------------------------------------------- who's there

    /** Looks at everything that came into it since the last time. */
    private void look(Sight sight, boolean now) {
        long time = Util.getMeasuringTimeMs();
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        if (!now && time - lookedAt < LOOKS || world == null || client.player == null) return;
        lookedAt = time;
        double least = Math.min(looked, edge) - 0.05, most = Math.max(looked, edge) + 0.05;
        looked = edge;
        for (Bit.Tag one : sight.players(1, sight.shape(), false)) {
            Vec3d way = sight.way(one.x(), one.y(), 1, sight.shape());
            double at = close(yaw(way), edge), off = Math.abs(at - edge);
            Met known = met.get(one.player());
            // Whoever walks is where they were when it was their turn.
            if (known == null || off < known.off) met.put(one.player(), new Met(one, at, up(way), off));
        }
        for (Entity one : world.getEntities()) {
            if (one == client.player || !Scene.counts(one) || one.squaredDistanceTo(eye) > 160 * 160 || passed.size() >= 60 && !passed.containsKey(one.getId())) continue;
            Box box = Scene.box(one);
            Vec3d middle = box.getCenter().subtract(eye);
            double at = close(yaw(middle), (least + most) / 2);
            if (at < least || at > most) continue;
            double from = 100, to = -100;
            float low = 100, high = -100;
            for (int i = 0; i < 8; i++) {
                Vec3d corner = new Vec3d((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ).subtract(eye);
                double way = close(yaw(corner), at);
                from = Math.min(from, way);
                to = Math.max(to, way);
                low = Math.min(low, up(corner));
                high = Math.max(high, up(corner));
            }
            Thing thing = Thing.of(one, client.player);
            thing.seen = !one.isSpectator() && sight.sees(box, 1, sight.shape());
            if (thing.seen || thing.kind.lives()) passed.put(one.getId(), new Passed(thing, from, to, low, high));
        }
    }

    /** Everything that's in it, for Siri. */
    private Scene scene(Panorama.Part part) {
        List<Thing> things = new ArrayList<>();
        for (Passed one : passed.values()) {
            float[] first = part.place((one.from + one.to) / 2, one.high), last = part.place((one.from + one.to) / 2, one.low);
            float half = (float) ((one.to - one.from) / (part.to() - part.from()) / 2);
            Thing thing = one.thing;
            thing.left = first[0] - half;
            thing.right = first[0] + half;
            thing.top = first[1];
            thing.bottom = last[1];
            thing.seen &= thing.left < 1 && thing.right > 0 && thing.top < 1 && thing.bottom > 0;
            if (thing.seen || thing.kind.lives()) things.add(thing);
        }
        things.sort(java.util.Comparator.comparingDouble(one -> one.far));
        MinecraftClient client = MinecraftClient.getInstance();
        return Scene.around(eye, things, (u, v) -> {
            double way = part.from() + (part.to() - part.from()) * u;
            Vec3d to = new Vec3d(-Math.sin(way), part.high() + (part.low() - part.high()) * v, Math.cos(way)).normalize().multiply(Scene.SOLID);
            return client.world == null || client.player == null ? null : Scene.hit(client.world.raycast(new RaycastContext(eye, eye.add(to), RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.ANY, client.player)));
        });
    }

    // ---------------------------------------------------------------- drawing

    static boolean has(org.joml.Vector2f at, float middle) {
        return Math.abs(at.y - middle) < BAND / 2 + 2;
    }

    Hint hint() {
        if (canvas == null) return Hint.TURN;
        if (lost) return Hint.BACK;
        if (Math.abs(Math.atan(up) - Math.atan(level)) > (Math.atan(high) - Math.atan(low)) * 0.09) return Hint.LINE;
        return speed > FAST ? Hint.SLOW : Hint.TURN;
    }

    /** @param y where its middle is */
    void draw(Canvas c, Viewfinder finder, float y) {
        float wide = Canvas.WIDTH - 8, top = y - BAND / 2;
        c.box(LEFT, top, wide, BAND, 0.7F, 0x8C000000);
        Sight sight = finder.sight();
        GpuTextureView live = finder.seen();
        if (sight == null || live == null) return;
        Matrix4f all = all(sight);
        if (canvas == null) {
            now = edge = yaw(sight.way(0.5F, 0.5F, 1, 1));
            half = half(sight);
            float[] range = Panorama.range(all, now);
            if (range == null) return;
            size(all, range);
        }
        // All the way around is exactly as wide as the line.
        float scale = Math.min(BAND / (over - under), (float) (wide / TURN)), piece = (float) half * scale, done = canvas == null ? 0 : (canvas.right() - canvas.left()) * canvas.width / canvas.dense * scale;
        float tall = (over - under) * scale, first = y - tall / 2;
        if (canvas != null) {
            // Next to it, the canvas is still black.
            float rows = canvas.height / canvas.dense, in = 0.5F / canvas.width;
            c.image(canvas.view(), FilterMode.LINEAR, right ? LEFT : LEFT + wide - done, first, done, tall, 0, canvas.left() + in, (over - canvas.low) / rows, canvas.right() - in, (under - canvas.low) / rows);
        }
        // What comes next is still moving.
        double least = canvas == null ? edge - half : right ? edge : edge - half, most = canvas == null || right ? edge + half : edge;
        float ahead = Math.min(canvas == null ? 2 * piece : piece, wide - done), from = right ? LEFT + done : LEFT + wide - done - ahead;
        if (!lost && ahead > 0.1F) live(c, live, all, least, most, from, first, ahead, tall);
        float end = right ? from + ahead : from;
        arrow(c, end, y, wide);
        c.label(hint().title(), Canvas.MIDDLE, top + BAND + 2.4F, 0.36F);
    }

    /** The part of the picture between two angles. */
    private void live(Canvas c, GpuTextureView picture, Matrix4f all, double least, double most, float x, float y, float wide, float tall) {
        float[] a = place(all, least, over), b = place(all, most, under);
        if (a == null || b == null) return;
        c.image(picture, FilterMode.LINEAR, x, y, wide, tall, 0, Within.of(a[0], 0, 1), Within.of(a[1], 0, 1), Within.of(b[0], 0, 1), Within.of(b[1], 0, 1));
    }

    private static float @Nullable [] place(Matrix4f all, double way, float up) {
        Vector4f at = all.transform(new Vector4f((float) -Math.sin(way), up, (float) Math.cos(way), 0));
        return at.w <= 0.01F ? null : new float[]{at.x / at.w / 2 + 0.5F, at.y / at.w / 2 + 0.5F};
    }

    private void arrow(Canvas c, float end, float y, float wide) {
        int way = right ? 1 : -1;
        float off = canvas == null ? 0 : Within.of((level - up) / (high - low) * BAND * 1.6F, -BAND / 2 + 2.4F, BAND / 2 - 2.4F), tip = end + way * (ARROW + 1.4F), edge = right ? LEFT + wide - 1.5F : LEFT + 1.5F;
        int line = hint() == Hint.LINE ? Canvas.YELLOW : 0xFFFFD60A;
        if ((edge - tip) * way > 1) c.rect(Math.min(tip, edge), y - 0.14F, Math.abs(edge - tip), 0.28F, line);
        // At the very end there's no more room for it.
        if ((edge - tip) * way < 0) tip = edge;
        float back = tip - way * ARROW, middle = y + off, neck = tip - way * ARROW * 0.52F;
        arrow(c, back, neck, tip, middle, way, 0.45F, 0x73000000);
        arrow(c, back, neck, tip, middle, way, 0, Canvas.WHITE);
    }

    private static void arrow(Canvas c, float back, float neck, float tip, float y, int way, float more, int color) {
        float thin = 0.95F + more, head = 2.5F + more * 1.4F;
        c.rect(Math.min(back - way * more, neck), y - thin, Math.abs(neck - back) + more, 2 * thin, color);
        float point = tip + way * more * 1.3F, base = neck - way * more;
        c.shape(way > 0 ? new float[]{base, point, base} : new float[]{base, base, point}, way > 0 ? new float[]{y - head, y, y + head} : new float[]{y - head, y + head, y}, color);
    }

    /** Without keeping any of it. */
    @Override
    public void close() {
        if (canvas != null) canvas.close();
        canvas = null;
        fact = null;
        passed.clear();
        met.clear();
    }
}
