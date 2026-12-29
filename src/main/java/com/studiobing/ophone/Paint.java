package com.studiobing.ophone;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextDrawable;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Identifier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Draws on the phone however it's turned. Everything is part of the on-screen display and not of the world, so no shader pack changes the colors
 * of a video. The display is flat, so places are worked out here, and big pictures are cut into small ones to look right at an angle.
 * <p>
 * Round shapes are made of many small pieces, and the outermost pixel of the window fades out all around them. That's what makes edges smooth,
 * and it needs nothing but the game's own way to draw menus, so it works next to every mod that changes how the game draws.
 */
final class Paint {
    /** About how many of the phone's pixels one piece covers. */
    private static final float PIECE = 9;

    private final Consumer<SimpleGuiElementRenderState> to;
    final Pose pose;
    private final Matrix3f turn;
    private final boolean flat;
    /** From the window's pixels to the ones that menus are measured in. */
    private final float menu;
    private @Nullable Batch open;
    /** Where everything goes that's drawn from now on, for an app that opens out of its icon. */
    private Shift shift = Shift.NONE;
    /** How far behind the glass shapes are. */
    private float depth;

    /** Turned around a middle first, then made larger or smaller, and then moved. */
    record Shift(float x, float y, float size, float middleX, float middleY, float cos, float sin) {
        static final Shift NONE = new Shift(0, 0, 1);

        Shift(float x, float y, float size) {
            this(x, y, size, 0, 0, 1, 0);
        }

        /** Something keeps its middle, but for how far it's moved to the side. */
        static Shift around(float middleX, float middleY, float right, float size, float angle) {
            return new Shift(right + middleX * (1 - size), middleY * (1 - size), size, middleX, middleY, (float) Math.cos(angle), (float) Math.sin(angle));
        }
    }

    Shift shift() {
        return shift;
    }

    void shift(Shift to) {
        if (shift.equals(to)) return;
        finish();
        shift = to;
    }

    void depth(float to) {
        depth = to;
    }

    Paint(DrawContext context, Pose pose) {
        this(context.state::addSimpleElement, pose, 1F / MinecraftClient.getInstance().getWindow().getScaleFactor());
    }

    /** @param menu how large one pixel is in the measure of whatever it's drawn to */
    Paint(Consumer<SimpleGuiElementRenderState> to, Pose pose, float menu) {
        this.to = to;
        this.pose = pose;
        this.menu = menu;
        turn = pose.turn();
        flat = pose.yaw() == 0 && pose.pitch() == 0;
    }

    /** How many of the window's pixels one of the phone's is wide right now. */
    float scale() {
        return pose.scale() * shift.size;
    }

    // ---------------------------------------------------------------- where things are in the window

    private float atX, atY;

    private void place(Shift by, float x, float y, float z) {
        if (by.sin != 0) {
            float right = x - by.middleX, down = y - by.middleY;
            x = by.middleX + right * by.cos - down * by.sin;
            y = by.middleY + right * by.sin + down * by.cos;
        }
        float px = by.x + x * by.size - Pose.WIDTH / 2F, py = by.y + y * by.size - Pose.HEIGHT / 2F;
        float near = Pose.EYE / (Pose.EYE - (turn.m02 * px + turn.m12 * py + turn.m22 * z)) * pose.scale();
        atX = (pose.x() + (turn.m00 * px + turn.m10 * py + turn.m20 * z) * near) * menu;
        atY = (pose.y() + (turn.m01 * px + turn.m11 * py + turn.m21 * z) * near) * menu;
    }

    /** Things that are next to each other and use the same picture are drawn in one go. */
    private static final class Batch implements SimpleGuiElementRenderState {
        private final RenderPipeline pipeline;
        private final TextureSetup setup;
        private float[] places = new float[1024];
        private int[] colors = new int[256];
        private int corners;
        private float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;

        private Batch(RenderPipeline pipeline, TextureSetup setup) {
            this.pipeline = pipeline;
            this.setup = setup;
        }

        private void corner(float x, float y, float u, float v, int color) {
            if (corners == colors.length) {
                colors = Arrays.copyOf(colors, corners * 2);
                places = Arrays.copyOf(places, corners * 8);
            }
            places[corners * 4] = x;
            places[corners * 4 + 1] = y;
            places[corners * 4 + 2] = u;
            places[corners * 4 + 3] = v;
            colors[corners++] = color;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }

        @Override
        public void setupVertices(VertexConsumer vertices) {
            for (int i = 0; i < corners; i++) {
                VertexConsumer one = vertices.vertex(places[i * 4], places[i * 4 + 1], 0);
                if (setup.texure0() != null) one.texture(places[i * 4 + 2], places[i * 4 + 3]);
                one.color(colors[i]);
            }
        }

        @Override
        public RenderPipeline pipeline() {
            return pipeline;
        }

        @Override
        public TextureSetup textureSetup() {
            return setup;
        }

        @Override
        public @Nullable ScreenRect scissorArea() {
            return null;
        }

        @Override
        public ScreenRect bounds() {
            int x = (int) Math.floor(left), y = (int) Math.floor(top);
            return new ScreenRect(x, y, Math.max(1, (int) Math.ceil(right) - x), Math.max(1, (int) Math.ceil(bottom) - y));
        }
    }

