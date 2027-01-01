package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Measure app: what it snaps to, how long things are, which rectangles it finds, and what all of that looks like in front of a made-up house. */
class MeasureTest {
    private static final float KEPT = 72 / 156F;
    private static final int GROUND = 90;

    private static void near(double x, double y, double z, Vec3d at) {
        assertNotNull(at);
        assertTrue(at.distanceTo(new Vec3d(x, y, z)) < 0.002, x + " " + y + " " + z + " and not " + at);
    }

    // ---------------------------------------------------------------- the math

    @Test
    void lengths() throws Exception {
        Studio.open();
        assertEquals("7 blocks", Scales.BLOCKS.length(7));
        assertEquals("1 block", Scales.BLOCKS.length(1.0000001));
        assertEquals("2.5 blocks", Scales.BLOCKS.length(2.5));
        assertEquals("0.06 blocks", Scales.BLOCKS.length(1 / 16.0));
        assertEquals("1.41 blocks", Scales.BLOCKS.exact(Math.sqrt(2)));
        assertEquals("50 cm", Scales.METERS.length(0.5));
        assertEquals("1.5 m", Scales.METERS.length(1.5));
        assertEquals("20″", Scales.FEET.length(0.5));
        assertEquals("5′ 11″", Scales.FEET.length(1.8));
        assertEquals("12 blocks²", Scales.BLOCKS.area(12));
        assertEquals("12 m²", Scales.METERS.area(12));
        assertEquals("129.2 ft²", Scales.FEET.area(12));
        assertEquals("4 × 3", Scales.BLOCKS.sides(4, 3));
        // From edge to edge, and from the middle of one to the middle of another.
        assertEquals(7, Lengths.blocks(0, 7));
        assertEquals(7, Lengths.blocks(6.5, 0.5));
        assertEquals(7, Lengths.blocks(0.5, 7));
        assertEquals(1, Lengths.blocks(5, 5));
        assertEquals(3, Lengths.blocks(-1, -4));
        assertEquals(Direction.Axis.Z, Lengths.straight(new Vec3d(1, 2, 3), new Vec3d(1, 2, 9)));
        assertNull(Lengths.straight(new Vec3d(1, 2, 3), new Vec3d(1, 3, 9)));

        Lengths all = new Lengths();
        Vec3d a = new Vec3d(0, 0, 0), b = new Vec3d(4, 0, 0), c = new Vec3d(4, 3, 0), d = new Vec3d(0, 3, 0);
        assertFalse(all.undo());
        assertTrue(all.add(a));
        assertEquals(a, all.start());
        assertFalse(all.add(a), "a line goes somewhere");
        // Any order, and any direction.
        for (Vec3d one : List.of(b, c, b, a, d)) assertTrue(all.add(one));
        assertEquals(3, all.marks().size());
        assertTrue(all.add(d));
        assertTrue(all.add(c));
        assertEquals(1, all.marks().size(), "four of them are a rectangle");
        Lengths.Area area = (Lengths.Area) all.marks().getFirst();
        assertEquals(12, area.size(), 1e-6);
        assertEquals(5, area.across(), 1e-6);
        near(2, 1.5, 0, area.middle());
        assertFalse(all.add(new Lengths.Area(c, d, a, b)), "the same one");
        assertTrue(all.undo());
        assertEquals(3, all.marks().size());
        assertEquals(d, all.start());
        all.clear();
        assertTrue(all.empty());
        assertTrue(all.undo(), "also that can be taken back");
        assertEquals(3, all.marks().size());
        // A leaning one isn't.
        all.forget();
        for (Vec3d one : List.of(a, b, b, new Vec3d(5, 3, 0), new Vec3d(5, 3, 0), new Vec3d(1, 3, 0), new Vec3d(1, 3, 0), a)) all.add(one);
        assertEquals(4, all.marks().size());
        all.in(null);
        assertEquals(4, all.marks().size());

        // In the direction of a clock's hands, and no larger than the glass.
        Edges edges = Edges.glass(0, true);
        assertTrue(edges.has(Canvas.MIDDLE, 80));
        assertFalse(edges.has(Canvas.X + 0.5F, Canvas.Y + 0.5F), "the corner is round");
        float[] line = edges.line(new float[]{Canvas.MIDDLE, 80, Canvas.MIDDLE + 500, 80});
        assertEquals(Canvas.RIGHT, line[2], 0.01);
        assertNull(edges.line(new float[]{Canvas.RIGHT + 5, 0, Canvas.RIGHT + 5, 100}));
        float[] shape = edges.shape(new float[]{-500, -500, 500, -500, 500, 500, -500, 500});
        for (int i = 0; i < shape.length; i += 2) assertTrue(shape[i] >= Canvas.X - 0.01 && shape[i] <= Canvas.RIGHT + 0.01 && shape[i + 1] <= Canvas.BOTTOM + 0.01);
    }

