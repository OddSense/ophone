package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The Measure app: a dot in the middle of the camera's picture that lies on whatever the player looks at. The plus starts a line there, and the next one
 * ends it. Everything is only drawn into the phone's picture, by where it is in the world, so nobody else sees any of it and it works on every server. As
 * on a real phone, lines can also be seen through whatever is in front of them, as their ends were in sight when they were set.
 * <p>
 * While the phone is held up, a left-click is the plus and a right-click takes back the last step, as there's no finger for the buttons then.
 */
final class MeasurePage extends Page implements Through {
    private enum Tab {
        MEASURE, LEVEL
    }

    private static final float BAR = Canvas.END - 13, HIGH = 12, KEYS = BAR - 10.5F, TOPS = Canvas.TOP + 7, PLUS = 7, SHUTTER = 4.2F, SMALL = 15;
    /** How long the app remembers what was measured after it's gone, how long it takes to find its way around at most, and what stays for how long. */
    private static final long FORGETS = 10 * 60_000, STARTS = 1700, LOOKS = 90, BLINK = 90, STAYS = 3500, LEAVES = 220, COPIED = 1400;
    private static final int GLASS = 0x8C26262A, LIGHTER = 0xA83E3E44;
    /** Heights only show for whoever isn't farther away than this. */
    private static final double NEAR = 40;
    /** How much of the picture somebody has to fill for their height to show, and for it to matter more than a rectangle there. */
    private static final float TALL = 0.08F, TALLER = 0.16F;

    final Viewfinder finder;
    final Lengths lengths = new Lengths();
    final LevelTab level = new LevelTab();
    /** What puts something into the clipboard. */
    Consumer<String> copies = text -> MinecraftClient.getInstance().keyboard.setClipboard(text);

    private Tab tab = Tab.MEASURE;
    private long drawn, begun, looked, snapped, blink = -BLINK, pressed = -1000, copied = -COPIED;
    /** Whether it has found its way around, which takes a small move, and where the player looked before that. */
    private boolean ready;
    private float fromYaw, fromPitch;
    private Vec3d from = Vec3d.ZERO;
    private boolean shoots;

    /** What the middle is on, and where the dot is on its way there. */
    private @Nullable Probe probe;
    private @Nullable Vec3d dot;
    /** A rectangle that was found by itself, and how much of it shows. */
    private Lengths.@Nullable Area offer, offered;
    private final Pull offers = new Pull(), lost = new Pull(), near = new Pull();
    private boolean beyond;
    /** Whoever's height shows. */
    private @Nullable LivingEntity tall;
    private final Pull stands = new Pull();

    /** What the card is about: something that was measured, or a height. */
    private @Nullable Object card;
    private final Pull opens = new Pull();

    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean moved;

    MeasurePage(Phone phone) {
        super(phone, App.MEASURE);
        finder = new Viewfinder(phone);
    }

    private static float shape() {
        return (float) Canvas.WIDTH / Canvas.HEIGHT;
    }