    private Batch batch(RenderPipeline pipeline, TextureSetup setup) {
        if (open == null || open.pipeline != pipeline || !open.setup.equals(setup)) {
            finish();
            open = new Batch(pipeline, setup);
        }
        return open;
    }

    private Batch plain() {
        return batch(RenderPipelines.GUI, TextureSetup.empty());
    }

    /** Hands over what's been drawn so far. */
    void finish() {
        if (open != null && open.corners > 0) to.accept(open);
        open = null;
    }

    // ---------------------------------------------------------------- flat pieces, like the ones of the player's arm

    /** A flat piece anywhere on the phone, from three of its corners: top left, top right, and bottom left. */
    record Side(float x, float y, float z, float rightX, float rightY, float rightZ, float downX, float downY, float downZ) {
        static Side front(float x, float y, float width, float height) {
            return new Side(x, y, 0, width, 0, 0, 0, height, 0);
        }
    }

    /** Whether the side faces the player. */
    boolean seen(Side s) {
        place(shift, s.x, s.y, s.z);
        float x = atX, y = atY;
        place(shift, s.x + s.rightX, s.y + s.rightY, s.z + s.rightZ);
        float bx = atX - x, by = atY - y;
        place(shift, s.x + s.downX, s.y + s.downY, s.z + s.downZ);
        return bx * (atY - y) - by * (atX - x) > 0;
    }

    /** Part of a picture, by where it starts and ends in it from 0 to 1. */
    void image(GpuTextureView picture, FilterMode filter, Side side, float u1, float v1, float u2, float v2, int color) {
        quad(batch(RenderPipelines.GUI_TEXTURED, TextureSetup.of(picture, RenderSystem.getSamplerCache().get(filter))), side, u1, v1, u2, v2, color);
    }

    /** A picture without anything see-through in it, even if it says otherwise. */
    void solid(GpuTextureView picture, FilterMode filter, Side side, float u1, float v1, float u2, float v2) {
        quad(batch(RenderPipelines.GUI_OPAQUE_TEX_BG, TextureSetup.of(picture, RenderSystem.getSamplerCache().get(filter))), side, u1, v1, u2, v2, 0xFFFFFFFF);
    }

    /** The light of a picture on top of what's there already, which makes it brighter. */
    void add(GpuTextureView picture, FilterMode filter, Side side, float u1, float v1, float u2, float v2, float much) {
        quad(batch(RenderPipelines.GUI_NAUSEA_OVERLAY, TextureSetup.of(picture, RenderSystem.getSamplerCache().get(filter))), side, u1, v1, u2, v2, 0xFF000000 | Math.round(255 * much) * 0x10101);
    }

    /** Part of a picture, by its own pixels. */
    void image(Identifier picture, int wide, int high, Side side, float u, float v, float width, float height, int color) {
        var texture = MinecraftClient.getInstance().getTextureManager().getTexture(picture);
        image(texture.getGlTextureView(), FilterMode.NEAREST, side, u / wide, v / high, (u + width) / wide, (v + height) / high, color);
    }

    private void quad(Batch to, Side s, float u1, float v1, float u2, float v2, int color) {
        int across = flat ? 1 : pieces(s.rightX, s.rightY, s.rightZ), along = flat ? 1 : pieces(s.downX, s.downY, s.downZ);
        float[] above = null;
        for (int j = 0; j <= along; j++) {
            float[] row = new float[across * 2 + 2];
            float d = (float) j / along;
            for (int i = 0; i <= across; i++) {
                float r = (float) i / across;
                place(shift, s.x + s.rightX * r + s.downX * d, s.y + s.rightY * r + s.downY * d, s.z + s.rightZ * r + s.downZ * d);
                row[i * 2] = atX;
                row[i * 2 + 1] = atY;
            }
            if (above != null) {
                float va = v1 + (v2 - v1) * (j - 1) / along, vb = v1 + (v2 - v1) * j / along;
                for (int i = 0; i < across; i++) {
                    float ua = u1 + (u2 - u1) * i / across, ub = u1 + (u2 - u1) * (i + 1) / across;
                    to.corner(above[i * 2], above[i * 2 + 1], ua, va, color);
                    to.corner(row[i * 2], row[i * 2 + 1], ua, vb, color);
                    to.corner(row[i * 2 + 2], row[i * 2 + 3], ub, vb, color);
                    to.corner(above[i * 2 + 2], above[i * 2 + 3], ub, va, color);
                }
            }
            above = row;
        }
    }

    private static int pieces(float x, float y, float z) {
        return Math.max(1, Math.round((float) Math.sqrt(x * x + y * y + z * z) / PIECE));
    }

    // ---------------------------------------------------------------- smooth shapes

    /** The color at a place on the phone. */
    interface Tint {
        int at(float x, float y);
    }

    /** A picture and where it is: how far along in it each place on the phone is, from 0 to 1. */
    record Picture(GpuTextureView view, GpuSampler sampler, float u, float ux, float uy, float v, float vx, float vy) {
        static Picture on(GpuTextureView view, GpuSampler sampler, float x, float y, float width, float height, float u1, float v1, float u2, float v2) {
            float ux = (u2 - u1) / width, vy = (v2 - v1) / height;
            return new Picture(view, sampler, u1 - x * ux, ux, 0, v1 - y * vy, 0, vy);
        }
    }

    /** The part of the glass that a shape can be on. */
    record Room(float left, float top, float right, float bottom) {
        static final Room ALL = new Room(-1000, -1000, 1000, 1000);

