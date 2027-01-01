package com.studiobing.ophone;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextDrawable;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexFormats;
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
    private boolean flat;
    /** What the body is, or the half of it that's drawn right now. */
    private float left = Pose.LEFT, top = Pose.TOP, wide = Pose.WIDTH, high = Pose.HEIGHT;
    /** A line from top to bottom that something's turned around, and how far. */
    private float hinge, hingeCos = 1, hingeSin;
    /** From the window's pixels to the ones that menus are measured in. */
    private final float menu;
    private @Nullable Batch open;
    /** Where everything goes that's drawn from now on, for an app that opens out of its icon. */
    private Shift shift = Shift.NONE;
    /** How far behind the glass shapes are. */
    private float depth;
    /** How much of everything that's drawn from now on shows, for what's still on its way in. */
    private float strong = 1;

    /** Turned around a middle first, then made larger or smaller, and then moved. */
    record Shift(float x, float y, float size, float middleX, float middleY, float cos, float sin) {
        static final Shift NONE = new Shift(0, 0, 1);

        Shift(float x, float y, float size) {
            this(x, y, size, 0, 0, 1, 0);
        }

        /** The same, for something in it that's this much larger seen from one of its corners. */
        Shift larger(float atX, float atY, float by) {
            float inX = atX + (middleX - atX) / by, inY = atY + (middleY - atY) / by;
            return new Shift(x + size * (middleX - by * inX), y + size * (middleY - by * inY), size * by, inX, inY, cos, sin);
        }

        /** The same, for something in it that's somewhere else. */
        Shift moved(float right, float down) {
            return new Shift(x + size * right, y + size * down, size, middleX - right, middleY - down, cos, sin);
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

    float strong() {
        return strong;
    }

    void strong(float to) {
        strong = to;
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
        flat = straight();
    }

    private boolean straight() {
        return pose.yaw() == 0 && pose.pitch() == 0 && hingeSin == 0;
    }

    /** Only half of the body from now on, for one that opens. */
    void part(float left, float top, float wide, float high) {
        this.left = left;
        this.top = top;
        this.wide = wide;
        this.high = high;
    }

    /** Everything from now on is turned around that line on the glass, in degrees. With more of them its left side comes closer. */
    void hinge(float x, float degrees) {
        finish();
        hinge = x;
        double angle = Math.toRadians(degrees);
        hingeCos = degrees == 0 ? 1 : (float) Math.cos(angle);
        hingeSin = degrees == 0 ? 0 : (float) Math.sin(angle);
        flat = straight();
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
        float px = by.x + x * by.size - Pose.MIDDLE_X, py = by.y + y * by.size - Pose.MIDDLE_Y;
        if (hingeSin != 0 || hingeCos != 1) {
            float at = hinge - Pose.MIDDLE_X, far = px - at, up = z;
            px = at + far * hingeCos + up * hingeSin;
            z = up * hingeCos - far * hingeSin;
        }
        float near = Pose.EYE / (Pose.EYE - (turn.m02 * px + turn.m12 * py + turn.m22 * z)) * pose.scale();
        atX = (pose.x() + (turn.m00 * px + turn.m10 * py + turn.m20 * z) * near) * menu;
        atY = (pose.y() + (turn.m01 * px + turn.m11 * py + turn.m21 * z) * near) * menu;
    }

    /** Things that are next to each other and use the same picture are drawn in one go. */
    private static final class Batch implements SimpleGuiElementRenderState {
        private final RenderPipeline pipeline;
        private final TextureSetup setup;
        /** How much of it shows, and whether its colors have to be that much darker for it, as they're added to what's there. */
        private final float strong;
        private final boolean adds;
        private float[] places = new float[1024];
        private int[] colors = new int[256];
        private int corners;
        private float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        /** Where its picture starts in a second one, and how large it is there. Only digits have that. */
        private float @Nullable [] behind;

        private Batch(RenderPipeline pipeline, TextureSetup setup, float strong) {
            this.pipeline = pipeline;
            this.setup = setup;
            this.strong = strong;
            adds = pipeline == RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA || pipeline == LIGHT;
        }

        private int faint(int color) {
            int alpha = Math.round((color >>> 24) * strong) << 24;
            return adds ? alpha | Math.round((color >> 16 & 255) * strong) << 16 | Math.round((color >> 8 & 255) * strong) << 8 | Math.round((color & 255) * strong) : alpha | color & 0xFFFFFF;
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
            colors[corners++] = strong == 1 ? color : faint(color);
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
                if (behind != null) one.light(Within.of(Math.round((behind[0] + places[i * 4 + 2] * behind[2]) * 8192), -32768, 32767), Within.of(Math.round((behind[1] + places[i * 4 + 3] * behind[3]) * 8192), -32768, 32767));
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
        if (open == null || open.pipeline != pipeline || !open.setup.equals(setup) || open.strong != strong) {
            finish();
            open = new Batch(pipeline, setup, strong);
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

    static final RenderPipeline SOLID = whole("solid").withoutBlend().build(), LIGHT = whole("light").withBlend(BlendFunction.ADDITIVE).build();

    private static final RenderPipeline CRISP = RenderPipeline.builder(RenderPipelines.POSITION_TEX_COLOR_SNIPPET).withLocation(OPhone.id("pipeline/crisp")).withFragmentShader(OPhone.id("core/crisp")).build();

    private static final RenderPipeline TIME = time("time", Figures.FINE), ROUGH_TIME = time("rough_time", Figures.ROUGH);

    private static RenderPipeline time(String name, int fine) {
        return RenderPipeline.builder(RenderPipelines.POSITION_TEX_COLOR_SNIPPET).withLocation(OPhone.id("pipeline/" + name)).withVertexShader(OPhone.id("core/time")).withFragmentShader(OPhone.id("core/time"))
            .withSampler("Sampler1").withShaderDefine("FINE", fine).withVertexFormat(VertexFormats.POSITION_COLOR_TEXTURE_LIGHT, VertexFormat.DrawMode.QUADS).build();
    }

    /**
     * One digit of the clock, see time.fsh.
     *
     * @param picture of how far the edge is, from u1 and v1 to u2 and v2
     * @param rough   whether that's the one with fewer places in it
     * @param behind  what's behind it if it's made of glass, or null if nobody knows
     * @param from    where the whole picture of the digit starts in that one, and how large it is there
     */
    void digit(GpuTextureView picture, boolean rough, Side side, float u1, float v1, float u2, float v2, int color, boolean solid, @Nullable GpuTextureView behind, float[] from) {
        GpuSampler sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
        finish();
        Batch to = batch(rough ? ROUGH_TIME : TIME, TextureSetup.of(picture, sampler, behind == null ? picture : behind, sampler));
        to.behind = solid ? new float[]{0, 3.9F, 0, 0} : behind == null ? new float[]{-3.9F, 0, 0, 0} : from;
        quad(to, side, u1, v1, u2, v2, color);
        finish();
    }

    private static final RenderPipeline LETTERS = RenderPipeline.builder(RenderPipelines.GUI_TEXT_SNIPPET, RenderPipelines.FOG_SNIPPET).withLocation(OPhone.id("pipeline/letters")).withVertexShader("core/rendertype_text_intensity")
        .withFragmentShader(OPhone.id("core/letters")).withSampler("Sampler0").withSampler("Sampler2").build();

    private static RenderPipeline.Builder whole(String name) {
        return RenderPipeline.builder(RenderPipelines.POSITION_TEX_COLOR_SNIPPET).withLocation(OPhone.id("pipeline/" + name)).withFragmentShader(OPhone.id("core/solid"));
    }

    /** A picture without anything see-through in it, even if it says otherwise. */
    void solid(GpuTextureView picture, FilterMode filter, Side side, float u1, float v1, float u2, float v2) {
        quad(batch(SOLID, TextureSetup.of(picture, RenderSystem.getSamplerCache().get(filter))), side, u1, v1, u2, v2, 0xFFFFFFFF);
    }

    /** The light of a picture on top of what's there already, which makes it brighter. */
    void add(GpuTextureView picture, FilterMode filter, Side side, float u1, float v1, float u2, float v2, float much) {
        quad(batch(LIGHT, TextureSetup.of(picture, RenderSystem.getSamplerCache().get(filter))), side, u1, v1, u2, v2, 0xFF000000 | Math.round(255 * much) * 0x10101);
    }

    /** A picture with another color at every place, which is drawn in so many pieces that nobody sees where one of them ends. */
    void image(GpuTextureView picture, float x, float y, float width, float height, int across, int down, Room room, Tint tint) {
        GpuSampler sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
        Batch to = batch(RenderPipelines.GUI_TEXTURED, TextureSetup.of(picture, sampler));
        Picture all = Picture.on(picture, sampler, x, y, width, height, 0, 0, 1, 1);
        for (int j = 0; j < down; j++) {
            float above = Within.of(y + height * j / down, room.top, room.bottom), below = Within.of(y + height * (j + 1) / down, room.top, room.bottom);
            if (above >= below) continue;
            for (int i = 0; i < across; i++) {
                float left = Within.of(x + width * i / across, room.left, room.right), right = Within.of(x + width * (i + 1) / across, room.left, room.right);
                if (left >= right) continue;
                mixed(to, all, left, above, tint.at(left, above));
                mixed(to, all, left, below, tint.at(left, below));
                mixed(to, all, right, below, tint.at(right, below));
                mixed(to, all, right, above, tint.at(right, above));
            }
        }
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
    record Picture(GpuTextureView view, GpuSampler sampler, float u, float ux, float uy, float v, float vx, float vy, boolean sharp) {
        Picture(GpuTextureView view, GpuSampler sampler, float u, float ux, float uy, float v, float vx, float vy) {
            this(view, sampler, u, ux, uy, v, vx, vy, false);
        }

        /** Nothing between two of its pixels is mixed, except for a line as thin as the screen can show. */
        Picture crisp() {
            return new Picture(view, sampler, u, ux, uy, v, vx, vy, true);
        }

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
                place(shift, Within.of(x + right * far[k], room.left, room.right), Within.of(y - up * far[k], room.top, room.bottom), depth);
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

    /**
     * A band through many places, like something drawn with a pen. All of it is one piece, so it can also be see-through.
     *
     * @param at     x and y of each place after each other
     * @param closed whether it goes on from the last one to the first one
     * @param round  whether its ends and its sharp corners are round, which only looks right without anything see-through
     */
    void path(float[] at, float wide, boolean closed, boolean round, Room room, int color) {
        float edge = 0.5F / scale(), half = wide / 2, in = Math.min(edge, half), strong = Math.min(1, half / edge), least = 0.7F / scale();
        if (strong < 1) color = Math.round((color >>> 24) * strong) << 24 | color & 0xFFFFFF;
        // Places that are in the same pixel would only cost time.
        int count = 0, size = at.length / 2;
        if (way.length < at.length + 2) way = new float[at.length + 2];
        for (int i = 0; i < size; i++) {
            float x = at[2 * i], y = at[2 * i + 1];
            if (count > 0 && Math.abs(x - way[2 * count - 2]) + Math.abs(y - way[2 * count - 1]) < least) {
                if (i < size - 1 || count == 1) continue;
                count--;
            }
            way[2 * count] = x;
            way[2 * count + 1] = y;
            count++;
        }
        if (closed && count > 2 && Math.hypot(way[0] - way[2 * count - 2], way[1] - way[2 * count - 1]) < least) count--;
        boolean dots = round && half > edge;
        if (dots && (count == 1 || !closed)) {
            dot(way[0], way[1], half, room, color);
            if (count > 1) dot(way[2 * count - 2], way[2 * count - 1], half, room, color);
        }
        if (count < 2) return;
        Batch batch = plain();
        float[] far = {-half - edge, -half + in, half - in, half + edge}, now = new float[8], before = new float[8];
        int parts = closed ? count : count - 1, low = color & 0xFFFFFF;
        for (int i = 0; i <= parts; i++) {
            int one = i % count;
            boolean first = !closed && i == 0, last = !closed && i == parts;
            float ax = 0, ay = 0, bx = 0, by = 0;
            if (!first) {
                int from = (one + count - 1) % count;
                ax = way[2 * one] - way[2 * from];
                ay = way[2 * one + 1] - way[2 * from + 1];
                float a = (float) Math.sqrt(ax * ax + ay * ay);
                ax /= a;
                ay /= a;
            }
            if (!last) {
                int to = (one + 1) % count;
                bx = way[2 * to] - way[2 * one];
                by = way[2 * to + 1] - way[2 * one + 1];
                float b = (float) Math.sqrt(bx * bx + by * by);
                bx /= b;
                by /= b;
            }
            if (first) {
                ax = bx;
                ay = by;
            }
            if (last) {
                bx = ax;
                by = ay;
            }
            float along = ax * bx + ay * by;
            if (along < 0.35F && dots) {
                // A sharp corner: the band ends there and starts again.
                across(way[2 * one], way[2 * one + 1], ay, -ax, far, room, now);
                if (i > 0) band(batch, before, now, color, low);
                across(way[2 * one], way[2 * one + 1], by, -bx, far, room, now);
                dot(way[2 * one], way[2 * one + 1], half, room, color);
                batch = plain();
            } else {
                float x = ay + by, y = -ax - bx, long2 = Math.max(0.7F, x * x + y * y);
                across(way[2 * one], way[2 * one + 1], x * 2 / long2, y * 2 / long2, far, room, now);
                if (i > 0) band(batch, before, now, color, low);
            }
            float[] swap = before;
            before = now;
            now = swap;
        }
    }

    private float[] way = new float[256];

    private void dot(float x, float y, float radius, Room room, int color) {
        box(x - radius, y - radius, 2 * radius, 2 * radius, new float[]{radius, radius, radius, radius}, room, (px, py) -> color, null, null);
    }

    /** Four places next to each other, from one side of a band to the other. */
    private void across(float x, float y, float outX, float outY, float[] far, Room room, float[] to) {
        for (int k = 0; k < 4; k++) {
            place(shift, Within.of(x + outX * far[k], room.left, room.right), Within.of(y + outY * far[k], room.top, room.bottom), depth);
            to[2 * k] = atX;
            to[2 * k + 1] = atY;
        }
    }

    /** The outermost pixel fades away on both sides. */
    private static void band(Batch batch, float[] before, float[] now, int color, int low) {
        for (int k = 0; k < 3; k++) {
            int from = k == 0 ? low : color, to = k == 2 ? low : color;
            batch.corner(before[2 * k], before[2 * k + 1], 0, 0, from);
            batch.corner(now[2 * k], now[2 * k + 1], 0, 0, from);
            batch.corner(now[2 * k + 2], now[2 * k + 3], 0, 0, to);
            batch.corner(before[2 * k + 2], before[2 * k + 3], 0, 0, to);
        }
    }

    /** Any shape in one color, also one with dents. @param fill which places make triangles, see {@link Form#fill} */
    void mesh(float[] at, int[] fill, Room room, int color) {
        Batch batch = plain();
        for (int i = 0; i + 2 < fill.length; i += 3) for (int k = 0; k < 4; k++) {
            // The other way around, like everything else that's drawn.
            int one = fill[i + 2 - Math.min(k, 2)];
            place(shift, Within.of(at[2 * one], room.left, room.right), Within.of(at[2 * one + 1], room.top, room.bottom), depth);
            batch.corner(atX, atY, 0, 0, color);
        }
        // Its edge is a thin line of its own, as triangles end hard.
        path(at, 1.1F / scale(), true, false, room, color);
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
            float x = Within.of(px[i] - nx[i] * inside, room.left, room.right), y = Within.of(py[i] - ny[i] * inside, room.top, room.bottom);
            in[i * 5] = x;
            in[i * 5 + 1] = y;
            if (i > 0 && Math.abs(y - in[1]) > 1e-4F) any = true;
            int color = tint.at(x, y);
            tints[i] = strong == 1 ? color : Math.round((color >>> 24) * strong) << 24 | color & 0xFFFFFF;
            place(shift, x, y, depth);
            in[i * 5 + 2] = atX;
            in[i * 5 + 3] = atY;
            place(shift, Within.of(px[i] + nx[i] * edge, room.left, room.right), Within.of(py[i] + ny[i] * edge, room.top, room.bottom), depth);
            out[i * 2] = atX;
            out[i * 2 + 1] = atY;
        }
        // All of it is out of the room.
        if (!any && thin * scale() > 1) return;
        Batch to = picture == null ? plain() : batch(picture.sharp ? CRISP : RenderPipelines.GUI_TEXTURED, TextureSetup.of(picture.view, picture.sampler));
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
            float from = Within.of(ys[i], room.top, room.bottom), end = Within.of(ys[i + 1], room.top, room.bottom);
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
                place(shift, Within.of(px[at] + nx[at] * far[k], room.left, room.right), Within.of(py[at] + ny[at] * far[k], room.top, room.bottom), depth);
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

    /** A line around something, equally strong everywhere. It's inside of its edge. */
    void band(float x, float y, float width, float height, float[] radii, float wide, Room room, int color) {
        outline(x, y, width, height, radii, null);
        outward();
        Batch to = plain();
        float edge = 0.5F / scale();
        float[] far = {edge, -edge, Math.min(-edge, edge - wide), Math.min(-2 * edge, -wide - edge)}, much = {0, 1, 1, 0};
        float[] last = new float[8], now = new float[8];
        int strong = color >>> 24, plain = color & 0xFFFFFF;
        for (int i = 0; i <= points; i++) {
            int at = i % points;
            for (int k = 0; k < 4; k++) {
                place(shift, Within.of(px[at] + nx[at] * far[k], room.left, room.right), Within.of(py[at] + ny[at] * far[k], room.top, room.bottom), depth);
                now[k * 2] = atX;
                now[k * 2 + 1] = atY;
            }
            for (int k = 0; k < 3 && i > 0; k++) {
                to.corner(last[k * 2 + 2], last[k * 2 + 3], 0, 0, Math.round(strong * much[k + 1]) << 24 | plain);
                to.corner(now[k * 2 + 2], now[k * 2 + 3], 0, 0, Math.round(strong * much[k + 1]) << 24 | plain);
                to.corner(now[k * 2], now[k * 2 + 1], 0, 0, Math.round(strong * much[k]) << 24 | plain);
                to.corner(last[k * 2], last[k * 2 + 1], 0, 0, Math.round(strong * much[k]) << 24 | plain);
            }
            float[] swap = last;
            last = now;
            now = swap;
        }
    }

    // ---------------------------------------------------------------- the phone's own body

    /** The color of a place on the edge, from which way it faces. */
    interface Shine {
        /** @param outX which way is out there, and where it is on the phone */
        int at(float outX, float outY, float x, float y);
    }

    /** Along the straight sides there are points in between, as the light on the metal isn't the same everywhere. */
    private float[] sides(float round) {
        float[] sides = new float[24];
        for (int i = 0; i < sides.length; i++) sides[i] = top + round + (high - 2 * round) * (i + 1) / (sides.length + 1);
        return sides;
    }

    /**
     * Bands around the phone, one inside of the other. Both outer edges fade out over a pixel, and each band goes over into the next one just as softly.
     *
     * @param insets where the first one starts, where each of them ends
     */
    void bands(float[] radii, float[] insets, Shine[] shines) {
        same = Math.max(radii[0], radii[1]);
        float[][] lines = new float[insets.length][];
        for (int i = 0; i < insets.length; i++) lines[i] = around(insets[i], radii);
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
    void fringe(float[] radii, float z, Shine shine) {
        float[] line = around(0, radii);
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
    private float[] around(float inset, float[] radii) {
        float[] in = new float[4];
        // Not quite sharp, so each of them has as many points as the round ones outside.
        for (int i = 0; i < 4; i++) in[i] = Math.max(0.05F, radii[i] - inset);
        outline(left + inset, top + inset, wide - 2 * inset, high - 2 * inset, in, sides(Math.max(13, Math.max(radii[0], radii[1]))));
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
    void wall(float[] radii, float[] depths, Shine[] shines) {
        if (flat) return;
        float[] line = around(0, radii);
        int n = line.length / 6;
        Batch batch = plain();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x1 = line[i * 6], y1 = line[i * 6 + 1], x2 = line[j * 6], y2 = line[j * 6 + 1];
            place(shift, x1, y1, depths[0]);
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

    private record Line(TextDrawable first, List<TextDrawable> all, Paint paint, Shift shift, float x, float y, float size, Room room, ScreenRect bounds, @Nullable GpuTextureView shine, boolean firm) implements SimpleGuiElementRenderState {
        @Override
        public void setupVertices(VertexConsumer vertices) {
            Placed placed = new Placed(vertices, this);
            for (TextDrawable letter : all) letter.render(new Matrix4f(), placed, 15728880, true);
        }

        @Override
        public RenderPipeline pipeline() {
            return firm && first.getPipeline() == RenderPipelines.GUI_TEXT_INTENSITY ? LETTERS : first.getPipeline();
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
                    float cut = Within.of(y[i], text.room.top, text.room.bottom);
                    v[i] = va + (cut - ya) * per;
                    y[i] = cut;
                }
            }
            float first = x[0], across = (u[3] - u[0]) / (x[3] - first), start = u[0];
            for (int i = 0; i < 4; i++) {
                x[i] = Within.of(x[i], text.room.left, text.room.right);
                u[i] = start + (x[i] - first) * across;
            }
            for (int i = 0; i < 4; i++) {
                text.paint.place(text.shift, text.x + x[i] * text.size, text.y + y[i] * text.size, 0);
                if (text.shine != null) {
                    float right = text.shift.x + (text.x + x[i] * text.size) * text.shift.size - Pose.GLASS_X, below = text.shift.y + (text.y + y[i] * text.size) * text.shift.size - Pose.GLASS_Y;
                    // Sixteen steps for each dot of the picture, which is upside down.
                    light[i] = Within.of((int) (right * 16), 0, Canvas.WIDTH * 16 - 1) | Within.of((int) ((Pose.GLASS_HEIGHT - below) * 16), 0, Pose.GLASS_HEIGHT * 16 - 1) << 16;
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
        text(text, x, y, size, color, room, whole, shine, false);
    }

    /** As strong as they're meant to be, which small letters need to be read on glass. See letters.fsh. */
    void firm(OrderedText text, float x, float y, float size, int color, Room room) {
        text(text, x, y, size, color, room, true, null, true);
    }

    private void text(OrderedText text, float x, float y, float size, int color, Room room, boolean whole, @Nullable GpuTextureView shine, boolean firm) {
        finish();
        if (whole && flat && pose.roll() == 0 && shift.sin == 0) {
            float to = scale();
            place(shift, x, y + 7 * size, 0);
            x += (Math.round(atX / menu) - atX / menu) / to;
            y += (Math.round(atY / menu) - atY / menu) / to;
        }
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        float width = Letters.width(text) * size, height = 10 * size;
        Batch around = new Batch(RenderPipelines.GUI, TextureSetup.empty(), 1);
        for (int i = 0; i < 4; i++) {
            place(shift, x + (i & 1) * width, y + (i >> 1) * height, 0);
            around.corner(atX, atY, 0, 0, 0);
        }
        Map<GpuTextureView, List<TextDrawable>> pages = new LinkedHashMap<>();
        // Emoji are pictures, which are as strong as everything else on their own.
        int ink = strong == 1 ? color : Math.round((color >>> 24) * strong) << 24 | color & 0xFFFFFF;
        font.prepare(Letters.sized(text, size * scale()), 0, 0, ink, false, false, 0).draw(new TextRenderer.GlyphDrawer() {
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
        for (List<TextDrawable> letters : pages.values()) this.to.accept(new Line(letters.getFirst(), letters, this, shift, x, y, size, own, around.bounds(), shine, firm));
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

    /** A picture the graphics chip has drawn on nothing, so its colors are as strong as they're seen. It's upside down, and only as much as is in the room. */
    void cut(GpuTextureView picture, float x, float y, float size, int strong, Room room) {
        float left = Math.max(x, room.left), top = Math.max(y, room.top), right = Math.min(x + size, room.right), bottom = Math.min(y + size, room.bottom);
        if (right <= left || bottom <= top) return;
        quad(batch(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA, TextureSetup.of(picture, RenderSystem.getSamplerCache().get(FilterMode.LINEAR))), Side.front(left, top, right - left, bottom - top),
            (left - x) / size, 1 - (top - y) / size, (right - x) / size, 1 - (bottom - y) / size, strong * 0x1010101);
    }
}