    private Scales scales() {
        return phone.look().scales;
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void opened() {
        begin();
        level.open();
        phone.aim();
    }

    private void begin() {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        begun = Util.getMeasuringTimeMs();
        // It knows its way around if there's something in the picture already.
        ready = player == null || !lengths.empty();
        if (player == null) return;
        fromYaw = player.getYaw();
        fromPitch = player.getPitch();
        from = player.getEyePos();
    }

    @Override
    void closed() {
        finder.close();
        keep(null);
        card = null;
        opens.part = 0;
        probe = null;
        dot = null;
        offer = offered = null;
        tall = null;
        shoots = false;
    }

    @Override
    boolean back() {
        if (card == null) return false;
        card = null;
        return true;
    }

    @Override
    public Viewfinder finder() {
        return finder;
    }

    @Override
    public boolean sees() {
        return tab == Tab.MEASURE;
    }

    private void choose(Tab to) {
        if (tab != to) {
            tab = to;
            card = null;
            finder.close();
            if (to == Tab.LEVEL) level.open();
            else begin();
        }
        phone.aim();
    }

    /** The plus. */
    @Override
    public void shoot() {
        if (tab == Tab.LEVEL) {
            level.tap();
            tick(1.5F);
            return;
        }
        if (card != null || !ready || probe == null && offer == null) return;
        boolean done = offer != null ? lengths.add(offer) : probe != null && lengths.add(probe.at());
        if (!done) return;
        offer = null;
        looked = 0;
        pressed = Util.getMeasuringTimeMs();
        tick(lengths.start() == null ? 1.7F : 1.4F);
    }

    @Override
    public void flip() {
        if (tab == Tab.MEASURE && card == null) undo();
        else if (tab == Tab.LEVEL) level.open();
    }

    @Override
    public void zoom(double in) {
        if (tab == Tab.MEASURE) finder.zoom(Math.max(1, finder.zoom() * (float) Math.pow(1.15, in)), false);
    }

    private void undo() {
        if (!lengths.undo()) return;
        card = null;
        looked = 0;
        tick(1.1F);
    }

    private static void tick(float pitch) {
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), pitch, 0.4F);
    }

    @Override
    void wheel(Vector2f at, double down) {
        zoom(-down);
    }

    @Override
    boolean key(KeyInput input) {
        if (!input.isEnterOrSpace()) return false;
        shoot();
        return true;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return card == null;
    }

    @Override
    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        moved = false;
    }

    @Override
    void drag(Vector2f at) {
        if (Math.abs(at.x - start.x) > 2 || Math.abs(at.y - start.y) > 2) moved = true;
        if (!moved) return;
        // The world comes along with the finger.
        MinecraftClient client = MinecraftClient.getInstance();
        float turn = client.options.getFov().getValue() / (float) Canvas.HEIGHT / finder.shown() / 0.15F;
        if (client.player != null) client.player.changeLookDirection((last.x - at.x) * turn, (last.y - at.y) * turn);
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (moved || at.x < Canvas.X) return;
        View view = tab == Tab.MEASURE && offer != null ? view(true) : null;
        // A touch on it also adds a rectangle.
        if (view != null && view.has(offer, at)) shoot();
        else if (tab == Tab.LEVEL) level.tap();
        phone.aim();
    }

    // ---------------------------------------------------------------- looking

    /** From places in the world to places on the glass. */
    private record View(Sight sight, float crop, float kept, Edges edges) {
        float @Nullable [] point(Vec3d at) {
            float[] in = sight.place(at, crop, kept);
            return in == null ? null : new float[]{Canvas.X + in[0] * Canvas.WIDTH, Canvas.Y + in[1] * Canvas.HEIGHT};
        }

        /** As much of it as can be seen. */
        float @Nullable [] line(Vec3d from, Vec3d to) {
            float[] in = sight.line(from, to, crop, kept);
            return in == null ? null : edges.line(new float[]{Canvas.X + in[0] * Canvas.WIDTH, Canvas.Y + in[1] * Canvas.HEIGHT, Canvas.X + in[2] * Canvas.WIDTH, Canvas.Y + in[3] * Canvas.HEIGHT});
        }

        /** All corners on the glass, or null if one of them is behind the camera. */
        float @Nullable [] corners(Lengths.Area area) {
            float[] all = new float[8];
            List<Vec3d> corners = area.corners();
            for (int i = 0; i < 4; i++) {
                float[] at = point(corners.get(i));
                if (at == null) return null;
                all[2 * i] = at[0];
                all[2 * i + 1] = at[1];
            }
            return all;
        }

        boolean has(Lengths.Area area, Vector2f at) {
            float[] all = corners(area);
            if (all == null) return false;
            int sides = 0;
            for (int i = 0; i < 8; i += 2) {
                int next = (i + 2) % 8;
                sides += Math.signum((all[next] - all[i]) * (at.y - all[i + 1]) - (all[next + 1] - all[i + 1]) * (at.x - all[i]));
            }
            return Math.abs(sides) == 4;
        }

        /** How many of the phone's pixels a block has there. */
        float block(Vec3d at) {
            return sight.size(at, crop, kept) * Canvas.HEIGHT;
        }
    }

    private @Nullable View view(boolean round) {
        Sight sight = finder.sight();
        return sight == null ? null : new View(sight, finder.crop(), shape(), Edges.glass(0, round));
    }

    private void see(long now, float seconds) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        Sight sight = finder.sight();
        if (player == null || sight == null) return;
        if (!ready) {
            double turned = Math.abs(Math.IEEEremainder(player.getYaw() - fromYaw, 360)) + Math.abs(player.getPitch() - fromPitch);
            ready = now - begun > 500 && (turned > 4 || player.getEyePos().distanceTo(from) > 0.25) || now - begun > STARTS;
        }
        if (!ready || card != null) {
            probe = null;
            dot = null;
            offer = null;
            return;
        }
        float crop = finder.crop(), kept = shape();
        Probe was = probe;
        probe = Probe.of(sight, crop, kept, lengths.points(), lengths.start());
        glide(was, now, seconds);
        if (now - looked < LOOKS) return;
        looked = now;
        beyond = probe == null && Probe.beyond(sight, crop, kept);
        boolean free = lengths.start() == null;
        tall = free ? tall(sight, crop, kept, TALLER) : null;
        offer = free && tall == null ? offer(sight, crop, kept) : null;
        if (free && tall == null && offer == null) tall = tall(sight, crop, kept, TALL);
        if (offer != null) offered = offer;
    }

    /** The dot goes quickly to where it snaps to, and doesn't lag behind once it's there. */
    private void glide(@Nullable Probe was, long now, float seconds) {
        if (probe == null) {
            dot = null;
            return;
        }
        boolean moves = probe.kind() == Probe.Kind.FREE || probe.kind() == Probe.Kind.EDGE || probe.kind() == Probe.Kind.LINE;
        if (was == null || was.kind() != probe.kind() || !moves && !Lengths.same(was.at(), probe.at())) snapped = now;
        float part = Math.min(1, (now - snapped) / 130F);
        dot = dot == null || part >= 1 ? probe.at() : dot.lerp(probe.at(), Math.max(part, 1 - Math.exp(-seconds * 30)));
    }

    /** At its edge, somebody wants one of its corners and not all of it. */
    private Lengths.@Nullable Area offer(Sight sight, float crop, float kept) {
        Lengths.Area found = Flats.in(sight, crop, kept, probe);
        if (found == null || lengths.has(found)) return null;
        if (probe == null) return found;
        Vec3d in = probe.at().subtract(found.a()), u = found.b().subtract(found.a()), v = found.d().subtract(found.a());
        double right = in.dotProduct(u) / u.lengthSquared(), down = in.dotProduct(v) / v.lengthSquared();
        return right < 0.01 || right > 0.99 || down < 0.01 || down > 0.99 ? null : found;
    }

    /** Whoever stands closest to the middle with all of them in the picture. Nobody finds somebody invisible with this, or somebody behind a wall. */
    private static @Nullable LivingEntity tall(Sight sight, float crop, float kept, float smallest) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return null;
        LivingEntity best = null;
        double least = 0.3;
        for (Entity one : client.world.getEntities()) {
            if (!(one instanceof LivingEntity who) || one == client.player || !Scene.counts(one) || who.isInvisible() || who.isSpectator() || who.isDead()) continue;
            Box box = Scene.box(one);
            if (box.getCenter().distanceTo(sight.eye()) > NEAR) continue;
            float[] in = sight.rect(box, crop, kept);
            if (in == null || in[0] < 0 || in[1] < 0 || in[2] > 1 || in[3] > 1 || in[3] - in[1] < smallest) continue;
            double off = Math.hypot(((in[0] + in[2]) / 2 - 0.5) * kept, (in[1] + in[3]) / 2 - 0.5);
            if (off >= least || !sight.sees(box, crop, kept)) continue;
            least = off;
            best = who;
        }
        return best;
    }

    // ---------------------------------------------------------------- a photo of it

    /** What has been measured is part of the picture, and the buttons aren't. */
    private @Nullable Easel shot;
    private long taken, gone;
    private @Nullable Path file;

    private void keep(@Nullable Easel next) {
        if (shot != null) shot.close();
        shot = next;
        file = null;
        gone = 0;
        taken = Util.getMeasuringTimeMs();
    }

    private void photo() {
        int high = Within.of(MinecraftClient.getInstance().getFramebuffer().textureHeight, 800, 2160), wide = Math.round(high * shape());
        Easel easel = new Easel(wide, high);
        try {
            easel.draw(c -> {
                finder.draw(c, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT);
                View view = view(false);
                if (view == null) return;
                List<Pill> pills = new ArrayList<>();
                marks(c, view, pills);
                height(c, view, pills, 1);
                for (Pill pill : pills) pill(c, pill, false);
            });
        } catch (RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't take a picture of what was measured", e);
            easel.close();
            return;
        }
        blink = Util.getMeasuringTimeMs();
        Notices.sound(SoundEvents.ITEM_SPYGLASS_USE, 1.4F, 1);
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.8F, 0.5F);
        Facts.Fact fact = Facts.here(false, finder.zoom());
        fact.seen.addAll(finder.players(shape()));
        fact.scene = finder.scene(shape());
        keep(easel);
        var device = RenderSystem.getDevice();
        GpuBuffer buffer = device.createBuffer(() -> "oPhone measure", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, wide * high * 4);
        device.createCommandEncoder().copyTextureToBuffer(easel.picture(), buffer, 0, () -> {
            NativeImage image = new NativeImage(wide, high, false);
            try (buffer; var view = device.createCommandEncoder().mapBuffer(buffer, true, false)) {
                long from = MemoryUtil.memAddress(view.data());
                int row = wide * 4;
                // The graphics chip starts at the bottom.
                for (int y = 0; y < high; y++) MemoryUtil.memCopy(from + (long) (high - 1 - y) * row, image.imageId() + (long) y * row, row);
            }
            phone.photos.keep(image, fact, saved -> {
                if (shot == easel) file = saved;
            });
        }, 0);
    }

    /** It waits in the corner for a moment, and a press opens it. */
    private void shot(Canvas c, long now) {
        if (shot == null || shot.view() == null) return;
        if (gone == 0 && now - taken > STAYS) gone = now;
        if (gone != 0 && now - gone > LEAVES) {
            keep(null);
            return;
        }
        float wide = SMALL * shape(), y = KEYS - SMALL / 2, left = Canvas.MIDDLE - 30.5F, part = Math.clamp((now - taken) / 260F, 0, 1);
        part = 1 - (1 - part) * (1 - part);
        float x = left - (gone == 0 ? 0 : (wide + 12) * (float) Math.pow((now - gone) / (float) LEAVES, 1.6));
        c.larger(x + wide / 2, KEYS, 0.7F + 0.3F * part, () -> {
            c.box(x - 0.6F, y - 0.6F, wide + 1.2F, SMALL + 1.2F, 2.2F, Canvas.WHITE);
            c.image(shot.view(), FilterMode.LINEAR, x, y, wide, SMALL, 1.7F, 0, 1, 1, 0);
        });
        if (gone == 0) c.spot(x - 1, y - 1, wide + 2, SMALL + 2, () -> {
            if (file != null) phone.photo(file);
        });
    }

    // ---------------------------------------------------------------- drawing

    @Override
    boolean night() {
        return true;
    }

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        if (!phone.again) {
            if (drawn != 0 && now - drawn > FORGETS) lengths.forget();
            drawn = now;
        }
        lengths.in(MinecraftClient.getInstance().world);
        c.accent = Canvas.YELLOW;
        if (tab == Tab.LEVEL) {
            level.draw(c, seconds);
            tabs(c);
            return;
        }
        if (!phone.again) {
            finder.look(false, seconds);
            see(now, seconds);
            if (shoots) photo();
            shoots = false;
            offers.go(offer != null, seconds * 14);
            stands.go(tall != null, seconds * 14);
            lost.go(ready && probe == null && tall == null && card == null, seconds * (probe == null ? 3 : 20));
            near.go(probe != null && probe.kind() != Probe.Kind.FREE, seconds * 22);
            opens.go(card != null, seconds * 18);
        }
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        finder.fill(c);
        View view = view(true);
        List<Pill> pills = new ArrayList<>();
        if (view != null) {
            marks(c, view, pills);
            offer(c, view);
            pending(c, view, pills);
            height(c, view, pills, stands.part);
            for (Pill pill : pills) pill(c, pill, card == null);
            if (ready && card == null) aim(c, view);
        }
        if (now - blink < BLINK) c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        if (!ready) begins(c, now);
        else if (lost.part > 0.5F) hint(c, Canvas.say(beyond ? "measure.closer" : "measure.surface"));
        keys(c, now);
        shot(c, now);
        tabs(c);
        if (opens.part > 0.01F) card(c, now);
    }

    /** White with a soft edge, so it can be seen on everything. */
    private static void line(Canvas c, float @Nullable [] at, float wide, int color) {
        if (at == null) return;
        c.line(at[0], at[1], at[2], at[3], wide + 0.5F, 0x2E000000);
        c.line(at[0], at[1], at[2], at[3], wide, color);
    }

    private static void end(Canvas c, View view, Vec3d at, float radius, int color) {
        float[] in = view.point(at);
        if (in == null || !view.edges.has(in[0], in[1])) return;
        c.disc(in[0], in[1], radius + 0.3F, 0x33000000);
        c.disc(in[0], in[1], radius, color);
    }

    /** Everything that's done. */
    private void marks(Canvas c, View view, List<Pill> pills) {
        for (Lengths.Mark mark : lengths.marks()) {
            if (mark instanceof Lengths.Area area) area(c, view, area, pills);
            if (!(mark instanceof Lengths.Line one)) continue;
            line(c, view.line(one.from(), one.to()), 0.6F, Canvas.WHITE);
            ruler(c, view, one);
            end(c, view, one.from(), 0.95F, Canvas.WHITE);
            end(c, view, one.to(), 0.95F, Canvas.WHITE);
            pill(view, one.from(), one.to(), scales().length(one.length()), one, pills);
        }
    }

    private void area(Canvas c, View view, Lengths.Area area, List<Pill> pills) {
        float[] corners = view.corners(area);
        if (corners != null) view.edges.fill(c, corners, 0x2EFFFFFF);
        List<Vec3d> at = area.corners();
        // Thin ones through its middle, where its size is.
        for (int i = 0; i < 2; i++) {
            float[] thin = view.line(at.get(i).lerp(at.get(i + 1), 0.5), at.get(i + 2).lerp(at.get((i + 3) % 4), 0.5));
            if (thin != null) c.line(thin[0], thin[1], thin[2], thin[3], 0.18F, 0x8CFFFFFF);
        }
        for (int i = 0; i < 4; i++) line(c, view.line(at.get(i), at.get((i + 1) % 4)), 0.6F, Canvas.WHITE);
        for (Vec3d one : at) end(c, view, one, 0.95F, Canvas.WHITE);
        float[] longest = null;
        for (int i = 0; i < 2; i++) {
            // On the side that's closer.
            Vec3d a = at.get(i), b = at.get(i + 1), d = at.get(i + 2), e = at.get((i + 3) % 4);
            boolean other = length(view.line(d, e)) > length(view.line(a, b));
            pill(view, other ? d : a, other ? e : b, scales().length(a.distanceTo(b)), area, pills);
            float[] through = view.line(b.lerp(d, 0.5), a.lerp(e, 0.5));
            if (longest == null || length(through) > length(longest)) longest = through;
        }
        float[] middle = view.point(area.middle());
        if (middle != null && longest != null && view.edges.has(middle[0], middle[1]) && length(longest) > 15) pills.add(new Pill(scales().area(area.size()), middle[0], middle[1], angle(longest), area));
    }

    private static float length(float @Nullable [] line) {
        return line == null ? 0 : (float) Math.hypot(line[2] - line[0], line[3] - line[1]);
    }

    /** From close by, a line has a mark for each block. */
    private static void ruler(Canvas c, View view, Lengths.Line line) {
        double length = line.length();
        float[] all = view.line(line.from(), line.to());
        if (all == null || length < 1 || length(all) < 12) return;
        Vec3d way = line.to().subtract(line.from()).normalize();
        float[] before = view.point(line.from());
        for (int i = 1; i < length - 0.05; i++) {
            float[] at = view.point(line.from().add(way.multiply(i)));
            float far = at == null || before == null ? 0 : (float) Math.hypot(at[0] - before[0], at[1] - before[1]);
            if (far > 3 && view.edges.has(at[0], at[1])) {
                float much = Math.min(1, (far - 3) / 3), long_ = i % 5 == 0 ? 1.9F : 1.2F, dx = (at[1] - before[1]) / far * long_, dy = -(at[0] - before[0]) / far * long_;
                c.line(at[0] - dx, at[1] - dy, at[0] + dx, at[1] + dy, 0.35F, Math.round(255 * much) << 24 | 0xFFFFFF);
            }
            before = at;
        }
    }

    /** The line that isn't done yet, which follows the dot, in the same yellow dots as on the app's icon. */
    private void pending(Canvas c, View view, List<Pill> pills) {
        Vec3d start = lengths.start();
        if (start == null) return;
        if (probe != null && dot != null && !Lengths.same(start, probe.at())) {
            guide(c, view, start, probe.at());
            float[] at = view.line(start, dot);
            float far = length(at);
            for (float along = 0; at != null && along < far; along += 2.3F) {
                float x = at[0] + (at[2] - at[0]) * along / far, y = at[1] + (at[3] - at[1]) * along / far;
                c.disc(x, y, 0.75F, 0x33000000);
                c.disc(x, y, 0.5F, Canvas.YELLOW);
            }
            pill(view, start, dot, scales().length(start.distanceTo(probe.at())), null, pills);
        }
        end(c, view, start, 1.25F, Canvas.YELLOW);
    }

    /** Thin and dashed, all the way across, if it goes straight along the blocks. */
    private static void guide(Canvas c, View view, Vec3d start, Vec3d to) {
        Direction.Axis axis = Lengths.straight(start, to);
        if (axis == null) return;
        Vec3d far = Vec3d.ZERO.withAxis(axis, Probe.FAR);
        float[] at = view.line(start.subtract(far), start.add(far));
        float length = length(at);
        for (float along = 0; at != null && along < length; along += 3.4F) {
            float dx = (at[2] - at[0]) / length, dy = (at[3] - at[1]) / length, end = Math.min(length, along + 1.9F);
            c.line(at[0] + dx * along, at[1] + dy * along, at[0] + dx * end, at[1] + dy * end, 0.22F, 0xB3FFFFFF);
        }
    }

    private void offer(Canvas c, View view) {
        if (offered == null || offers.part < 0.01F) return;
        float[] corners = view.corners(offered);
        if (corners == null) return;
        int much = Math.round(255 * offers.part);
        view.edges.fill(c, corners, Math.round(much * 0.16F) << 24 | 0xFFFFFF);
        // Only its corners, until it's really one.
        for (int i = 0; i < 4; i++) {
            float x = corners[2 * i], y = corners[2 * i + 1];
            for (int by : new int[]{1, 3}) {
                int next = (i + by) % 4;
                float dx = corners[2 * next] - x, dy = corners[2 * next + 1] - y, part = Math.min(0.5F, 5 / Math.max(0.1F, (float) Math.hypot(dx, dy)));
                float[] at = view.edges.line(new float[]{x, y, x + dx * part, y + dy * part});
                if (at != null) c.line(at[0], at[1], at[2], at[3], 0.6F, much << 24 | 0xFFFFFF);
            }
        }
    }

    /** A line on top of somebody's head, with how tall they are right below it. Somebody far away would be hidden behind that, so there it's above. */
    private void height(Canvas c, View view, List<Pill> pills, float much) {
        LivingEntity who = tall;
        if (who == null || much < 0.01F) return;
        Box box = Scene.box(who);
        Vec3d top = new Vec3d((box.minX + box.maxX) / 2, box.maxY, (box.minZ + box.maxZ) / 2), way = top.subtract(view.sight.eye());
        if (way.horizontalLengthSquared() < 0.01) return;
        Vec3d side = new Vec3d(-way.z, 0, way.x).normalize().multiply(Math.max(0.4, box.getLengthX() * 0.8) * much);
        line(c, view.line(top.subtract(side), top.add(side)), 0.6F, Canvas.WHITE);
        float[] at = view.point(top);
        boolean small = who.getHeight() * view.block(top) < 40;
        if (at != null && much > 0.6F) pills.add(new Pill(scales().length(who.getHeight()), at[0], at[1] + (small ? -4.2F : 4.2F), 0, who));
    }

    // ---------------------------------------------------------------- lengths

    /** @param angle how far it's turned, so it lies along its line. @param of what a press tells more about, or null if it isn't done yet */
    private record Pill(String text, float x, float y, float angle, @Nullable Object of) {
    }

    private static final float TEXT = 0.37F, THICK = 5.2F;
    private static final double FLIPS = Math.toRadians(78);

    /** Never upside down. Everything that goes about straight up is read upward, so it doesn't flip back and forth there. */
    private static float angle(float[] line) {
        double turn = Math.atan2(line[3] - line[1], line[2] - line[0]);
        if (turn > FLIPS) turn -= Math.PI;
        else if (turn <= FLIPS - Math.PI) turn += Math.PI;
        return (float) turn;
    }

    private static float wide(String text, boolean opens) {
        return Letters.SEMIBOLD.width(text) * TEXT + (opens ? 6.6F : 4.4F);
    }

    /** In the middle of a line, or of what can be seen of it between the buttons. On one that's very short it's next to it. */
    private static void pill(View view, Vec3d from, Vec3d to, String text, @Nullable Object of, List<Pill> pills) {
        float[] line = view.line(from, to);
        float length = length(line);
        if (line == null || length < 2) return;
        float[] middle = view.point(from.lerp(to, 0.5));
        float angle = angle(line), wide = wide(text, of != null), cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
        float high = (wide * Math.abs(sin) + THICK * Math.abs(cos)) / 2, top = TOPS + 6, bottom = KEYS - PLUS - 1;
        if (middle == null || !Edges.between(top + high, bottom - high).has(middle[0], middle[1])) {
            float[] clear = Edges.between(top, bottom).line(line);
            if (clear == null) clear = line;
            middle = new float[]{(clear[0] + clear[2]) / 2, (clear[1] + clear[3]) / 2};
        }
        float x = middle[0], y = middle[1], left = Canvas.MIDDLE - PLUS - 1 - wide / 2;
        // Close to the feet a line goes along behind the plus.
        if (Math.abs(y - KEYS) < PLUS + high && Math.abs(x - Canvas.MIDDLE) < PLUS + wide / 2 && cos > 0.7F && Math.min(line[0], line[2]) < left) {
            y += (left - x) * sin / cos;
            x = left;
        }
        if (length < wide * 0.9F) {
            float up = THICK / 2 + 1.6F;
            x += sin * up;
            y -= cos * up;
        }
        pills.add(new Pill(text, x, y, angle, of));
    }

    private void pill(Canvas c, Pill pill, boolean press) {
        boolean opens = pill.of != null;
        float wide = wide(pill.text, opens), cos = Math.abs((float) Math.cos(pill.angle)), sin = Math.abs((float) Math.sin(pill.angle));
        float halfX = (wide * cos + THICK * sin) / 2, halfY = (wide * sin + THICK * cos) / 2;
        float x = Within.of(pill.x, Canvas.X + 2 + halfX, Canvas.RIGHT - 2 - halfX), y = Within.of(pill.y, Canvas.TOP + 1 + halfY, Canvas.BOTTOM - 2 - halfY);
        boolean lit = press && opens && c.lit(c.spot(x - halfX - 0.5F, y - halfY - 0.5F, 2 * halfX + 1, 2 * halfY + 1, () -> {
            card = pill.of;
            copied = -COPIED;
        }));
        Paint.Shift was = c.paint.shift();
        if (pill.angle != 0 && was.sin() == 0) c.paint.shift(new Paint.Shift(was.x(), was.y(), was.size(), x, y, (float) Math.cos(pill.angle), (float) Math.sin(pill.angle)));
        c.loose();
        float left = x - wide / 2, top = y - THICK / 2;
        c.box(left - 0.3F, top - 0.1F, wide + 0.6F, THICK + 0.6F, THICK / 2 + 0.3F, 0x2E000000);
        c.box(left, top, wide, THICK, THICK / 2, lit ? 0xFFE2E2E6 : Canvas.WHITE);
        c.text(Letters.SEMIBOLD.of(pill.text), left + 2.2F, y - 3.5F * TEXT, TEXT, Canvas.BLACK);
        if (opens) {
            float at = left + wide - 2.7F;
            c.path(new float[]{at, y - 1, at + 0.95F, y, at, y + 1}, 0.42F, false, 0xFF9A9AA0);
        }
        c.sides(Canvas.X, Canvas.RIGHT);
        c.paint.shift(was);
    }

    // ---------------------------------------------------------------- the dot

    /** The ring lies on the surface, and gets smaller where it has found something. */
    private void aim(Canvas c, View view) {
        float x = Canvas.MIDDLE, y = Canvas.Y + Canvas.HEIGHT / 2F;
        if (probe == null || dot == null) {
            if (tall != null) return;
            for (int i = 0; i < 4; i++) c.arc(x, y, 4.4F, 0.45F, i / 4F + 0.04F, i / 4F + 0.21F, 0xB3FFFFFF, 0xB3FFFFFF);
            return;
        }
        float[] at = view.point(dot);
        float block = view.block(dot), beat = Math.clamp((Util.getMeasuringTimeMs() - pressed) / 220F, 0, 1), size = (4.6F - 1.7F * near.part) * (1 + 0.35F * (1 - beat));
        if (at == null || block <= 0) return;
        Direction.Axis[] on = Probe.flat(probe.side());
        float[] ring = new float[2 * 40];
        for (int i = 0; i < 40; i++) {
            double turn = Math.PI * 2 * i / 40, far = size / block;
            float[] one = view.point(dot.add(Vec3d.ZERO.withAxis(on[0], Math.cos(turn) * far).withAxis(on[1], Math.sin(turn) * far)));
            if (one == null) return;
            ring[2 * i] = one[0];
            ring[2 * i + 1] = one[1];
        }
        c.path(ring, 0.95F, true, 0x2E000000);
        c.path(ring, 0.5F, true, 0xF2FFFFFF);
        c.disc(at[0], at[1], 1.15F, 0x33000000);
        c.disc(at[0], at[1], 0.85F, lengths.start() == null ? Canvas.WHITE : Canvas.YELLOW);
    }

    // ---------------------------------------------------------------- what's on top of the picture

    private static void hint(Canvas c, String text) {
        float size = 0.4F, wide = c.boldWidth(text) * size + 8, y = Canvas.TOP + 17;
        c.glass(Canvas.MIDDLE - wide / 2, y, wide, 7.6F, 3.8F, GLASS);
        c.boldCentered(text, Canvas.MIDDLE, y + 3.8F - 3.5F * size, size, Canvas.WHITE);
    }

    /** A small phone that shows how, as on a real one. */
    private static void begins(Canvas c, long now) {
        float way = (float) Math.sin(now / 420.0), x = Canvas.MIDDLE + way * 9, y = Canvas.Y + Canvas.HEIGHT / 2F - 4, wide = 9, high = 18;
        c.line(Canvas.MIDDLE - 15, y + high / 2 + 3, Canvas.MIDDLE + 15, y + high / 2 + 3, 0.4F, 0x8CFFFFFF);
        c.box(x - wide / 2, y - high / 2, wide, high, 2, 0x66000000);
        c.band(x - wide / 2, y - high / 2, wide, high, 2, 0.6F, Canvas.WHITE);
        c.box(x - 1.4F, y - high / 2 + 1.3F, 2.8F, 0.9F, 0.45F, Canvas.WHITE);
        hint(c, Canvas.say("measure.start"));
    }

    private void keys(Canvas c, long now) {
        if (lengths.changed()) {
            boolean lit = c.lit(c.spot(Canvas.X + 2.5F, TOPS - 6, 12, 12, this::undo));
            c.glass(Canvas.X + 4, TOPS - 4.9F, 9.8F, 9.8F, 4.9F, lit ? LIGHTER : GLASS);
            c.mark(Canvas.Mark.UNDO, Canvas.X + 6, TOPS - 2.9F, 5.8F, Canvas.WHITE);
        }
        if (!lengths.empty()) {
            String text = Canvas.say("clear");
            float size = 0.42F, wide = c.boldWidth(text) * size + 7, x = Canvas.RIGHT - 4 - wide;
            boolean lit = c.lit(c.spot(x - 1, TOPS - 6, wide + 2, 12, () -> {
                lengths.clear();
                looked = 0;
                tick(1.1F);
            }));
            c.glass(x, TOPS - 4.9F, wide, 9.8F, 4.9F, lit ? LIGHTER : GLASS);
            c.boldCentered(text, x + wide / 2, TOPS - 3.5F * size, size, Canvas.WHITE);
        }
        boolean can = ready && (probe != null || offer != null);
        float beat = Math.clamp((now - pressed) / 220F, 0, 1), size = PLUS * (1 - 0.1F * (float) Math.sin(Math.PI * beat)), x = Canvas.MIDDLE;
        boolean lit = c.lit(c.spot(x - PLUS, KEYS - PLUS, 2 * PLUS, 2 * PLUS, this::shoot));
        c.glass(x - size, KEYS - size, 2 * size, 2 * size, size, !can ? 0x70D8D8DE : lit ? 0xFFE4E4E8 : 0xE8F8F8FA);
        int ink = can ? Canvas.BLACK : 0x73000000;
        c.line(x - 2.6F, KEYS, x + 2.6F, KEYS, 0.75F, ink);
        c.line(x, KEYS - 2.6F, x, KEYS + 2.6F, 0.75F, ink);
        float right = Math.min(Canvas.RIGHT - 7.5F, Canvas.MIDDLE + 28.5F);
        lit = c.lit(c.spot(right - 5, KEYS - 5, 10, 10, () -> shoots = true));
        c.disc(right, KEYS, SHUTTER + 0.3F, 0x26000000);
        c.disc(right, KEYS, SHUTTER, Canvas.WHITE);
        c.disc(right, KEYS, 3.25F, 0xFF1A1A1C);
        c.disc(right, KEYS, 2.95F, lit ? 0xFFD0D0D4 : Canvas.WHITE);
    }

    private void tabs(Canvas c) {
        float wide = Math.min(Canvas.WIDTH - 6, 50), x = Canvas.MIDDLE - wide / 2, part = wide / 2;
        // The level can be all white behind it.
        c.glass(x, BAR, wide, HIGH, HIGH / 2, tab == Tab.LEVEL ? 0xD02A2A2E : GLASS);
        for (Tab one : Tab.values()) {
            boolean on = tab == one, lit = c.lit(c.spot(x, BAR, part, HIGH, () -> choose(one)));
            if (on || lit) c.box(x + 0.6F, BAR + 0.6F, part - 1.2F, HIGH - 1.2F, HIGH / 2 - 0.6F, on ? 0x33FFFFFF : 0x1AFFFFFF);
            int color = on ? Canvas.YELLOW : Canvas.WHITE;
            float middle = x + part / 2;
            if (one == Tab.MEASURE) ruler(c, middle, BAR + 4.1F, color);
            else bubble(c, middle, BAR + 4.1F, color);
            c.boldCentered(one == Tab.MEASURE ? app.title() : Canvas.say("measure.level"), middle, BAR + 7.6F, 0.3F, color);
            x += part;
        }
    }

    /** A small ruler. */
    private static void ruler(Canvas c, float x, float y, int color) {
        c.band(x - 4, y - 1.7F, 8, 3.4F, 0.9F, 0.5F, color);
        for (int i = 0; i < 6; i++) c.rect(x - 2.75F + i * 1.1F - 0.15F, y - 0.1F + (i % 2 == 0 ? 0 : 0.5F), 0.3F, i % 2 == 0 ? 1.4F : 0.9F, color);
    }

    /** And a small level, with its bubble in the middle. */
    private static void bubble(Canvas c, float x, float y, int color) {
        c.band(x - 4, y - 1.7F, 8, 3.4F, 0.9F, 0.5F, color);
        c.rect(x - 1.75F, y - 1.5F, 0.3F, 3, color);
        c.rect(x + 1.45F, y - 1.5F, 0.3F, 3, color);
        c.disc(x, y - 0.1F, 0.85F, color);
    }

    // ---------------------------------------------------------------- the card

    private static final float SIDE = 4.2F, LINES = 11;

    /** Everything about one of them: how long it is in both units, and how many blocks that are. */
    private void card(Canvas c, long now) {
        float part = opens.part;
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x80 * part) << 24);
        Object of = card;
        if (of == null) return;
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> card = null);
        Canvas.always(phone.look().dark, () -> c.larger(Canvas.MIDDLE, 74, 0.9F + 0.1F * part, () -> c.faint(part, () -> {
            switch (of) {
                case Lengths.Area area -> card(c, now, Canvas.say("measure.rectangle"), scales().sides(area.wide(), area.high()), scales().other().sides(area.wide(), area.high()),
                    new Fact(null, scales().area(area.size()), scales().other().area(area.size())), new Fact(Canvas.Mark.EXPAND, scales().exact(area.across()), scales().other().exact(area.across())));
                case Lengths.Line line -> line(c, now, line);
                case LivingEntity who -> card(c, now, Canvas.say("measure.height"), scales().exact(who.getHeight()), scales().other().exact(who.getHeight()), null, null);
                default -> {
                }
            }
        })));
    }

    private void line(Canvas c, long now, Lengths.Line line) {
        int[] all = new int[3];
        for (Direction.Axis axis : Direction.Axis.values()) all[axis.ordinal()] = Lengths.blocks(line.from(), line.to(), axis);
        Direction.Axis straight = Lengths.straight(line.from(), line.to());
        // One that's at an angle fits into a box of this many.
        StringBuilder blocks = new StringBuilder();
        if (straight != null) blocks.append(all[straight.ordinal()]);
        else for (int one : all) if (one > 1) blocks.append(blocks.isEmpty() ? "" : " \u00D7 ").append(one);
        if (blocks.isEmpty()) blocks.append(1);
        Vec3d way = line.to().subtract(line.from());
        double across = way.horizontalLength(), up = Math.abs(way.y);
        card(c, now, Canvas.say("measure.length"), scales().exact(line.length()), scales().other().exact(line.length()),
            new Fact(null, Canvas.say(blocks.toString().equals("1") ? "units.block" : "units.many", blocks), Canvas.say("measure.ends")),
            across < Lengths.SAME || up < Lengths.SAME ? null : new Fact(null, "\u2194 " + scales().length(across), "\u2195 " + scales().length(up)));
    }

    /** @param mark what's in front of both lines, or null */
    private record Fact(Canvas.@Nullable Mark mark, String above, String below) {
    }

    private void card(Canvas c, long now, String title, String main, String other, @Nullable Fact left, @Nullable Fact right) {
        float wide = Math.min(Canvas.WIDTH - 2 * SIDE, 74), x = Canvas.MIDDLE - wide / 2, room = wide - 10, high = 31 + (left == null ? 0 : 17) + LINES, y = 74 - high / 2, middle = Canvas.MIDDLE;
        c.box(x, y, wide, high, 6.5F, Canvas.CARD);
        c.spot(x, y, wide, high, () -> {
        });
        c.boldCentered(title, middle, y + 4.2F, 0.4F, Canvas.SOFT);
        boolean shut = c.lit(c.spot(x + wide - 10, y, 10, 10, () -> card = null));
        c.mark(Canvas.Mark.CROSS, x + wide - 7.8F, y + 3, 4.6F, shut ? Canvas.INK : Canvas.SOFT);
        float size = Math.min(1.3F, room / c.width(main));
        c.centered(main, middle, y + 15 - 3.5F * size, size, Canvas.INK);
        c.centered(other, middle, y + 23.2F, Math.min(0.6F, room / c.width(other)), Canvas.SOFT);
        float at = y + 31;
        if (left != null) {
            c.rect(x + 3.5F, at, wide - 7, 0.25F, Canvas.LINE);
            float half = right == null ? wide : wide / 2;
            fact(c, left, x + half / 2, at, half - 5);
            if (right != null) {
                c.rect(middle - 0.12F, at + 2.7F, 0.25F, 11.6F, Canvas.LINE);
                fact(c, right, x + wide - half / 2, at, half - 5);
            }
            at += 17;
        }
        c.rect(x, at, wide, 0.25F, Canvas.LINE);
        boolean done = now - copied < COPIED;
        boolean lit = c.lit(c.spot(x, at, wide, LINES, () -> {
            copies.accept(main);
            copied = Util.getMeasuringTimeMs();
        }));
        c.boldCentered(Canvas.say(done ? "copied" : "copy"), middle, at + LINES / 2 - 1.6F, 0.46F, lit ? Canvas.mix(Canvas.BLUE, Canvas.INK, 0.25F) : Canvas.BLUE);
    }

    private static void fact(Canvas c, Fact fact, float middle, float y, float room) {
        float mark = fact.mark == null ? 0 : 4.6F, size = Math.min(0.5F, (room - mark) / Math.max(c.width(fact.above), c.width(fact.below)));
        for (int i = 0; i < 2; i++) {
            String text = i == 0 ? fact.above : fact.below;
            float wide = c.width(text) * size + mark, x = middle - wide / 2, top = y + 4 + i * 5.6F;
            if (fact.mark != null) c.mark(fact.mark, x - 0.4F, top - 0.2F, 3.9F, Canvas.SOFT);
            c.text(text, x + mark, top, size, Canvas.SOFT);
        }
    }
}