        /** Where nothing's left of it, like for a card that's scrolled out of its list, it's empty and never inside out. */
        Room {
            right = Math.max(left, right);
            bottom = Math.max(top, bottom);
        }
    }

    /** The outline of a shape, clockwise from the top. The first half is its right side and the second half its left one. */
    private float[] px = new float[128], py = new float[128];
    private int points;

    private void point(float x, float y) {
        if (points == px.length) {
            px = Arrays.copyOf(px, points * 2);
            py = Arrays.copyOf(py, points * 2);
        }
        px[points] = x;
        py[points++] = y;
    }

    /** Apple's corners start to bend earlier than a circle does. */
    private static final double BEND = 2 / 2.45;
    private static final float EARLIER = 1.13F;

    /** Outlines that belong together need equally many points, so they all count as being this round. */
    private float same;

    private int steps(float radius) {
        if (radius <= 0) return 0;
        // So many that no straight piece is further from the real curve than a small part of a pixel.
        return Math.clamp(Math.round((float) Math.sqrt((same > 0 ? same : radius) * scale()) * 2.3F), 4, 34);
    }

    /** @param radii of the corners at the top left, top right, bottom right, and bottom left */
    private void outline(float x, float y, float width, float height, float[] radii, float @Nullable [] rows) {
        points = 0;
        float half = Math.min(width, height) / 2;
        float topLeft = Math.min(radii[0], half), topRight = Math.min(radii[1], half), bottomRight = Math.min(radii[2], half), bottomLeft = Math.min(radii[3], half);
        int above = steps(Math.max(topLeft, topRight)), below = steps(Math.max(bottomLeft, bottomRight));
        corner(x + width, y, topRight, half, above, 1, 1, false);
        rows(x + width, y + Math.max(topLeft, topRight) * EARLIER, y + height - Math.max(bottomLeft, bottomRight) * EARLIER, rows, false);
        corner(x + width, y + height, bottomRight, half, below, 1, -1, true);
        corner(x, y + height, bottomLeft, half, below, -1, -1, false);
        rows(x, y + Math.max(topLeft, topRight) * EARLIER, y + height - Math.max(bottomLeft, bottomRight) * EARLIER, rows, true);
        corner(x, y, topLeft, half, above, -1, 1, true);
    }

    /** @param toward from the flat side to the upright one, or the other way around */
    private void corner(float x, float y, float radius, float half, int steps, int side, int down, boolean toward) {
        // Pills and discs are real circles.
        boolean circle = radius >= half - 0.01F;
        float r = circle ? radius : Math.min(radius * EARLIER, half);
        for (int i = 0; i <= steps; i++) {
            double turn = steps == 0 ? 0 : Math.PI / 2 * (toward ? steps - i : i) / steps, in = Math.sin(turn), up = Math.cos(turn);
            if (!circle) {
                in = Math.pow(in, BEND);
                up = Math.pow(Math.max(0, up), BEND);
            }
            point(x - side * r * (1 - (float) in), y + down * r * (1 - (float) up));
        }
    }

    private void rows(float x, float from, float to, float @Nullable [] rows, boolean back) {
        int count = rows == null ? 0 : rows.length;
        for (int i = 0; i < count; i++) {
            float at = rows[back ? count - 1 - i : i];
            if (at > from + 0.01F && at < to - 0.01F) point(x, at);
        }
    }

    /** A box with any corners, and only the part of it that's in the room. */
    void box(float x, float y, float width, float height, float[] radii, Room room, Tint tint, float @Nullable [] rows, @Nullable Picture picture) {
        if (width <= 0 || height <= 0) return;
        if (rows == null && picture != null && !flat && height > PIECE * 1.5F) {
            int count = Math.round(height / PIECE);
            rows = new float[count - 1];
            for (int i = 1; i < count; i++) rows[i - 1] = y + height * i / count;
        }
        outline(x, y, width, height, radii, rows);
        fill(Math.min(width, height), room, tint, picture);
    }

    /** Any shape without dents, from its corners in the direction of a clock's hands. */
    void shape(float[] xs, float[] ys, float thin, Room room, int color) {
        shape(xs, ys, thin, room, (x, y) -> color);
    }

    void shape(float[] xs, float[] ys, float thin, Room room, Tint tint) {
        points = 0;
        for (int i = 0; i < xs.length; i++) point(xs[i], ys[i]);
        fill(thin, room, tint, null);
    }

    /** From one place to another, with round ends if it's wide enough to see them. */
    void line(float x1, float y1, float x2, float y2, float wide, Room room, int color) {
        float far = (float) Math.hypot(x2 - x1, y2 - y1);
        if (far == 0) return;
        float dx = (x2 - x1) / far * wide / 2, dy = (y2 - y1) / far * wide / 2;
        int steps = Math.max(2, steps(wide / 2));
        points = 0;
        for (int end = 0; end < 2; end++) {
            for (int i = 0; i <= steps; i++) {
                double turn = Math.PI * i / steps;
                float side = (float) Math.cos(turn), out = (float) Math.sin(turn);
                if (end == 0) point(x2 + dy * side + dx * out, y2 - dx * side + dy * out);
                else point(x1 - dy * side - dx * out, y1 + dx * side - dy * out);
            }
        }
        fill(wide, room, (x, y) -> color, null);
    }

