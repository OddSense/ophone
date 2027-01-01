package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.SignBlock;
import net.minecraft.block.WallBannerBlock;
import net.minecraft.block.WallSignBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.BlockPos;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Look Around: what's remembered of a place, where somebody can stand there, and what it looks like. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class AroundTest {
    private final File folder = new File(System.getProperty("pictures"));
    private Stage stage;
    private Phone phone;
    private Path temp;

    private void begin(boolean nether) throws Exception {
        Studio.open();
        MinecraftClient client = MinecraftClient.getInstance();
        TestWorld.putAny(net.minecraft.util.thread.ThreadExecutor.class, client, "tasks", new java.util.concurrent.ConcurrentLinkedQueue<>());
        stage = new Stage(null, nether);
        temp = Files.createTempDirectory("ophone-around");
        Settings settings = new Settings(temp.resolve("ophone.json"));
        phone = new Phone(settings, new Web(temp, settings, List.of()), new Photos(temp), new PictureTest.CallsPictures());
        phone.enter(temp.resolve("world"));
    }

    private void live(int ticks, boolean map, boolean places) throws Exception {
        MinecraftClient client = MinecraftClient.getInstance();
        // In the game all of them are there already, and making them here would count as well.
        if (places) for (int i = 0; i < 31 * 31; i++) client.world.getChunkManager().getChunk(i % 31 - 15, i / 31 - 15, net.minecraft.world.chunk.ChunkStatus.FULL, false);
        long most = 0, all = 0;
        long[] each = new long[ticks];
        for (int i = 0; i < ticks; i++) {
            if (map) phone.atlas.tick(client);
            long start = System.nanoTime();
            if (places) phone.grounds.tick(client);
            long took = System.nanoTime() - start;
            all += took;
            each[i] = took;
            if (i > 50) most = Math.max(most, took);
            Thread.sleep(4);
        }
        if (!places) return;
        java.util.Arrays.sort(each);
        System.out.printf("remembering: %.3f ms a tick, %.2f ms at most, half under %.3f, 99 of 100 under %.3f%n", all / 1e6 / ticks, most / 1e6, each[ticks / 2] / 1e6, each[ticks * 99 / 100] / 1e6);
    }

    private static Bloom.Plate glass() {
        return new Bloom.Plate(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0);
    }

    private BufferedImage draw(Around around, String name, float dark) throws Exception {
        long start = System.nanoTime();
        BufferedImage image = null;
        for (int i = 0, same = 0; same < 2 && i < 600; i++) {
            image = Studio.draw(720, 1560, 1, 0xFF000000, context -> {
                Paint paint = new Paint(context, new Pose((Pose.WIDTH / 2F - Canvas.X) * 10, (Pose.HEIGHT / 2F - Canvas.Y) * 10, 10, 0, 0, 0));
                around.move();
                around.draw(new Canvas(paint, null), glass(), dark, Canvas.WHITE);
                paint.finish();
            });
            same = around.whole() ? same + 1 : 0;
            Thread.sleep(8);
        }
        System.out.printf("%s: %.0f ms, at %s, to %.0f%n", name, (System.nanoTime() - start) / 1e6, around.feet(), around.yaw);
        Studio.save(image, new File(folder, "around-" + name + ".png"));
        return image;
    }

    private void look(Around around, String world, double x, double z, Float yaw, String name, float dark) throws Exception {
        around.go(world, x, z, yaw);
        draw(around, name, dark);
        assertTrue(around.stands(), name);
    }

    @Test
    void places() throws Exception {
        begin(false);
        live(900, true, true);
        String world = Atlas.name(stage.world);
        Around around = new Around(phone.grounds);
        look(around, world, 3, 5, null, "path", 0);
        look(around, world, 18, -10, null, "house", 0);
        look(around, world, -9, -16, null, "night", 1);
        look(around, world, 48, -30, null, "tower", 0);
        look(around, world, -40, 30, null, "woods", 0);
        look(around, world, 60, 60, null, "far", 0);
        phone.enter(null);
        around.close();
        phone.atlas.work.submit(() -> {
        }).get();
        long size = 0;
        try (var files = Files.walk(temp.resolve("world/around"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) size += Files.size(file);
        }
        System.out.println("saved: " + size / 1024 + " KB");
        Stage.leave();
    }

    /** What was there the last time is still there after leaving the world and coming back. */
    @Test
    void kept() throws Exception {
        begin(false);
        live(500, false, true);
        String world = Atlas.name(stage.world);
        Plot before = phone.grounds.plot(world, 1, -1).get();
        assertTrue(before.known());
        phone.enter(null);
        assertEquals(0, phone.grounds.seen(world, 1, -1));
        phone.atlas.work.submit(() -> {
        }).get();
        phone.enter(temp.resolve("world"));
        java.util.concurrent.CompletableFuture<Plot> again = null;
        for (int i = 0; i < 500 && again == null; i++) {
            again = phone.grounds.plot(world, 1, -1);
            Thread.sleep(4);
        }
        Plot after = again.get();
        assertEquals(Grounds.now(), phone.grounds.seen(world, 1, -1), 2);
        assertEquals(before.low, after.low);
        assertEquals(before.high, after.high);
        int blocks = 0;
        for (int i = 0; i < 256; i++) for (int y = before.low; y < before.high; y++) {
            assertEquals(before.at(i & 15, y, i >> 4), after.at(i & 15, y, i >> 4));
            if (before.at(i & 15, y, i >> 4) != null) blocks++;
        }
        assertTrue(blocks > 256);
        Stage.leave();
    }

    /** From before there was Look Around: only the map knows anything. */
    @Test
    void before() throws Exception {
        begin(false);
        live(1200, true, false);
        String world = Atlas.name(stage.world);
        Around around = new Around(phone.grounds);
        look(around, world, 3, 5, null, "before-path", 0);
        look(around, world, 18, -10, null, "before-house", 0);
        look(around, world, -40, 30, null, "before-woods", 0);
        around.close();
        Stage.leave();
    }

    @Test
    void nether() throws Exception {
        begin(true);
        // A room without a door is nobody's business, and one that's open is.
        room(-26, 50, 20, false);
        room(-26, 50, -20, true);
        live(900, true, true);
        assertFalse(seen(-26, 52, 20), "it looks into a closed room");
        assertTrue(seen(-26, 52, -20), "the open one isn't there");
        Around around = new Around(phone.grounds);
        look(around, Atlas.name(stage.world), 3, 5, null, "nether", 0);
        around.close();
        Stage.leave();
    }

    /** Seven wide, with a chest in it. */
    private static void room(int x, int y, int z, boolean open) {
        for (int i = -3; i <= 3; i++) for (int j = 0; j <= 6; j++) for (int k = -3; k <= 3; k++) {
            boolean wall = Math.abs(i) == 3 || Math.abs(k) == 3 || j == 0 || j == 6;
            Stage.in(x + i, y + j, z + k, (wall && !(open && j > 0 && j < 6 && i == 0) ? Blocks.STONE_BRICKS : Blocks.AIR).getDefaultState());
        }
        // Out of the open one there's a way to where everything is open.
        if (open) for (int k = 3; k < 9; k++) for (int j = 1; j < 30; j++) Stage.in(x, y + j, z + k, Blocks.AIR.getDefaultState());
        Stage.in(x, y + 1, z, Blocks.CHEST.getDefaultState());
    }

    private boolean seen(int x, int y, int z) throws Exception {
        return phone.grounds.plot(Atlas.name(stage.world), x >> 4, z >> 4).get().at(x & 15, y, z & 15) != null;
    }

    /** Everything that's made like a mob in the game, next to some of what isn't. */
    @Test
    void things() throws Exception {
        begin(false);
        int y = 63, x = -56, z = 56;
        for (int i = -8; i <= 8; i++) for (int k = -6; k <= 9; k++) for (int j = -9; j < 16; j++) Stage.in(x + i, y + j, z + k, (j < 0 ? Blocks.SMOOTH_STONE : k == -6 && j < 5 ? Blocks.STONE_BRICKS : Blocks.AIR).getDefaultState());
        room(x - 40, y + 50, z - 40, false);
        Direction south = Direction.SOUTH;
        Stage.in(x - 7, y, z - 4, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, south));
        Stage.in(x - 5, y, z - 4, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, south).with(ChestBlock.CHEST_TYPE, ChestType.RIGHT));
        Stage.in(x - 4, y, z - 4, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, south).with(ChestBlock.CHEST_TYPE, ChestType.LEFT));
        Stage.in(x - 2, y, z - 4, Blocks.ENDER_CHEST.getDefaultState().with(EnderChestBlock.FACING, south));
        Stage.in(x, y, z - 4, Blocks.TRAPPED_CHEST.getDefaultState().with(ChestBlock.FACING, Direction.EAST));
        Stage.in(x + 2, y, z - 4, Registries.BLOCK.get(Identifier.ofVanilla("copper_chest")).getDefaultState().with(ChestBlock.FACING, south));
        Stage.in(x + 4, y, z - 4, Blocks.PURPLE_SHULKER_BOX.getDefaultState());
        Stage.in(x + 5, y, z - 4, Blocks.SHULKER_BOX.getDefaultState());
        Stage.in(x + 6, y, z - 4, Blocks.WHITE_SHULKER_BOX.getDefaultState());
        Stage.in(x - 6, y, z, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.FOOT));
        Stage.in(x - 6, y, z - 1, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.HEAD));
        Stage.in(x - 4, y, z, Blocks.WHITE_BED.getDefaultState().with(BedBlock.FACING, Direction.EAST).with(BedBlock.PART, BedPart.FOOT));
        Stage.in(x - 3, y, z, Blocks.WHITE_BED.getDefaultState().with(BedBlock.FACING, Direction.EAST).with(BedBlock.PART, BedPart.HEAD));
        Stage.in(x - 1, y, z, Blocks.OAK_SIGN.getDefaultState());
        Stage.in(x, y, z, Blocks.CHERRY_SIGN.getDefaultState().with(SignBlock.ROTATION, 2));
        Stage.in(x - 3, y + 2, z - 5, Blocks.SPRUCE_WALL_SIGN.getDefaultState().with(WallSignBlock.FACING, south));
        Stage.in(x + 1, y + 3, z - 5, Blocks.OAK_PLANKS.getDefaultState());
        Stage.in(x + 1, y + 2, z - 5, Blocks.OAK_HANGING_SIGN.getDefaultState());
        Stage.in(x + 2, y, z, Blocks.BLUE_BANNER.getDefaultState());
        Stage.in(x + 5, y + 3, z - 5, Blocks.RED_WALL_BANNER.getDefaultState().with(WallBannerBlock.FACING, south));
        Stage.in(x + 4, y, z, Blocks.CRAFTING_TABLE.getDefaultState());
        Stage.in(x + 5, y, z, Blocks.LANTERN.getDefaultState());
        Stage.in(x + 6, y, z, Blocks.DECORATED_POT.getDefaultState());
        Stage.in(x + 7, y, z, Blocks.CAMPFIRE.getDefaultState());
        live(900, true, true);
        assertFalse(seen(x - 40, y + 52, z - 40), "it looks into a closed room");
        Around around = new Around(phone.grounds);
        look(around, Atlas.name(stage.world), x - 3, z + 5, 180F, "things", 0);
        look(around, Atlas.name(stage.world), x + 3, z + 5, 180F, "things2", 0);
        around.close();
        Stage.leave();
    }

    /** Everything there is to press: the button, the window, all of the glass, a walk, and the card of a place. */
    @Test
    void finger() throws Exception {
        Shots shots = new Shots("around");
        try {
            phone = shots.phone;
            Finger finger = shots.finger;
            live(500, false, true);
            phone.open(App.MAPS);
            finger.pause(1500);
            MapsPage page = (MapsPage) phone.page();
            AroundView view = page.around;
            shots.take("button");
            shots.large("button");

            MapSheet sheet = page.sheet;
            float left = Canvas.X + 3.9F + 4.35F, bottom = Canvas.BOTTOM - sheet.takes() - 3;
            finger.click(left, bottom - 4.35F);
            finger.pause(60);
            shots.take("opens");
            finger.pause(1800);
            assertTrue(view.around.stands());
            shots.take("window");
            shots.large("window");
            // It can be turned in there without the map moving.
            float yaw = view.around.yaw;
            double before = page.center()[0];
            finger.drag(Canvas.X + 15, bottom - 14, Canvas.X + 30, bottom - 14, 300);
            finger.pause(500);
            assertTrue(Math.abs(view.around.yaw - yaw) > 5, "it didn't turn");
            assertEquals(before, page.center()[0], 0.01);
            assertFalse(view.large());

            finger.click(Canvas.X + 20, bottom - 12);
            finger.pause(110);
            shots.take("grows");
            finger.pause(1500);
            assertTrue(view.large());
            shots.take("large", new Vector2f(Canvas.MIDDLE + 6, Canvas.Y + 100));
            shots.large("large");
            finger.drag(Canvas.MIDDLE + 20, Canvas.Y + 80, Canvas.MIDDLE - 25, Canvas.Y + 74, 250);
            finger.pause(900);
            shots.take("turned");
            // A click on the ground walks there.
            var from = new org.joml.Vector3f(view.around.feet());
            var to = view.around.aim(new Vector2f(Canvas.MIDDLE, Canvas.Y + 96), glass());
            assertNotNull(to, "nothing to walk to");
            finger.click(Canvas.MIDDLE, Canvas.Y + 96);
            finger.pause(2600);
            assertEquals(0, view.around.feet().distance(to), 0.01);
            assertTrue(from.distance(to) > 1);
            shots.take("walked");
            // Small again, the map has gone along.
            phone.back();
            finger.pause(1500);
            assertFalse(view.large());
            assertEquals(to.x, page.center()[0], 1.1);
            shots.take("back");
            phone.back();
            finger.pause(700);
            shots.take("closed");
            assertNull(view.around.feet());

            // The card of a place has a picture of it.
            page.look(new Places.Place("House", Atlas.name(shots.stage.world), 18, -10));
            finger.pause(2500);
            assertTrue(view.pictured());
            shots.take("card");
            shots.large("card");
            finger.click(Canvas.MIDDLE, sheet.showY(sheet.top + 44));
            finger.pause(1500);
            assertTrue(view.large());
            shots.take("card-large");
            shots.large("card-large");
            phone.back();
            finger.pause(900);
            shots.take("card-back");
            // Nobody has been there, so there's nothing to look at.
            page.look(new Places.Place("Nowhere", Atlas.name(shots.stage.world), 5000, 5000));
            finger.pause(900);
            assertFalse(view.pictured());
            shots.take("nowhere");
            sheet.clear();
            finger.pause(900);
            shots.take("unknown");
        } finally {
            shots.close();
        }
    }
}
