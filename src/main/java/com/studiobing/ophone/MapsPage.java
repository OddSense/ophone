package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The world like a model on a table. Dragging moves it, the wheel zooms, and a tap picks a place. */
final class MapsPage extends Page {
    private static final int ROUTE = Canvas.BLUE;
    private static final float CLOSEST = 4, FARTHEST = 0.125F;

    /** The place on the map in the middle of the screen, or wherever the player is. See {@link Tracer}. */
    private double x, v;
    private boolean follows = true;
    /** How many of the phone's pixels a block is wide. */
    private float zoom = 1;
    private Places.@Nullable Place picked;
    /** The list of places is open, and how far it has come up. */
    private boolean listing;
    private final Pull list = new Pull(), card = new Pull();
    private Places.@Nullable Place carded;
    private boolean dragging;
    private @Nullable Vector2f last;
    private float moved;
    private final Field name = new Field(24), search = new Field(60);
    private long drawn;
    private final PlaceSheet share;

    MapsPage(Phone phone) {
        super(phone, App.MAPS);
        share = new PlaceSheet(phone);
    }

    @Override
    void closed() {
        name.focused = false;
        share.close();
    }

    @Override
    boolean back() {
        if (share.back()) return true;
        if (name.focused) name.focused = false;
        else if (listing) shut();
        else if (picked != null) picked = null;
        else return false;
        return true;
    }

    static @Nullable String world() {
        var world = MinecraftClient.getInstance().world;
        return world == null ? null : Atlas.name(world);
    }

    /** What's on the map right now. */
    private List<Places.Place> here() {
        String world = world();
        List<Places.Place> here = new ArrayList<>(phone.places.all());
        Places.Place death = Places.death();
        if (death != null) here.addFirst(death);
        here.removeIf(place -> !place.world().equals(world));
        return here;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return !listing && !share.isOpen() && at.y >= Canvas.Y && at.y < Canvas.BOTTOM;
    }

    @Override
    void down(Vector2f at) {
        name.focused = false;
        dragging = true;
        last = new Vector2f(at);
        moved = 0;
    }

    @Override
    void drag(Vector2f at) {
        if (!dragging || last == null) return;
        moved += at.distance(last);
        if (moved > 2) {
            follows = false;
            x -= (at.x - last.x) / zoom;
            v -= (at.y - last.y) / zoom / LOW;
        }
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (!dragging) return;
        dragging = false;
        if (moved > 2) return;
        Places.Place near = null;
        for (Places.Place place : here()) {
            // A pin's point is on the place, and the rest of it is above.
            float px = showX(place.x() + 0.5), py = showY(place) - 4;
            if (Math.abs(px - at.x) < 5 && Math.abs(py - at.y) < 6) near = place;
        }
        String world = world();
        if (near != null) picked = near;
        else if (picked != null) picked = null;
        else if (world != null) {
            int[] ground = phone.atlas.under((int) Math.floor(x + (at.x - Canvas.MIDDLE) / zoom), (int) Math.floor(v + (at.y - middle()) / zoom / LOW));
            picked = new Places.Place(Canvas.say("dropped_pin"), world, ground[0], ground[1]);
        }
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (share.isOpen()) return;
        if (listing) {
            super.wheel(at, down);
            return;
        }
        float to = Within.of(zoom * (float) Math.pow(1.25, -down), FARTHEST, CLOSEST);
        if (!follows) {
            // What's under the mouse stays there.
            x += (at.x - Canvas.MIDDLE) * (1 / zoom - 1 / to);
            v += (at.y - middle()) * (1 / zoom - 1 / to) / LOW;
        }
        zoom = to;
    }

    @Override
    boolean typing() {
        return name.focused || searches();
    }

    private boolean searches() {
        return listing && search.focused;
    }

    @Override
    void type(String text) {
        if (!searches()) {
            name.type(text);
            return;
        }
        search.type(text);
        scroll.at = 0;
    }

    @Override
    boolean key(KeyInput input) {
        if (searches()) {
            if (!input.isEnter()) return search.key(input);
            // The first one is what was meant.
            Places.Place typed = typed();
            List<Places.Place> all = found();
            if (typed != null) look(typed);
            else if (!search.text.isBlank() && !all.isEmpty()) look(all.getFirst());
            return true;
        }
        if (!name.focused) return false;
        if (!input.isEnter()) return name.key(input);
        name.focused = false;
        if (picked == null || name.text.isBlank()) return true;
        Places.Place renamed = picked.named(name.text);
        phone.places.rename(picked, name.text);
        picked = renamed;
        return true;
    }