    /**
     * A band along a circle, clockwise from the top, from one color to another. Its ends are straight, as round ones are just discs on top of it.
     *
     * @param from where it starts, in whole turns
     */
    void arc(float x, float y, float radius, float wide, float from, float to, Room room, int first, int last) {
        float edge = 0.5F / scale(), half = wide / 2, in = Math.min(edge, half), strong = Math.min(1, half / edge);
        int count = Math.clamp((int) Math.ceil((to - from) * Math.sqrt(radius * scale()) * 9), 1, 160);
        float[] far = {radius - half - edge, radius - half + in, radius + half - in, radius + half + edge}, now = new float[8], before = new float[8];
        Batch batch = plain();
        int was = 0;
        for (int i = 0; i <= count; i++) {
            float part = (float) i / count;
            double turn = Math.PI * 2 * (from + (to - from) * part);
            float right = (float) Math.sin(turn), up = (float) Math.cos(turn);
            int color = Canvas.mix(first, last, part);
            if (strong < 1) color = Math.round((color >>> 24) * strong) << 24 | color & 0xFFFFFF;
            for (int k = 0; k < 4; k++) {
                place(shift, Math.clamp(x + right * far[k], room.left, room.right), Math.clamp(y - up * far[k], room.top, room.bottom), depth);
                now[k * 2] = atX;
                now[k * 2 + 1] = atY;
            }
            if (i > 0) {
                for (int k = 0; k < 3; k++) {
                    // The outermost pixel fades away on both sides.
                    int low = k == 0 ? 0xFFFFFF : -1, high = k == 2 ? 0xFFFFFF : -1;
                    batch.corner(before[k * 2], before[k * 2 + 1], 0, 0, was & low);
                    batch.corner(now[k * 2], now[k * 2 + 1], 0, 0, color & low);
                    batch.corner(now[k * 2 + 2], now[k * 2 + 3], 0, 0, color & high);
                    batch.corner(before[k * 2 + 2], before[k * 2 + 3], 0, 0, was & high);
                }
            }
            float[] swap = before;
            before = now;
            now = swap;
            was = color;
        }
    }

    private float[] nx = new float[128], ny = new float[128];

    /** Which way is out at each point, and how far for the edge to be equally wide everywhere. */
    private void outward() {
        if (nx.length < points) {
            nx = new float[px.length];
            ny = new float[px.length];
        }
        for (int i = 0; i < points; i++) {
            float ax = 0, ay = 0, bx = 0, by = 0;
            // Points can be in the same place, as on a circle that's cut in half.
            for (int k = 1; k < points; k++) {
                int from = (i - k + points) % points;
                ax = px[i] - px[from];
                ay = py[i] - py[from];
                if (ax * ax + ay * ay > 1e-6F) break;
            }
            for (int k = 1; k < points; k++) {
                int to = (i + k) % points;
                bx = px[to] - px[i];
                by = py[to] - py[i];
                if (bx * bx + by * by > 1e-6F) break;
            }
            float a = (float) Math.sqrt(ax * ax + ay * ay), b = (float) Math.sqrt(bx * bx + by * by);
            if (a == 0 || b == 0) {
                nx[i] = ny[i] = 0;
                continue;
            }
            float x = ay / a + by / b, y = -ax / a - bx / b, long2 = Math.max(0.6F, x * x + y * y);
            nx[i] = x * 2 / long2;
            ny[i] = y * 2 / long2;
        }
    }

    private float[] in = new float[640], out = new float[384];
    private int[] tints = new int[128];

    private void fill(float thin, Room room, Tint tint, @Nullable Picture picture) {
        outward();
        int n = points;
        if (in.length < n * 5) {
            in = new float[n * 5];
            out = new float[n * 3];
            tints = new int[n];
        }
        float edge = 0.5F / scale(), inside = Math.min(edge, thin / 2), strong = Math.min(1, thin / (2 * edge));
        boolean any = false;
        for (int i = 0; i < n; i++) {
            float x = Math.clamp(px[i] - nx[i] * inside, room.left, room.right), y = Math.clamp(py[i] - ny[i] * inside, room.top, room.bottom);
            in[i * 5] = x;
            in[i * 5 + 1] = y;
            if (i > 0 && Math.abs(y - in[1]) > 1e-4F) any = true;
            int color = tint.at(x, y);
            tints[i] = strong == 1 ? color : Math.round((color >>> 24) * strong) << 24 | color & 0xFFFFFF;
            place(shift, x, y, depth);
            in[i * 5 + 2] = atX;
            in[i * 5 + 3] = atY;
            place(shift, Math.clamp(px[i] + nx[i] * edge, room.left, room.right), Math.clamp(py[i] + ny[i] * edge, room.top, room.bottom), depth);
            out[i * 2] = atX;
            out[i * 2 + 1] = atY;
        }
        // All of it is out of the room.
        if (!any && thin * scale() > 1) return;
        Batch to = picture == null ? plain() : batch(RenderPipelines.GUI_TEXTURED, TextureSetup.of(picture.view, picture.sampler));
        for (int i = 0; i < n - 1 - i; i++) {
            int right = i, left = n - 1 - i, lowerRight = i + 1, lowerLeft = Math.max(n - 2 - i, lowerRight);
            if (picture == null || flat) {
                inner(to, picture, left);
                inner(to, picture, lowerLeft);
                inner(to, picture, lowerRight);
                inner(to, picture, right);
            } else strip(to, picture, left, right, lowerLeft, lowerRight);
        }
        for (int i = 0; i < n; i++) {
            int next = i + 1 == n ? 0 : i + 1;
            if (out[i * 2] == out[next * 2] && out[i * 2 + 1] == out[next * 2 + 1]) continue;
            inner(to, picture, i);
            inner(to, picture, next);
            outer(to, picture, next);
            outer(to, picture, i);
        }
    }