    private static void put(Stage stage, int x, int y, int z, Block block) {
        put(stage, x, y, z, block.getDefaultState());
    }

    private static void put(Stage stage, int x, int y, int z, BlockState state) {
        InsightTest.put(stage, new BlockPos(x, GROUND + y, z), state);
    }

    /** A flat place, and a wall at its end with a window in it. */
    private static void build(Stage stage) {
        for (int x = -12; x <= 12; x++) for (int z = -6; z <= 30; z++) for (int y = 0; y < 14; y++) put(stage, x, y, z, y > 0 ? Blocks.AIR : Blocks.GRASS_BLOCK);
        for (int x = -4; x <= 4; x++) for (int y = 1; y <= 5; y++) put(stage, x, y, 9, x == -4 || x == 4 ? Blocks.STRIPPED_OAK_LOG : Blocks.WHITE_TERRACOTTA);
        for (int x = -1; x <= 1; x++) for (int y = 2; y <= 3; y++) put(stage, x, y, 9, Blocks.GLASS);
        for (int x = 2; x <= 3; x++) put(stage, x, 1, 5, Blocks.SMOOTH_STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        put(stage, -3, 1, 5, Blocks.OBSIDIAN);
    }

    private static Probe probe(Vec3d eye, Vec3d at, Vec3d start) {
        return Probe.of(InsightTest.look(eye, at, 1.6F), 1, KEPT, List.of(), start);
    }

    @Test
    void finds() throws Exception {
        Studio.open();
        Stage stage = new Stage(null, false);
        build(stage);
        stage.move(0.5, GROUND + 1, 0.5, 0);
        Vec3d eye = new Vec3d(0.5, GROUND + 2.62, 0.5);
        double g = GROUND + 1;
        // The corner of a block close to where somebody looks, then the middle of its side and of an edge, and a place on the edge.
        Probe corner = probe(eye, new Vec3d(-2.06, g + 0.95, 5), null);
        assertEquals(Probe.Kind.CORNER, corner.kind());
        near(-2, g + 1, 5, corner.at());
        assertEquals(Direction.NORTH, corner.side());
        Probe middle = probe(eye, new Vec3d(-2.53, g + 0.52, 5), null);
        assertEquals(Probe.Kind.MIDDLE, middle.kind());
        near(-2.5, g + 0.5, 5, middle.at());
        near(-2.5, g + 1, 5, probe(eye, new Vec3d(-2.48, g + 0.97, 5), null).at());
        // From right in front of it there's room for more than that.
        Vec3d close = new Vec3d(-2.5, g + 1.62, 3.2);
        Probe edge = probe(close, new Vec3d(-2.28, g + 0.99, 5), null);
        assertEquals(Probe.Kind.EDGE, edge.kind());
        assertEquals(g + 1, edge.at().y, 0.002);
        assertEquals(-2.28, edge.at().x, 0.01);
        Probe free = probe(close, new Vec3d(-2.28, g + 0.72, 5), null);
        assertEquals(Probe.Kind.FREE, free.kind());
        near(-2.28, g + 0.72, 5, free.at());
        // Half a slab is half as high.
        near(3, g + 0.5, 5, probe(eye, new Vec3d(3.02, g + 0.49, 5), null).at());
        // An end of another line is first, and not one behind a wall.
        Sight sight = InsightTest.look(eye, new Vec3d(-2.06, g + 0.95, 5), 1.6F);
        assertEquals(Probe.Kind.POINT, Probe.of(sight, 1, KEPT, List.of(new Vec3d(-2.1, g + 0.9, 5)), null).kind());
        assertEquals(Probe.Kind.CORNER, Probe.of(sight, 1, KEPT, List.of(eye.lerp(new Vec3d(-2.06, g + 0.95, 5), 3)), null).kind());

        // Straight on from a start, where it isn't exactly in the middle, and up into the air.
        Vec3d start = new Vec3d(-2.3, g, 5);
        Probe up = probe(close, new Vec3d(-2.29, g + 0.72, 5), start);
        assertEquals(Probe.Kind.LINE, up.kind());
        assertEquals(-2.3, up.at().x, 1e-6);
        assertEquals(5, up.at().z, 1e-6);
        Vec3d foot = new Vec3d(8.5, g, 8.5);
        Probe air = probe(eye, new Vec3d(8.5, g + 9.1, 8.5), foot);
        near(8.5, g + 9, 8.5, air.at());
        assertNull(air.block());
        assertNull(probe(eye, new Vec3d(8.5, g + 9.1, 8.5), null), "there's only the sky");
        near(0.5, 3, 0.5, Probe.nearest(new Vec3d(0.5, 0, 0.5), Direction.Axis.Y, new Vec3d(0.5, 3, -4), new Vec3d(0, 0, 1)));
        assertNull(Probe.nearest(new Vec3d(0.5, 0, 0.5), Direction.Axis.Y, new Vec3d(0.5, 3, 4), new Vec3d(0, 0, 1)), "behind them");

        // Too far, and nothing at all.
        for (int x = -12; x <= 12; x++) for (int y = 1; y < 12; y++) put(stage, x, y, -75, Blocks.STONE);
        Vec3d back = new Vec3d(0.5, g + 8, -75);
        assertNull(probe(eye, back, null));
        assertTrue(Probe.beyond(InsightTest.look(eye, back, 1.6F), 1, KEPT));
        assertFalse(Probe.beyond(InsightTest.look(eye, eye.add(1, 6, 1), 1.6F), 1, KEPT));

        // Grass isn't in the way, and neither is something that nobody can see. Glass is.
        put(stage, 0, 1, 3, Blocks.SHORT_GRASS);
        put(stage, 0, 1, 4, Blocks.BARRIER);
        assertEquals(new BlockPos(0, GROUND + 1, 9), probe(eye, new Vec3d(0.5, g + 0.5, 9), null).block());
        put(stage, 0, 1, 3, Blocks.AIR);
        put(stage, 0, 1, 4, Blocks.AIR);
        assertEquals(new BlockPos(0, GROUND + 2, 9), probe(eye, new Vec3d(0.5, g + 1.5, 9), null).block());

        // The window is a rectangle, the wall around it and the ground aren't, and neither is a window with another piece at its side.
        Lengths.Area window = Flats.of(stage.world, new BlockPos(0, GROUND + 3, 9), Direction.NORTH);
        assertNotNull(window);
        assertEquals(3, window.wide(), 1e-6);
        assertEquals(2, window.high(), 1e-6);
        assertEquals(9, window.a().z, 1e-6);
        assertNull(Flats.of(stage.world, new BlockPos(3, GROUND + 3, 9), Direction.NORTH));
        assertNull(Flats.of(stage.world, new BlockPos(0, GROUND, 3), Direction.UP));
        assertNull(Flats.of(stage.world, new BlockPos(-3, GROUND + 1, 5), Direction.NORTH), "one block alone");
        Lengths.Area slabs = Flats.of(stage.world, new BlockPos(2, GROUND + 1, 5), Direction.UP);
        assertEquals(2, slabs.size(), 1e-6);
        assertEquals(g + 0.5, slabs.a().y, 1e-6);
        Sight ahead = InsightTest.look(eye, new Vec3d(0.5, g + 2, 9), 1.6F);
        assertNotNull(Flats.in(ahead, 1, KEPT, Probe.of(ahead, 1, KEPT, List.of(), null)));
        // Something in front of one of its corners.
        put(stage, -1, 2, 5, Blocks.STONE);
        put(stage, -1, 3, 5, Blocks.STONE);
        assertNull(Flats.in(ahead, 1, KEPT, Probe.of(ahead, 1, KEPT, List.of(), null)));
        put(stage, 1, 4, 9, Blocks.GLASS);
        assertNull(Flats.of(stage.world, new BlockPos(0, GROUND + 3, 9), Direction.NORTH));

        // A line is where its ends are, also from close by, and what's behind the camera is cut off.
        Vec3d a = new Vec3d(-1, g + 1, 9), b = new Vec3d(2, g + 3, 9);
        for (float crop : new float[]{1, 2.5F}) {
            float[] line = ahead.line(a, b, crop, KEPT), from = ahead.place(a, crop, KEPT), to = ahead.place(b, crop, KEPT);
            assertArrayEquals(new float[]{from[0], from[1], to[0], to[1]}, line, 1e-4F);
            float[] above = ahead.place(new Vec3d(0.5, g + 3, 9), crop, KEPT), below = ahead.place(new Vec3d(0.5, g + 2, 9), crop, KEPT);
            assertEquals(below[1] - above[1], ahead.size(new Vec3d(0.5, g + 2.5, 9), crop, KEPT), 0.004);
        }
        assertNull(ahead.line(new Vec3d(0, g, -3), new Vec3d(1, g, -3), 1, KEPT));
        float[] under = ahead.line(new Vec3d(0.5, g, -3), new Vec3d(0.5, g, 8), 1, KEPT);
        assertNotNull(under);
        assertArrayEquals(ahead.place(new Vec3d(0.5, g, 8), 1, KEPT), new float[]{under[2], under[3]}, 1e-4F);
        assertTrue(under[1] > 1, "it goes on below the picture");
        Stage.leave();
    }

    // ---------------------------------------------------------------- the app

    /** A phone in front of that house, whose camera sees a real picture of it. */
    private static final class Yard implements AutoCloseable {
        final Shots shots;
        final Phone phone;
        final Finger finger;
        final Lens lens;
        final OtherClientPlayerEntity kai, efe;
        final ZombieEntity zombie;
        final List<String> copied = new ArrayList<>();
        private double x = 0.5, z = 0.5;

        Yard(String name) throws Exception {
            shots = new Shots(name);
            lens = new Lens(new Scenery());
            shots.wide = 330;
            shots.across = 6;
            phone = shots.phone;
            finger = shots.finger;
            Studio.put("renderTickCounter", RenderTickCounter.ONE);
            Studio.put("currentScreen", null);
            build(shots.stage);
            // It would be in front of the corner.
            put(shots.stage, -3, 1, 5, Blocks.AIR);
            kai = shots.stage.visit("Kai", 7.5, 7.5, 150);
            efe = shots.stage.visit("Efe", 10.5, 6.5, 150);
            efe.setInvisible(true);
            zombie = new ZombieEntity(EntityType.ZOMBIE, shots.stage.world);
            shots.stage.world.everybody().add(zombie);
            stand(kai, 7.5, 7.5);
            stand(efe, 10.5, 6.5);
            stand(zombie, -8.5, 6.5);
            zombie.setYaw(200);
            zombie.bodyYaw = zombie.lastBodyYaw = zombie.headYaw = zombie.lastHeadYaw = 200;
            shots.stage.player.setHealth(20);
            phone.screens = screen -> {
            };
            MinecraftClient client = MinecraftClient.getInstance();
            go(0.5, 0.5);
            look(new Vec3d(0.5, GROUND + 3, 9));
            for (int i = 0; i < 240; i++) film();
            Studio.behind = () -> RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(lens.picture(), client.getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, Finger.WIDTH, Finger.HEIGHT);
            look(new Vec3d(0.5, GROUND + 3, 9));
        }

        private static void stand(Entity one, double x, double z) {
            one.setPos(x, GROUND + 1, z);
            one.lastX = one.lastRenderX = x;
            one.lastY = one.lastRenderY = GROUND + 1;
            one.lastZ = one.lastRenderZ = z;
            one.setBoundingBox(one.getDimensions(one.getPose()).getBoxAt(x, GROUND + 1, z));
        }

        private void film() throws Exception {
            lens.film(shots.stage.player, false, Finger.WIDTH, Finger.HEIGHT, 1);
            Thread.sleep(32);
        }

        void go(double x, double z) throws Exception {
            this.x = x;
            this.z = z;
            shots.stage.move(x, GROUND + 1, z, shots.stage.player.getYaw());
        }

        /** Turns the player there, and lets the game draw that. */
        void look(Vec3d at) throws Exception {
            Vec3d way = at.subtract(x, GROUND + 2.62, z);
            turn((float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalLength())));
        }

        void turn(float yaw, float pitch) throws Exception {
            var player = shots.stage.player;
            player.setYaw(yaw);
            player.setPitch(pitch);
            player.lastYaw = player.headYaw = player.lastHeadYaw = player.bodyYaw = player.lastBodyYaw = yaw;
            player.lastPitch = pitch;
            for (int i = 0; i < 30; i++) film();
            Camera camera = MinecraftClient.getInstance().gameRenderer.getCamera();
            TestWorld.putAny(Camera.class, camera, "pos", lens.eye);
            camera.getRotation().set(lens.turned.getNormalizedRotation(new Quaternionf()).conjugate());
            phone.beam.drawn(lens.through);
            finger.pause(450);
        }

        MeasurePage page() {
            return (MeasurePage) phone.page();
        }

        /** Looks there and presses the plus. */
        void add(double x, double y, double z) throws Exception {
            look(new Vec3d(x, GROUND + y, z));
            phone.shoot();
            finger.pause(350);
        }

        Probe probe() throws Exception {
            return (Probe) LibraryTest.get(page(), "probe");
        }

        /** Touches something by where it is in the world. */
        void touch(Vec3d at) throws Exception {
            finger.set("where", Phone.Where.CLOSE);
            float[] in = page().finder.sight().place(at, page().finder.crop(), (float) Canvas.WIDTH / Canvas.HEIGHT);
            finger.click(Canvas.X + in[0] * Canvas.WIDTH, Canvas.Y + in[1] * Canvas.HEIGHT);
            finger.pause(500);
        }

        void tab(boolean level) throws Exception {
            finger.set("where", Phone.Where.CLOSE);
            finger.click(Canvas.MIDDLE + (level ? 12 : -12), 147);
            finger.pause(500);
        }

        @Override
        public void close() throws Exception {
            Studio.behind = null;
            Studio.put("currentScreen", null);
            TestWorld.putAny(Camera.class, MinecraftClient.getInstance().gameRenderer.getCamera(), "pos", Vec3d.ZERO);
            shots.close();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void house() throws Exception {
        try (Yard yard = new Yard("measure")) {
            Phone phone = yard.phone;
            Finger finger = yard.finger;
            Shots shots = yard.shots;
            double g = GROUND + 1;
            finger.icon(App.MEASURE);
            finger.pause(300);
            assertEquals(Phone.Where.AIM, phone.where());
            assertTrue(phone.aiming() && phone.filming());
            MeasurePage page = yard.page();
            page.copies = yard.copied::add;
            phone.shoot();
            assertTrue(page.lengths.empty(), "it has to find its way around first");
            shots.take("starts");
            shots.large("starts");

            // Along the bottom of the wall, from corner to corner.
            yard.look(new Vec3d(-2.2, g + 2.3, 9));
            shots.take("a free place");
            yard.look(new Vec3d(-3.95, g + 0.05, 9));
            assertEquals(Probe.Kind.CORNER, yard.probe().kind());
            shots.take("a corner");
            shots.large("corner");
            phone.shoot();
            finger.pause(300);
            yard.look(new Vec3d(1.6, g + 0.02, 9));
            shots.take("on the way");
            shots.large("way");
            yard.add(4.97, 1.04, 9);
            assertEquals(1, page.lengths.marks().size());
            assertEquals(9, ((Lengths.Line) page.lengths.marks().getFirst()).length(), 1e-6);
            yard.look(new Vec3d(0.5, g + 1.2, 9));
            shots.take("a line");

            // The window, which is found by itself.
            yard.look(new Vec3d(0.5, g + 2, 9));
            assertNotNull(LibraryTest.get(page, "offer"));
            shots.take("a window");
            shots.large("window");
            phone.shoot();
            finger.pause(400);
            assertInstanceOf(Lengths.Area.class, page.lengths.marks().getLast());
            shots.take("the window");
            shots.large("rectangle");

            // Up the wall, and across it.
            yard.add(-3.97, 1.04, 9);
            yard.look(new Vec3d(-3.9, g + 3.3, 9));
            shots.take("up");
            shots.large("up");
            yard.add(-3.97, 5.97, 9);
            yard.add(-3.97, 5.97, 9);
            yard.add(4.97, 1.04, 9);
            assertEquals(4, page.lengths.marks().size());
            yard.look(new Vec3d(0.5, g + 2.3, 9));
            shots.take("more lines");
            shots.large("lines");

            // From somewhere else everything is still there.
            yard.go(-5.5, 2.5);
            yard.look(new Vec3d(0.5, g + 1.5, 9));
            shots.take("from the side");
            shots.large("side");
            phone.scroll(4);
            finger.pause(700);
            shots.take("through the zoom");
            phone.scroll(-9);
            finger.pause(500);
            yard.go(0.5, 5.5);
            yard.look(new Vec3d(1.2, g + 0.4, 9));
            shots.take("a ruler from close by");
            shots.large("ruler");
            yard.go(0.5, 0.5);

            // What a press on a length tells.
            yard.look(new Vec3d(0.5, g + 1, 9));
            yard.touch(new Vec3d(0.5, g, 9));
            shots.take("its card");
            shots.large("card");
            finger.click(Canvas.MIDDLE, 74 + (31 + 17 + 11) / 2F - 5);
            assertEquals(List.of("9 blocks"), yard.copied);
            finger.pause(300);
            shots.take("copied");
            assertTrue(page.back());
            finger.pause(400);
            finger.set("where", Phone.Where.CLOSE);
            Lengths.Line across = (Lengths.Line) page.lengths.marks().getLast();
            PictureTest.set(page, MeasurePage.class, "card", across);
            finger.pause(500);
            shots.take("one at an angle");
            shots.large("angle");
            PictureTest.set(page, MeasurePage.class, "card", page.lengths.marks().get(1));
            finger.pause(400);
            shots.take("a rectangle");
            phone.look().dark = false;
            phone.look().scales = Scales.FEET;
            finger.pause(400);
            shots.take("light, in feet");
            shots.large("light");
            page.back();
            finger.pause(400);
            shots.take("all of it in feet");
            phone.look().scales = Scales.METERS;
            finger.pause(300);
            shots.take("in meters");
            phone.look().scales = Scales.BLOCKS;
            phone.look().dark = true;

            // A photo with all of it.
            phone.photos.refresh();
            finger.pause(600);
            int before = phone.photos.all().size();
            finger.click(Canvas.MIDDLE + 28.5, 130.5);
            finger.pause(200);
            shots.take("a photo");
            shots.large("photo");
            finger.until("the photo", 20, () -> phone.photos.all().size() > before);
            Path photo = phone.photos.all().getFirst();
            if (System.getProperty("pictures") != null) Files.copy(photo, new File(System.getProperty("pictures"), "measure-saved.png").toPath(), StandardCopyOption.REPLACE_EXISTING);

            // Undo and Clear with the finger.
            finger.click(Canvas.X + 9, Canvas.TOP + 7);
            assertEquals(3, page.lengths.marks().size(), "the last line's end");
            assertNotNull(page.lengths.start());
            finger.click(Canvas.RIGHT - 11, Canvas.TOP + 7);
            assertTrue(page.lengths.empty());
            finger.pause(400);
            shots.take("nothing left");
            finger.set("where", Phone.Where.AIM);
            phone.flip();
            assertFalse(page.lengths.empty(), "a right-click takes that back");
            page.lengths.forget();

            // How tall somebody is.
            yard.look(new Vec3d(7.5, g + 1.2, 7.5));
            assertEquals(yard.kai, LibraryTest.get(page, "tall"));
            shots.take("Kai");
            shots.large("tall");
            yard.look(new Vec3d(-8.5, g + 1, 6.5));
            assertEquals(yard.zombie, LibraryTest.get(page, "tall"));
            shots.take("a zombie");
            yard.look(new Vec3d(10.5, g + 1, 6.5));
            assertNotEquals(yard.efe, LibraryTest.get(page, "tall"), "nobody finds somebody invisible");
            shots.take("nobody");

            // The table, and a tower next to nothing.
            yard.go(2.5, 2.5);
            yard.look(new Vec3d(3, g + 0.5, 5.5));
            shots.take("slabs");
            yard.go(0.5, 0.5);
            yard.add(-6.5, 1, 6.5);
            yard.look(new Vec3d(-6.5, g + 8.05, 6.5));
            assertEquals(Probe.Kind.LINE, yard.probe().kind());
            shots.take("into the air");
            shots.large("air");
            phone.flip();
            yard.turn(20, -50);
            finger.pause(900);
            shots.take("the sky");
            shots.large("sky");
            // Its length isn't behind the plus.
            page.lengths.add(new Vec3d(-3.5, g, 3));
            page.lengths.add(new Vec3d(4.5, g, 3));
            yard.turn(0, 9.3F);
            shots.take("by the feet");
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void level() throws Exception {
        try (Yard yard = new Yard("measure-level")) {
            Phone phone = yard.phone;
            Finger finger = yard.finger;
            Shots shots = yard.shots;
            phone.home.leave();
            Layout.Item item = phone.home.layout().with(App.MEASURE);
            PictureTest.set(phone.home, Home.class, "page", phone.home.layout().page(item));
            finger.pause(600);
            shots.take("home screen");
            shots.large("home");
            phone.look().icons = Look.Icons.DARK;
            finger.pause(300);
            shots.take("dark icons");
            phone.look().icons = Look.Icons.CLEAR;
            finger.pause(300);
            shots.take("clear icons");
            phone.look().icons = Look.Icons.DEFAULT;
            finger.icon(App.MEASURE);
            finger.pause(2200);
            shots.take("measure");
            yard.tab(true);
            assertEquals(Phone.Where.AIM, phone.where(), "the mouse turns the player again");
            MeasurePage page = yard.page();
            assertFalse(page.sees(), "that's no camera");
            yard.turn(0, 0);
            finger.pause(600);
            assertEquals(0, page.level.degrees());
            shots.take("level");
            shots.large("green");
            yard.turn(0, 12);
            finger.pause(600);
            assertEquals(12, page.level.degrees());
            shots.take("down");
            shots.large("down");
            yard.turn(0, -35);
            finger.pause(600);
            shots.take("up");
            phone.shoot();
            yard.turn(0, -45);
            finger.pause(600);
            assertEquals(10, page.level.degrees());
            shots.take("from a slope");
            shots.large("slope");
            yard.turn(0, -35);
            finger.pause(600);
            shots.take("the same slope");
            phone.shoot();
            yard.turn(0, 80);
            finger.pause(700);
            assertEquals(10, page.level.degrees());
            shots.take("nearly flat");
            shots.large("flat");
            yard.turn(0, 90);
            finger.pause(700);
            shots.take("flat");

            // What it counts in.
            finger.set("where", Phone.Where.CLOSE);
            phone.open(App.SETTINGS);
            var jump = java.util.Arrays.stream(SettingsPage.class.getDeclaredMethods()).filter(one -> one.getName().equals("jump")).findFirst().orElseThrow();
            jump.setAccessible(true);
            jump.invoke(phone.page(), java.util.Arrays.stream(jump.getParameterTypes()[0].getEnumConstants()).filter(one -> one.toString().equals("MEASURE")).findFirst().orElseThrow());
            finger.pause(700);
            shots.take("units");
            shots.large("units");

            // On an older one with a button, and on one that opens.
            yard.turn(0, -5);
            for (Handset one : new Handset[]{Handset.FIVE_S, Handset.DUO}) {
                phone.become(one);
                finger.pause(600);
                phone.open(App.MEASURE);
                finger.pause(400);
                yard.tab(false);
                yard.page().lengths.forget();
                finger.pause(1800);
                yard.look(new Vec3d(0.5, GROUND + 3, 9));
                phone.shoot();
                finger.pause(300);
                yard.add(-3.97, 1.04, 9);
                yard.add(4.97, 1.04, 9);
                yard.look(new Vec3d(0.5, GROUND + 2.6, 9));
                shots.take(one.title);
                if (one == Handset.DUO) {
                    phone.look().opened = true;
                    finger.pause(1500);
                    shots.take("open");
                    shots.large("open");
                    yard.touch(new Vec3d(0.5, GROUND + 1, 9));
                    shots.take("its card");
                    yard.page().back();
                    yard.tab(true);
                    yard.turn(0, 20);
                    finger.pause(500);
                    shots.take("its level");
                }
            }
        }
    }

    @Test
    void forgets() throws Exception {
        Studio.open();
        Stage stage = new Stage(null, false);
        Lengths all = new Lengths();
        all.in(stage.world);
        all.add(Vec3d.ZERO);
        all.in(stage.world);
        assertFalse(all.empty());
        all.in(null);
        assertTrue(all.empty(), "another world has other places");
        assertFalse(all.changed());
        Stage.leave();
    }
}