    // ---------------------------------------------------------------- how it looks

    private static float middle() {
        return Canvas.Y + Canvas.HEIGHT / 2F;
    }

    private float showX(double block) {
        return (float) ((block - x) * zoom) + Canvas.MIDDLE;
    }

    private float showY(double down) {
        return (float) ((down - v) * zoom * LOW) + middle();
    }

    /** Where places are on the map, which takes some looking, so not in every frame. */
    private final Map<Places.Place, Integer> downs = new HashMap<>();
    private long found;

    private float showY(Places.Place place) {
        long now = Util.getMeasuringTimeMs();
        if (now - found > 1000) {
            found = now;
            downs.clear();
        }
        return showY(downs.computeIfAbsent(place, one -> phone.atlas.show(one.x(), one.z())) + 0.5);
    }

    /** How far down the map the player is. They're always on the ground there, so neither jumping, flying nor digging moves them away from their place. */
    static double down(ClientPlayerEntity player) {
        wants = ground(player);
        long now = Util.getMeasuringTimeMs();
        if (player != feet || Math.abs(wants - stood) > 24) stood = wants;
        else stood += (wants - stood) * (1 - Math.exp(-(now - looked) / 90.0));
        feet = player;
        looked = now;
        return player.getZ() - stood;
    }

    /** Someone this far below the top of the world is in a cave, and not just in a house. */
    private static final int DEEP = 16;

    /** The top of what's below somebody, however far that is. The map has no caves, so whoever's in one is on the ground above it. */
    private static double ground(ClientPlayerEntity player) {
        World world = player.getEntityWorld();
        int x = player.getBlockX(), z = player.getBlockZ();
        double y = player.getY();
        if (world.getChunkManager().getWorldChunk(x >> 4, z >> 4) == null) return player == feet ? wants : y;
        if (player.isTouchingWater()) {
            int up = player.getBlockY();
            while (up < world.getTopYInclusive() && !world.getFluidState(new BlockPos(x, up, z)).isEmpty()) up++;
            y = Math.max(y, up);
        } else if (!player.isOnGround()) y = top(world, x, y, z, player == feet ? wants : y);
        if (world.getDimension().hasCeiling()) return y;
        int sky = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
        return sky - y > DEEP ? top(world, x, sky, z, sky) : y;
    }

    /** @param none what it is over nothing at all */
    private static double top(World world, int x, double y, int z, double none) {
        BlockPos.Mutable at = new BlockPos.Mutable();
        for (int below = Math.min((int) Math.floor(y), world.getTopYInclusive()); below >= world.getBottomY(); below--) {
            BlockState state = world.getBlockState(at.set(x, below, z));
            if (state.isAir()) continue;
            double top = below + (state.getFluidState().isEmpty() ? Math.min(1, state.getCollisionShape(world, at).getMax(Direction.Axis.Y)) : 1);
            if (top > below && top <= y + 0.01) return top;
        }
        return none;
    }

    private static @Nullable ClientPlayerEntity feet;
    private static double stood, wants;
    private static long looked;

    /** The map is as dark as it is outside, and the top of it always is. */
    @Override
    boolean pale() {
        return false;
    }

    /** But what comes up from below is as light as everything else. */
    @Override
    boolean paleBelow() {
        return super.pale() && (listing || picked != null || share.isOpen() || phone.places.target() != null);
    }