    private void inner(Batch to, @Nullable Picture p, int i) {
        float x = in[i * 5], y = in[i * 5 + 1];
        to.corner(in[i * 5 + 2], in[i * 5 + 3], p == null ? 0 : p.u + p.ux * x + p.uy * y, p == null ? 0 : p.v + p.vx * x + p.vy * y, tints[i]);
    }

    /** The same place in the picture, so nothing from next to it can be seen. */
    private void outer(Batch to, @Nullable Picture p, int i) {
        float x = in[i * 5], y = in[i * 5 + 1];
        to.corner(out[i * 2], out[i * 2 + 1], p == null ? 0 : p.u + p.ux * x + p.uy * y, p == null ? 0 : p.v + p.vx * x + p.vy * y, tints[i] & 0xFFFFFF);
    }

    /** A row of a picture at an angle, cut into pieces. */
    private void strip(Batch to, Picture p, int left, int right, int lowerLeft, int lowerRight) {
        float x1 = in[left * 5], y1 = in[left * 5 + 1], x2 = in[right * 5], y2 = in[right * 5 + 1], x3 = in[lowerLeft * 5], y3 = in[lowerLeft * 5 + 1], x4 = in[lowerRight * 5], y4 = in[lowerRight * 5 + 1];
        int count = Math.max(1, Math.round((x2 - x1) / PIECE));
        for (int i = 0; i < count; i++) {
            float a = (float) i / count, b = (i + 1F) / count;
            mixed(to, p, x1 + (x2 - x1) * a, y1 + (y2 - y1) * a, tints[left]);
            mixed(to, p, x3 + (x4 - x3) * a, y3 + (y4 - y3) * a, tints[lowerLeft]);
            mixed(to, p, x3 + (x4 - x3) * b, y3 + (y4 - y3) * b, tints[lowerLeft]);
            mixed(to, p, x1 + (x2 - x1) * b, y1 + (y2 - y1) * b, tints[left]);
        }
    }

    /** Rows from top to bottom, for shapes with dents. Their edges don't fade out, so they belong on top of something else. */
    void rows(float[] lefts, float[] rights, float[] ys, Room room, int color) {
        Batch to = plain();
        for (int i = 0; i < ys.length - 1; i++) {
            float from = Math.clamp(ys[i], room.top, room.bottom), end = Math.clamp(ys[i + 1], room.top, room.bottom);
            if (from >= end) continue;
            corner(to, lefts[i], from, color);
            corner(to, lefts[i + 1], end, color);
            corner(to, rights[i + 1], end, color);
            corner(to, rights[i], from, color);
        }
    }

    private void corner(Batch to, float x, float y, int color) {
        place(shift, x, y, depth);
        to.corner(atX, atY, 0, 0, color);
    }

    private void mixed(Batch to, Picture p, float x, float y, int color) {
        place(shift, x, y, depth);
        to.corner(atX, atY, p.u + p.ux * x + p.uy * y, p.v + p.vx * x + p.vy * y, color);
    }

    /** Light that's caught by the edge of a box, brightest where it comes from and on the other side. */
    void rim(float x, float y, float width, float height, float[] radii, float wide, float strong, Room room) {
        rim(x, y, width, height, radii, wide, strong, room, 0xFFFFFF);
    }

    /** @param color without how strong it is, which is different everywhere */
    void rim(float x, float y, float width, float height, float[] radii, float wide, float strong, Room room, int color) {
        outline(x, y, width, height, radii, null);
        outward();
        Batch to = plain();
        float edge = 0.5F / scale(), in = Math.max(wide, 2.4F / scale());
        // Outside there's nothing of it yet, as the shape below fades out in the same place. Then comes a fine line, and soft light further in.
        float[] far = {edge, -edge, -edge - Math.max(0.7F / scale(), wide * 0.16F), -in}, much = {0, 1, 0.42F, 0};
        float[] last = new float[8], now = new float[8];
        int before = 0;
        for (int i = 0; i <= points; i++) {
            int at = i % points;
            float long1 = (float) Math.hypot(nx[at], ny[at]), out = long1 == 0 ? 0 : -(nx[at] * 0.55F + ny[at] * 0.83F) / long1;
            float light = strong * (0.14F + (out > 0 ? 0.86F * out * out : 0.5F * out * out));
            int bright = Math.clamp(Math.round(255 * light), 0, 255);
            for (int k = 0; k < 4; k++) {
                place(shift, Math.clamp(px[at] + nx[at] * far[k], room.left, room.right), Math.clamp(py[at] + ny[at] * far[k], room.top, room.bottom), depth);
                now[k * 2] = atX;
                now[k * 2 + 1] = atY;
            }
            for (int k = 0; k < 3 && i > 0; k++) {
                to.corner(last[k * 2 + 2], last[k * 2 + 3], 0, 0, Math.round(before * much[k + 1]) << 24 | color);
                to.corner(now[k * 2 + 2], now[k * 2 + 3], 0, 0, Math.round(bright * much[k + 1]) << 24 | color);
                to.corner(now[k * 2], now[k * 2 + 1], 0, 0, Math.round(bright * much[k]) << 24 | color);
                to.corner(last[k * 2], last[k * 2 + 1], 0, 0, Math.round(before * much[k]) << 24 | color);
            }
            float[] swap = last;
            last = now;
            now = swap;
            before = bright;
        }
    }

    // ---------------------------------------------------------------- the phone's own body

    /** The color of a place on the edge, from which way it faces. */
    interface Shine {
        /** @param outX which way is out there, and where it is on the phone */
        int at(float outX, float outY, float x, float y);
    }

    /** Along the straight sides there are points in between, as the light on the metal isn't the same everywhere. */
    private static final float[] SIDES = new float[24];

    static {
        for (int i = 0; i < SIDES.length; i++) SIDES[i] = 13 + (Pose.HEIGHT - 26F) * (i + 1) / (SIDES.length + 1);
    }

    /**
     * Bands around the phone, one inside of the other. Both outer edges fade out over a pixel, and each band goes over into the next one just as softly.
     *
     * @param insets where the first one starts, where each of them ends
     */
    void bands(float radius, float[] insets, Shine[] shines) {
        same = radius;
        float[][] lines = new float[insets.length][];
        for (int i = 0; i < insets.length; i++) lines[i] = around(insets[i], radius - insets[i]);
        same = 0;
        int n = lines[0].length / 6, last = insets.length - 1;
        Batch batch = plain();
        float edge = 0.5F / scale();
        int[] before = new int[shines.length], now = new int[shines.length];
        for (int i = 0; i <= n; i++) {
            int at = i % n;
            for (int k = 0; k < shines.length; k++) now[k] = shines[k].at(lines[k][at * 6 + 2], lines[k][at * 6 + 3], lines[k][at * 6], lines[k][at * 6 + 1]);
            if (i > 0) {
                int from = i - 1;
                stripe(batch, lines[0], edge, lines[0], -edge, from, at, before[0] & 0xFFFFFF, now[0] & 0xFFFFFF, before[0], now[0]);
                for (int k = 0; k < shines.length; k++) {
                    stripe(batch, lines[k], -edge, lines[k + 1], edge, from, at, before[k], now[k], before[k], now[k]);
                    if (k + 1 < last) stripe(batch, lines[k + 1], edge, lines[k + 1], -edge, from, at, before[k], now[k], before[k + 1], now[k + 1]);
                }
                stripe(batch, lines[last], edge, lines[last], -edge, from, at, before[last - 1], now[last - 1], before[last - 1] & 0xFFFFFF, now[last - 1] & 0xFFFFFF);
            }
            int[] swap = before;
            before = now;
            now = swap;
        }
    }