    @Override
    void draw(Canvas c) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player != null && follows) {
            x = player.getX();
            v = down(player);
        }
        map(c, phone.atlas, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, x, v, zoom);

        Places.Place target = phone.places.target();
        String world = world();
        if (target != null && player != null && target.world().equals(world)) route(c, showX(player.getX()), showY(down(player)), showX(target.x() + 0.5), showY(target));
        for (Places.Place place : here()) if (!place.equals(picked)) pin(c, place, Canvas.RED);
        if (picked != null && picked.world().equals(world)) pin(c, picked, Canvas.BLUE);
        if (player != null) player(c, showX(player.getX()), showY(down(player)), player.getYaw());
        // So the clock can be read on snow too.
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Pose.STATUS + 6, 0, 0xA0000000, 0x78000000, 0x00000000);

        long now = System.nanoTime();
        float seconds = Math.min((now - drawn) / 1e9F, 0.1F);
        drawn = now;
        over(c, player, target, seconds);
        share.draw(c, seconds);
    }

    /** What's in front of the map. */
    private void over(Canvas c, @Nullable ClientPlayerEntity player, Places.@Nullable Place target, float seconds) {
        list.go(listing, seconds * 15);
        card.go(picked != null, seconds * 16);
        if (picked != null) carded = picked;
        if (list.part > 0) {
            list(c, player);
            return;
        }
        if (!follows) {
            float x = Canvas.RIGHT - 9, y = Canvas.TOP + 9;
            c.glass(x - 6, y - 6, 12, 12, 6, c.lit(c.spot(x - 6, y - 6, 12, 12, () -> follows = true)) ? Canvas.GRAY : Canvas.sheet());
            c.mark(Canvas.Mark.ARROW, x - 4, y - 4, 8, Canvas.BLUE);
        }
        if (card.part > 0 && carded != null) card(c, carded, player);
        else if (target != null) going(c, target, player);
        else {
            // The search at the bottom, which comes up with all the places.
            float y = Canvas.END - 15;
            Canvas.Spot spot = c.spot(Canvas.X + 3, y, Canvas.WIDTH - 6, 14, () -> {
                open();
                search.focused = true;
            });
            c.glass(Canvas.X + 3, y, Canvas.WIDTH - 6, 14, 7, c.lit(spot) ? Canvas.GRAY : Canvas.sheet());
            c.mark(Canvas.Mark.SEARCH, Canvas.X + 7.5F, y + 4, 6, Canvas.SOFT);
            c.text(c.fit(Canvas.say("search_maps"), 0.46F, Canvas.WIDTH - 24), Canvas.X + 16, y + 7 - 3.5F * 0.46F, 0.46F, Canvas.SOFT);
        }
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (share.isOpen()) return share.sheet(down);
        if (listing) return down > 0 && from.y >= LIST && (from.y < LIST + 14 || scroll.at == 0) ? sheet(list, Canvas.BOTTOM - LIST, open -> listing = open) : null;
        if (picked != null) return down > 0 && from.y >= Canvas.BOTTOM - CARD ? sheet(card, CARD, open -> {
            if (!open) picked = null;
        }) : null;
        if (down > 0 || phone.places.target() != null || from.y < Canvas.END - 15) return null;
        open();
        return sheet(list, Canvas.BOTTOM - LIST, open -> listing = open);
    }

    /** Goes there. */
    void look(Places.Place place) {
        picked = place;
        follows = false;
        shut();
        name.focused = false;
        share.close();
        x = place.x() + 0.5;
        // Above the card that comes up.
        v = phone.atlas.show(place.x(), place.z()) + 0.5 + 15 / zoom / LOW;
    }

    private void open() {
        listing = true;
        scroll.at = 0;
        search.set("", false);
        search.focused = false;
    }

    private void shut() {
        listing = search.focused = false;
    }

    /** What the numbers in the search lead to, which is a place that's there already if there's one. */
    private Places.@Nullable Place typed() {
        String world = world();
        Places.Place typed = world == null ? null : Places.typed(search.text, world);
        if (typed == null) return null;
        for (Places.Place one : phone.places.all()) if (one.x() == typed.x() && one.z() == typed.z() && one.world().equals(typed.world()) && (typed.y() == null || typed.y().equals(one.y()))) return one;
        return typed;
    }

    /** The places with what's in the search in their name. */
    private List<Places.Place> found() {
        String text = search.text.strip().toLowerCase(Locale.ROOT);
        List<Places.Place> all = here();
        if (!text.isEmpty()) all.removeIf(place -> !place.name().toLowerCase(Locale.ROOT).contains(text));
        return all;
    }

    /** It's looked at a little more from above than the map is made, which makes room for the walls without making everything flat. */
    static final float LOW = 0.76F;

    /** Draws a part of the world, also for the little one on the home screen. */
    static void map(Canvas c, Atlas atlas, float left, float top, float width, float height, float round, double x, double v, float zoom) {
        // At night the lamps are what's left to see.
        ClientWorld world = MinecraftClient.getInstance().world;
        boolean sky = world != null && world.getDimension().hasSkyLight() && !world.getDimension().hasCeiling();
        float night = sky ? 1 - Math.clamp((float) (Weather.height(world.getTimeOfDay()) + 0.12) / 0.4F, 0, 1) : 0;
        map(c, atlas, left, top, width, height, round, x, v, zoom, night);
    }

    /** @param night how dark it is, from 0 to 1 */
    static void map(Canvas c, Atlas atlas, float left, float top, float width, float height, float round, double x, double v, float zoom, float night) {
        float down = zoom * LOW;
        double fromX = x - width / 2 / zoom, fromV = v - height / 2 / down, toX = x + width / 2 / zoom, toV = v + height / 2 / down;
        int dark = Canvas.mix(Canvas.WHITE, 0xFF46558A, night) & 0xFFFFFF;
        paper(c, left, top, width, height, round, fromX, fromV, zoom);
        // Close up, every pixel stays sharp.
        GpuSampler sampler = zoom * c.paint.scale() > 6 ? RenderSystem.getSamplerCache().get(FilterMode.NEAREST) : Art.smooth();
        for (int rv = (int) Math.floor(fromV / Atlas.SIZE); rv <= Math.floor(toV / Atlas.SIZE); rv++) {
            for (int rx = (int) Math.floor(fromX / Atlas.SIZE); rx <= Math.floor(toX / Atlas.SIZE); rx++) {
                Atlas.Picture picture = atlas.picture(rx, rv);
                if (picture == null) continue;
                double startX = Math.max(fromX, (double) rx * Atlas.SIZE), startV = Math.max(fromV, (double) rv * Atlas.SIZE);
                double endX = Math.min(toX, (rx + 1.0) * Atlas.SIZE), endV = Math.min(toV, (rv + 1.0) * Atlas.SIZE);
                float u1 = (float) (startX / Atlas.SIZE - rx), v1 = (float) (startV / Atlas.SIZE - rv), u2 = (float) (endX / Atlas.SIZE - rx), v2 = (float) (endV / Atlas.SIZE - rv);
                float x1 = left + (float) ((startX - fromX) * zoom), y1 = top + (float) ((startV - fromV) * down), x2 = left + (float) ((endX - fromX) * zoom), y2 = top + (float) ((endV - fromV) * down);
                c.tile(picture.day(), sampler, Math.round(255 * picture.in()) << 24 | dark, left, top, width, height, round, x1, y1, x2, y2, u1, v1, u2, v2);
                if (night > 0 && picture.glow() != null) c.tile(picture.glow(), sampler, Math.round(255 * night * picture.in()) << 24 | 0xFFFFFF, left, top, width, height, round, x1, y1, x2, y2, u1, v1, u2, v2);
            }
        }
    }

    /** What's below the map: white with a grid, for where nobody has been yet. It moves along with the map. */
    static void paper(Canvas c, float left, float top, float width, float height, float round, double fromX, double fromV, float zoom) {
        c.box(left, top, width, height, round, 0xFFFBFBFA);
        // Always about the same size on the screen.
        double step = 1;
        while (step * zoom < 6.5) step *= 2;
        double steps = step / LOW;
        for (double x = Math.ceil(fromX / step) * step; (x - fromX) * zoom < width; x += step) {
            float at = left + (float) ((x - fromX) * zoom);
            c.part(left, top, width, height, round, at - 0.13F, top, at + 0.13F, top + height, 0xFFDEDEDC);
        }
        for (double v = Math.ceil(fromV / steps) * steps; (v - fromV) * zoom * LOW < height; v += steps) {
            float at = top + (float) ((v - fromV) * zoom * LOW);
            c.part(left, top, width, height, round, left, at - 0.13F, left + width, at + 0.13F, 0xFFDEDEDC);
        }
    }

    /** The blue dot, with a beam toward where the player looks. */
    static void player(Canvas c, float x, float y, float yaw) {
        double turn = Math.toRadians(yaw);
        float dx = (float) -Math.sin(turn), dy = (float) Math.cos(turn);
        c.shape(new float[]{x + dx * 6.4F, x - dy * 2.6F + dx * 1.6F, x + dy * 2.6F + dx * 1.6F}, new float[]{y + dy * 6.4F, y + dx * 2.6F + dy * 1.6F, y - dx * 2.6F + dy * 1.6F}, Canvas.BLUE);
        c.disc(x, y, 3.7F, Canvas.WHITE);
        c.disc(x, y, 2.8F, Canvas.BLUE);
    }

    private void pin(Canvas c, Places.Place place, int color) {
        pin(c, showX(place.x() + 0.5), showY(place), 1, color);
    }

    /** @param y where its point is */
    static void pin(Canvas c, float x, float y, float size, int color) {
        c.mark(Canvas.Mark.PIN, x - 4.4F * size, y - 8.3F * size, 8.8F * size, Canvas.WHITE);
        c.mark(Canvas.Mark.PIN, x - 4 * size, y - 8 * size, 8 * size, color);
    }

    private static void route(Canvas c, float x1, float y1, float x2, float y2) {
        float far = (float) Math.hypot(x2 - x1, y2 - y1);
        // Only the dots that can be on the screen.
        int most = Math.min(400, (int) (far / 3));
        for (int i = 2; i < most; i++) c.disc(x1 + (x2 - x1) * i * 3 / far, y1 + (y2 - y1) * i * 3 / far, 0.85F, ROUTE);
    }

    private static String far(Places.Place place, @Nullable ClientPlayerEntity player) {
        String world = world();
        if (player == null || !place.world().equals(world)) return "";
        return Canvas.say("blocks", Math.round(place.far(player.getX(), player.getZ())));
    }

    /** What comes up from below about a place. */
    private void card(Canvas c, Places.Place place, @Nullable ClientPlayerEntity player) {
        float y = Canvas.BOTTOM - CARD * card.part, high = CARD;
        c.spot(Canvas.X, y, Canvas.WIDTH, high, () -> {
        });
        sheet(c, y);
        boolean saved = phone.places.all().contains(place), death = place.equals(Places.death());
        float size = 0.6F, small = 0.43F;
        if (name.focused) name.draw(c, Canvas.X + 3, y + 4, Canvas.WIDTH - 28, 10, "", Canvas.GRAY);
        else {
            c.bold(c.boldFit(place.name(), size, Canvas.WIDTH - 33), Canvas.X + 5, y + 5, size, Canvas.INK);
            if (saved) c.spot(Canvas.X, y + 2, Canvas.WIDTH - 26, 11, () -> {
                name.set(place.name(), true);
                name.focused = true;
            });
        }
        String far = far(place, player);
        String at = place.at() + (far.isEmpty() ? "" : "  " + far);
        c.text(at, Canvas.X + 5, y + 14, Math.min(small, (Canvas.WIDTH - 10) / c.width(at)), Canvas.SOFT);
        c.round(Canvas.Mark.CROSS, Canvas.RIGHT - 8, y + 4, 9, Canvas.GRAY, Canvas.SOFT, () -> picked = null);
        float middle = Canvas.RIGHT - 18.5F;
        boolean lit = c.lit(c.spot(middle - 5, y + 3, 10, 11, () -> {
            name.focused = false;
            share.open(Pin.of(place, phone.atlas));
        }));
        c.disc(middle, y + 8.5F, 4.5F, lit ? Canvas.mix(Canvas.GRAY, Canvas.WHITE, 0.2F) : Canvas.GRAY);
        c.mark(Canvas.Mark.SHARE, middle - 3, y + 5.3F, 6, Canvas.SOFT);
        c.button(Canvas.say("directions"), Canvas.X + 3, y + 21, death ? Canvas.WIDTH - 6 : 41, 13, Canvas.BLUE, () -> {
            phone.places.go(place);
            picked = null;
            follows = true;
        });
        if (!death) c.button(Canvas.say(saved ? "delete" : "save"), Canvas.X + 46, y + 21, 23, 13, Canvas.GRAY, () -> {
            if (saved) {
                phone.places.remove(place);
                picked = null;
                return;
            }
            Places.Place named = place.named(Canvas.say("place", phone.places.all().size() + 1));
            phone.places.add(named);
            picked = named;
            // The next thing is to give it a name.
            name.set(named.name(), true);
            name.focused = true;
        });
    }

    private static final float LIST = Canvas.Y + 60, CARD = 43;

    private static void sheet(Canvas c, float y) {
        c.box(Canvas.X, y, Canvas.WIDTH, Canvas.BOTTOM - y, Math.min(7, (Canvas.BOTTOM - y) / 2), Canvas.CARD);
    }

    /** What shows that it can be pulled. */
    private static void handle(Canvas c, float y) {
        if (y < Canvas.BOTTOM - 3) c.box(Canvas.MIDDLE - 5, y + 1.4F, 10, 1, 0.5F, Canvas.FAINT);
    }

    /** On the way: how far it still is, and the way to stop. */
    private void going(Canvas c, Places.Place target, @Nullable ClientPlayerEntity player) {
        float high = 24, y = Canvas.BOTTOM - high;
        c.spot(Canvas.X, y, Canvas.WIDTH, high, () -> {
        });
        sheet(c, y);
        String far = far(target, player);
        float size = 0.6F;
        c.bold(far.isEmpty() ? Canvas.say("another_world") : far, Canvas.X + 5, y + 4, size, Canvas.INK);
        c.text(c.fit(target.name(), 0.43F, 44), Canvas.X + 5, y + 12, 0.43F, Canvas.SOFT);
        c.button(Canvas.say("end"), Canvas.RIGHT - 23, y + 4, 20, 12, Canvas.RED, () -> phone.places.go(null));
    }

    private void list(Canvas c, @Nullable ClientPlayerEntity player) {
        float y = Canvas.BOTTOM - (Canvas.BOTTOM - LIST) * list.part, row = 15, from = y + 17;
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, this::shut);
        c.spot(Canvas.X, y, Canvas.WIDTH, Canvas.BOTTOM - y, () -> {
        });
        sheet(c, y);
        Places.Place typed = typed();
        List<Places.Place> all = found();
        all.remove(typed);
        scroll.fit((all.size() + (typed == null ? 0 : 1)) * row + Pose.HOME, Canvas.BOTTOM - from);
        c.clip(from, Canvas.BOTTOM);
        float at = from - scroll.at, size = 0.5F, small = 0.42F;
        if (typed != null) {
            boolean there = phone.places.all().contains(typed);
            c.row(Canvas.X, at, Canvas.WIDTH, row, () -> look(typed));
            c.disc(Canvas.X + 9, at + row / 2, 5, there ? Canvas.RED : Canvas.BLUE);
            c.mark(Canvas.Mark.PIN, Canvas.X + 5, at + row / 2 - 4, 8, Canvas.WHITE);
            String title = there ? typed.name() : typed.at();
            // Numbers are never cut, or they'd be other ones.
            c.bold(title, Canvas.X + 17, at + 3, Math.min(size, (Canvas.WIDTH - 20) / c.boldWidth(title)), Canvas.INK);
            String far = far(typed, player);
            c.text(c.fit(there ? typed.at() : far.isEmpty() ? typed.name() : far, small, Canvas.WIDTH - 20), Canvas.X + 17, at + 8.6F, small, Canvas.SOFT);
            c.rect(Canvas.X + 17, at + row - 0.25F, Canvas.WIDTH - 17, 0.25F, Canvas.LINE);
            at += row;
        }
        for (Places.Place place : all) {
            c.row(Canvas.X, at, Canvas.WIDTH, row, () -> look(place));
            c.disc(Canvas.X + 9, at + row / 2, 5, place.equals(Places.death()) ? Canvas.GRAY : Canvas.RED);
            c.mark(place.equals(Places.death()) ? Canvas.Mark.DEATH : Canvas.Mark.PIN, Canvas.X + 5, at + row / 2 - 4, 8, Canvas.WHITE);
            String far = far(place, player);
            c.text(c.fit(place.name(), size, Canvas.WIDTH - 22 - c.width(far) * small), Canvas.X + 17, at + 5.5F, size, Canvas.INK);
            c.right(far, Canvas.RIGHT - 3, at + 5.8F, small, Canvas.SOFT);
            c.rect(Canvas.X + 17, at + row - 0.25F, Canvas.WIDTH - 17, 0.25F, Canvas.LINE);
            at += row;
        }
        c.clip();
        if (all.isEmpty() && typed == null && !Places.typing(search.text)) c.lines(Canvas.say(search.text.isBlank() ? "no_places" : "no_results"), 100, 0.5F, Canvas.SOFT);
        c.box(Canvas.X, y, Canvas.WIDTH, 17, 7, Canvas.CARD);
        float left = Canvas.X + 4, wide = Canvas.WIDTH - 18, top = y + 4, high = 10;
        c.spot(left, top, wide, high, () -> search.focused = true);
        c.box(left, top, wide, high, high / 2, Canvas.FILL);
        c.mark(Canvas.Mark.SEARCH, left + 3, top + 2.5F, 5, Canvas.SOFT);
        search.draw(c, left + 6, top, wide - (search.text.isEmpty() ? 7 : 13), high, Canvas.say("search_maps"), 0);
        if (!search.text.isEmpty()) {
            boolean lit = c.lit(c.spot(left + wide - 9, top, 9, high, () -> {
                search.set("", false);
                search.focused = true;
            }));
            c.disc(left + wide - 5, top + high / 2, 2.4F, lit ? Canvas.SOFT : Canvas.FAINT);
            c.mark(Canvas.Mark.CROSS, left + wide - 6.5F, top + high / 2 - 1.5F, 3, Canvas.CARD);
        }
        c.round(Canvas.Mark.CROSS, Canvas.RIGHT - 8, y + 4.5F, 9, Canvas.GRAY, Canvas.SOFT, this::shut);
    }
}