    /** A soft edge right around the phone's outline at some depth, for what ends hard there. */
    void fringe(float radius, float z, Shine shine) {
        float[] line = around(0, radius);
        int n = line.length / 6;
        Batch batch = plain();
        float was = depth, far = 1 / scale();
        depth = z;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n, one = shine.at(line[i * 6 + 2], line[i * 6 + 3], line[i * 6], line[i * 6 + 1]), two = shine.at(line[j * 6 + 2], line[j * 6 + 3], line[j * 6], line[j * 6 + 1]);
            stripe(batch, line, far, line, 0, i, j, one & 0xFFFFFF, two & 0xFFFFFF, one, two);
        }
        depth = was;
    }

    /** From one point to the next, with the colors of the outer edge first. */
    private void stripe(Batch to, float[] a, float outA, float[] b, float outB, int i, int j, int a1, int a2, int b1, int b2) {
        on(to, b, outB, i, b1);
        on(to, b, outB, j, b2);
        on(to, a, outA, j, a2);
        on(to, a, outA, i, a1);
    }

    private void on(Batch to, float[] line, float out, int i, int color) {
        place(shift, line[i * 6] + line[i * 6 + 2] * out, line[i * 6 + 1] + line[i * 6 + 3] * out, depth);
        to.corner(atX, atY, 0, 0, color);
    }

    /** The outline of the phone: x, y, which way is out, and nothing twice. */
    private float[] around(float inset, float radius) {
        outline(inset, inset, Pose.WIDTH - 2 * inset, Pose.HEIGHT - 2 * inset, new float[]{radius, radius, radius, radius}, SIDES);
        outward();
        float[] line = new float[points * 6];
        for (int i = 0; i < points; i++) {
            line[i * 6] = px[i];
            line[i * 6 + 1] = py[i];
            line[i * 6 + 2] = nx[i];
            line[i * 6 + 3] = ny[i];
        }
        return line;
    }

    /** What can be seen of the metal around the phone, from the glass to its back. The colors change along the way at the given depths. */
    void wall(float radius, float[] depths, Shine[] shines) {
        if (flat) return;
        float[] line = around(0, radius);
        int n = line.length / 6;
        Batch batch = plain();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x1 = line[i * 6], y1 = line[i * 6 + 1], x2 = line[j * 6], y2 = line[j * 6 + 1];
            place(shift, x1, y1, 0);
            float fx = atX, fy = atY;
            place(shift, x1, y1, depths[depths.length - 1]);
            float bx = atX - fx, by = atY - fy;
            place(shift, x2, y2, depths[depths.length - 1]);
            if (bx * (atY - fy) - by * (atX - fx) <= 0) continue;
            for (int k = 0; k < depths.length - 1; k++) {
                wall(batch, x1, y1, depths[k], shines[k].at(line[i * 6 + 2], line[i * 6 + 3], x1, y1));
                wall(batch, x2, y2, depths[k], shines[k].at(line[j * 6 + 2], line[j * 6 + 3], x2, y2));
                wall(batch, x2, y2, depths[k + 1], shines[k + 1].at(line[j * 6 + 2], line[j * 6 + 3], x2, y2));
                wall(batch, x1, y1, depths[k + 1], shines[k + 1].at(line[i * 6 + 2], line[i * 6 + 3], x1, y1));
            }
        }
    }

    private void wall(Batch to, float x, float y, float z, int color) {
        place(shift, x, y, z);
        to.corner(atX, atY, 0, 0, color);
    }

    /** One piece in one color, anywhere. */
    void side(Side side, int color) {
        if (!seen(side)) return;
        Batch to = plain();
        float[] x = new float[4], y = new float[4];
        for (int i = 0; i < 4; i++) {
            float right = i == 1 || i == 2 ? 1 : 0, down = i > 1 ? 1 : 0;
            place(shift, side.x + side.rightX * right + side.downX * down, side.y + side.rightY * right + side.downY * down, side.z + side.rightZ * right + side.downZ * down);
            x[i] = atX;
            y[i] = atY;
        }
        // Half a pixel in is all of it, and half a pixel out is nothing.
        float[] inX = new float[4], inY = new float[4], outX = new float[4], outY = new float[4];
        for (int i = 0; i < 4; i++) {
            int a = (i + 3) % 4, b = (i + 1) % 4;
            float ax = x[i] - x[a], ay = y[i] - y[a], bx = x[b] - x[i], by = y[b] - y[i], one = (float) Math.hypot(ax, ay), two = (float) Math.hypot(bx, by);
            if (one < 1e-4F || two < 1e-4F) return;
            float nx = ay / one + by / two, ny = -ax / one - bx / two, by2 = menu * 0.5F * 2 / Math.max(0.5F, nx * nx + ny * ny);
            inX[i] = x[i] - nx * by2;
            inY[i] = y[i] - ny * by2;
            outX[i] = x[i] + nx * by2;
            outY[i] = y[i] + ny * by2;
        }
        for (int i : new int[]{0, 3, 2, 1}) to.corner(inX[i], inY[i], 0, 0, color);
        for (int i = 0; i < 4; i++) {
            int b = (i + 1) % 4;
            to.corner(outX[i], outY[i], 0, 0, color & 0xFFFFFF);
            to.corner(inX[i], inY[i], 0, 0, color);
            to.corner(inX[b], inY[b], 0, 0, color);
            to.corner(outX[b], outY[b], 0, 0, color & 0xFFFFFF);
        }
    }

    // ---------------------------------------------------------------- text

    private record Line(TextDrawable first, List<TextDrawable> all, Paint paint, Shift shift, float x, float y, float size, Room room, ScreenRect bounds, @Nullable GpuTextureView shine) implements SimpleGuiElementRenderState {
        @Override
        public void setupVertices(VertexConsumer vertices) {
            Placed placed = new Placed(vertices, this);
            for (TextDrawable letter : all) letter.render(new Matrix4f(), placed, 15728880, true);
        }

        @Override
        public RenderPipeline pipeline() {
            return first.getPipeline();
        }

        @Override
        public TextureSetup textureSetup() {
            GpuSampler smooth = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
            // Letters are always tinted by the light around them. For clear ones, that's a picture of what's behind the phone's own glass.
            return shine == null ? TextureSetup.withLightmap(first.textureView(), smooth) : new TextureSetup(first.textureView(), null, shine, smooth, null, smooth);
        }

        @Override
        public @Nullable ScreenRect scissorArea() {
            return null;
        }
    }

    /** Puts every corner of a letter where it belongs on the phone, and cuts off what's outside of its list. */
    private static final class Placed implements VertexConsumer {
        private final VertexConsumer to;
        private final Line text;
        private final float[] x = new float[4], y = new float[4], u = new float[4], v = new float[4];
        private final int[] color = new int[4], light = new int[4];
        private int at = -1;

        private Placed(VertexConsumer to, Line text) {
            this.to = to;
            this.text = text;
        }

        @Override
        public VertexConsumer vertex(float x, float y, float z) {
            at++;
            this.x[at] = x;
            this.y[at] = y;
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            return color(alpha << 24 | red << 16 | green << 8 | blue);
        }

        @Override
        public VertexConsumer color(int argb) {
            color[at] = argb;
            return this;
        }

        @Override
        public VertexConsumer texture(float u, float v) {
            this.u[at] = u;
            this.v[at] = v;
            return this;
        }

        @Override
        public VertexConsumer overlay(int u, int v) {
            return this;
        }

        /** The last thing that's said about a corner. */
        @Override
        public VertexConsumer light(int u, int v) {
            light[at] = u & 0xFFFF | v << 16;
            if (at == 3) letter();
            return this;
        }

        private void letter() {
            at = -1;
            float up = Math.min(y[0], y[1]), down = Math.max(y[0], y[1]);
            if (down <= text.room.top || up >= text.room.bottom || Math.max(x[0], x[3]) <= text.room.left || Math.min(x[0], x[3]) >= text.room.right) return;
            for (int side = 0; side < 4; side += 2) {
                // The corners go around, so these two are above each other.
                int a = side, b = side + 1;
                float ya = y[a], per = (v[b] - v[a]) / (y[b] - ya), va = v[a];
                for (int i = a; i <= b; i++) {
                    float cut = Math.clamp(y[i], text.room.top, text.room.bottom);
                    v[i] = va + (cut - ya) * per;
                    y[i] = cut;
                }
            }
            float first = x[0], across = (u[3] - u[0]) / (x[3] - first), start = u[0];
            for (int i = 0; i < 4; i++) {
                x[i] = Math.clamp(x[i], text.room.left, text.room.right);
                u[i] = start + (x[i] - first) * across;
            }
            for (int i = 0; i < 4; i++) {
                text.paint.place(text.shift, text.x + x[i] * text.size, text.y + y[i] * text.size, 0);
                if (text.shine != null) {
                    float right = text.shift.x + (text.x + x[i] * text.size) * text.shift.size - Pose.GLASS_X, below = text.shift.y + (text.y + y[i] * text.size) * text.shift.size - Pose.GLASS_Y;
                    // Sixteen steps for each dot of the picture, which is upside down.
                    light[i] = Math.clamp((int) (right * 16), 0, Pose.GLASS_WIDTH * 16 - 1) | Math.clamp((int) ((Pose.GLASS_HEIGHT - below) * 16), 0, Pose.GLASS_HEIGHT * 16 - 1) << 16;
                }
                to.vertex(text.paint.atX, text.paint.atY, 0).color(color[i]).texture(u[i], v[i]).light(light[i] & 0xFFFF, light[i] >>> 16);
            }
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer lineWidth(float width) {
            return this;
        }
    }

    /** @param size how many of the phone's pixels one of the font's is wide */
    void text(OrderedText text, float x, float y, float size, int color, Room room) {
        text(text, x, y, size, color, room, true);
    }

    /** @param whole moves it to a whole pixel of the window, where letters are clearest */
    void text(OrderedText text, float x, float y, float size, int color, Room room, boolean whole) {
        text(text, x, y, size, color, room, whole, null);
    }

    /** @param shine what tints it, by where it is on the glass */
    void text(OrderedText text, float x, float y, float size, int color, Room room, boolean whole, @Nullable GpuTextureView shine) {
        finish();
        if (whole && flat && pose.roll() == 0 && shift.sin == 0) {
            float to = scale();
            place(shift, x, y + 7 * size, 0);
            x += (Math.round(atX / menu) - atX / menu) / to;
            y += (Math.round(atY / menu) - atY / menu) / to;
        }
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        float width = Letters.width(text) * size, height = 10 * size;
        Batch around = new Batch(RenderPipelines.GUI, TextureSetup.empty());
        for (int i = 0; i < 4; i++) {
            place(shift, x + (i & 1) * width, y + (i >> 1) * height, 0);
            around.corner(atX, atY, 0, 0, 0);
        }
        Map<GpuTextureView, List<TextDrawable>> pages = new LinkedHashMap<>();
        font.prepare(Letters.sized(text, size * scale()), 0, 0, color, false, false, 0).draw(new TextRenderer.GlyphDrawer() {
            @Override
            public void drawGlyph(TextDrawable.DrawnGlyphRect letter) {
                pages.computeIfAbsent(letter.textureView(), page -> new ArrayList<>()).add(letter);
            }

            @Override
            public void drawRectangle(TextDrawable rectangle) {
                pages.computeIfAbsent(rectangle.textureView(), page -> new ArrayList<>()).add(rectangle);
            }
        });
        Room own = new Room((room.left - x) / size, (room.top - y) / size, (room.right - x) / size, (room.bottom - y) / size);
        for (List<TextDrawable> letters : pages.values()) this.to.accept(new Line(letters.getFirst(), letters, this, shift, x, y, size, own, around.bounds(), shine));
        if (!Emoji.in(text)) return;
        float[] at = {x};
        float top = y;
        text.accept((i, style, letter) -> {
            float wide = Letters.width(style, letter) * size;
            if (Emoji.is(letter)) emoji((char) letter, at[0] + wide / 2, top + 3.6F * size, wide * 0.94F, color >>> 24, room);
            at[0] += wide;
            return true;
        });
    }

    /** One of the emoji around a middle, as far as it's in the room. */
    void emoji(char letter, float middleX, float middleY, float size, int strong, Room room) {
        EmojiArt.Part part = EmojiArt.of(letter, size * scale());
        float x = middleX - size / 2, y = middleY - size / 2, left = Math.max(x, room.left), top = Math.max(y, room.top), right = Math.min(x + size, room.right), bottom = Math.min(y + size, room.bottom);
        if (part == null || right <= left || bottom <= top) return;
        float u = (part.u2() - part.u1()) / size, v = (part.v2() - part.v1()) / size;
        quad(batch(RenderPipelines.GUI_TEXTURED, TextureSetup.of(part.view(), Art.smooth())), Side.front(left, top, right - left, bottom - top),
            part.u1() + (left - x) * u, part.v1() + (top - y) * v, part.u1() + (right - x) * u, part.v1() + (bottom - y) * v, strong << 24 | 0xFFFFFF);
    }
}
