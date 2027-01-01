package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.InputUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every way to get around on the phone, and its own apps. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class GesturesTest {
    private static final List<Integer> CORNERS = List.of(0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00);

    /** The colors in the corners of a part of the phone. */
    private static List<Integer> corners(BufferedImage image, float left, float top, float right, float bottom) {
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        List<Integer> all = new java.util.ArrayList<>();
        for (float y : new float[]{top, bottom}) {
            for (float x : new float[]{left, right}) {
                var at = pose.show(pose.turn(), x, y, 0);
                int color = 0xFF000000 | image.getRGB((int) at.x, (int) at.y);
                // The light on the glass changes it by almost nothing.
                all.add(CORNERS.stream().filter(one -> near(one, color)).findFirst().orElse(color));
            }
        }
        return all;
    }

    private static boolean near(int one, int other) {
        for (int shift = 0; shift < 24; shift += 8) if (Math.abs((one >> shift & 255) - (other >> shift & 255)) > 14) return false;
        return true;
    }

    /** A world with something else in every corner, upside down like the graphics chip has it. */
    private static void world() {
        int width = Finger.WIDTH, height = Finger.HEIGHT;
        GpuTexture texture = RenderSystem.getDevice().createTexture("world", 15, TextureFormat.RGBA8, width, height, 1, 1);
        try (NativeImage image = new NativeImage(width, height, false)) {
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setColorArgb(x, height - 1 - y, y < height / 2 ? x < width / 2 ? 0xFFFF0000 : 0xFF00FF00 : x < width / 2 ? 0xFF0000FF : 0xFFFFFF00);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image);
        }
        Studio.behind = () -> RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(texture, MinecraftClient.getInstance().getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, width, height);
    }

    @Test
    void around() throws Exception {
        Studio.open();
        new Stage(null, false);
        MinecraftClient client = MinecraftClient.getInstance();
        Path folder = Files.createTempDirectory("ophone-gestures"), photos = folder.resolve("photos");
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of()), new Photos(photos), Voice.NONE);
        phone.enter(folder.resolve("world"));
        world();
        Finger finger = new Finger(phone, "gestures");
        Shade shade = phone.shade;

        // It comes out locked, with what's new on it.
        finger.lock();
        finger.icon(App.SETTINGS);
        assertTrue(phone.locked(), "a click doesn't open it, only a swipe");
        assertNull(finger.app(), "and doesn't go through to what's under it");
        finger.pull(Canvas.MIDDLE, 120, Canvas.MIDDLE, 90);
        assertEquals(30F / Canvas.HEIGHT, phone.lift, 0.01, "it stays with the finger");
        finger.pause(250);
        finger.release(Canvas.MIDDLE, 90);
        assertTrue(phone.locked(), "not far enough");
        finger.pause(300);
        assertEquals(0, phone.lift, 0.01, "back where it was");
        finger.drag(Canvas.MIDDLE, 150, Canvas.MIDDLE, 90, 0);
        assertFalse(phone.locked());
        finger.lock();
        finger.key(GLFW.GLFW_KEY_ENTER);
        assertFalse(phone.locked());
        String[] tapped = {""};
        for (int i = 0; i < 6; i++) {
            String name = "Kai " + i;
            phone.notices.post(App.MESSAGES, name, name, "hi", () -> tapped[0] = name);
        }
        phone.notices.hide();
        finger.lock();
        finger.draw("lock");
        finger.click(Canvas.MIDDLE, phone.front.listTo() - 2 * Shade.NEXT_CARD);
        assertEquals("Kai 5", tapped[0], "the newest is on top, and the list starts at the bottom");
        finger.lock();
        finger.drag(Canvas.MIDDLE, 115, Canvas.MIDDLE, 70, 0);
        assertTrue(phone.locked(), "looks through them");
        assertTrue(phone.front.scroll.at > 20);
        finger.lock();
        finger.click(Canvas.X + 13, 142);
        assertTrue(phone.look().flashlight, "the round button on it");
        phone.flashlight(false);
        finger.click(Canvas.RIGHT - 13, 142);
        assertEquals(App.CAMERA, finger.app());
        assertFalse(phone.locked());
        phone.open(App.MAPS);
        finger.close();
        finger.line();
        phone.end(App.MAPS);
        phone.notices.clear();

        // Home and back.
        assertNull(finger.app());
        finger.icon(App.SETTINGS);
        assertEquals(App.SETTINGS, finger.app());
        finger.line();
        assertNull(finger.app());
        finger.icon(App.MAPS);
        assertEquals(App.MAPS, finger.app());
        finger.rightClick();
        assertNull(finger.app(), "right-click goes back");
        finger.icon(App.MAPS);
        finger.drag(Canvas.X + 1, 90, Canvas.X + 30, 92, 0);
        assertNull(finger.app(), "from the left side goes back");

        // The line at the bottom takes the app along.
        finger.icon(App.MAPS);
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 2);
        assertEquals(App.MAPS, finger.app(), "a click there does nothing");
        finger.pull(Canvas.MIDDLE, Canvas.BOTTOM - 2, Canvas.MIDDLE + 8, 118);
        Card card = phone.card;
        assertTrue(card.held && card.size < 0.8F, "size " + card.size);
        // What the finger came down on is still under it.
        assertEquals(118, card.y + (Canvas.BOTTOM - 2 - Canvas.Y) * card.size, 0.2);
        assertEquals(Canvas.MIDDLE + 8, card.x + (Canvas.MIDDLE - Canvas.X) * card.size, 0.2);
        finger.draw("card");
        finger.pause(300);
        finger.draw("card-rests");
        finger.release(Canvas.MIDDLE, Canvas.BOTTOM - 3);
        assertEquals(App.MAPS, finger.app(), "back down again changes nothing");
        assertEquals(Shade.Over.NONE, shade.over);
        finger.pause(700);
        assertTrue(card.isWhole());
        finger.line();
        assertNull(finger.app());

        // The open apps.
        finger.icon(App.MAPS);
        finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 2, Canvas.MIDDLE, 118, 250);
        assertEquals(Shade.Over.APPS, shade.over);
        assertEquals(List.of(App.MAPS, App.SETTINGS, App.CAMERA), phone.recents());
        finger.pause(300);
        finger.draw("apps");
        finger.drag(Canvas.MIDDLE, 80, Canvas.MIDDLE, 30, 0);
        assertEquals(List.of(App.SETTINGS, App.CAMERA), phone.recents());
        finger.click(Canvas.MIDDLE, 80);
        assertEquals(App.SETTINGS, finger.app());
        assertEquals(Shade.Over.NONE, shade.over);
        finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 2, Canvas.MIDDLE, 118, 0);
        assertNull(finger.app(), "a quick swipe goes home");

        // What comes down from the top. The rest of it is in BasicsTest.
        finger.click(12, 8);
        finger.click(68, 8);
        assertEquals(Shade.Over.NONE, shade.over, "a click there does nothing");
        assertFalse(phone.locked());
        finger.drag(12, 8, 14, 120, 0);
        assertTrue(phone.locked());
        finger.line();
        assertFalse(phone.locked());
        finger.drag(68, 8, 66, 60, 0);
        assertEquals(Shade.Over.CONTROLS, shade.over);
        finger.key(GLFW.GLFW_KEY_ESCAPE);
        assertEquals(Shade.Over.NONE, shade.over);
        assertEquals(Phone.Where.CLOSE, finger.where());

        // The wheel next to the phone is its volume.
        settings.volume(0.5F);
        finger.screen.mouseScrolled(0, Finger.HEIGHT / 4.0, 0, 1);
        assertEquals(0.5F + Settings.STEP, settings.volume());
        finger.screen.mouseScrolled(0, Finger.HEIGHT / 4.0, 0, 0.1);
        assertEquals(0.5F + Settings.STEP * 1.1F, settings.volume(), 0.001, "a trackpad has no steps");

        // A notice, on the way to its app and pushed away.
        boolean[] opened = {false};
        phone.notices.post(App.MESSAGES, "Kai", "Kai", "hi", () -> opened[0] = true);
        finger.pause(500);
        finger.click(Canvas.MIDDLE, Canvas.TOP + 10);
        assertTrue(opened[0]);
        phone.notices.post(App.MESSAGES, "Noor", "Noor", "hi", () -> opened[0] = false);
        finger.pause(500);
        finger.drag(Canvas.MIDDLE, Canvas.TOP + 12, Canvas.MIDDLE, Canvas.TOP + 2, 0);
        finger.pause(400);
        assertNull(phone.notices.banner());
        assertTrue(opened[0], "pushing it away isn't opening it");

        // Writing, also with the letter that puts the phone away.
        phone.talk("Kai");
        finger.pause(400);
        assertEquals(App.MESSAGES, finger.app());
        if (!phone.page().typing()) finger.click(30, Canvas.END - 6);
        assertTrue(phone.page().typing());
        finger.type("yay");
        assertEquals(Phone.Where.CLOSE, finger.where());
        finger.draw("typing");
        finger.line();

        // The camera takes what's in the middle of the window, the right way up.
        finger.icon(App.CAMERA);
        assertEquals(App.CAMERA, finger.app());
        assertEquals(Phone.Where.AIM, finger.where());
        assertTrue(phone.aiming());
        finger.pause(400);
        // What's on the glass is what will be on the photo.
        BufferedImage glass = finger.draw("camera");
        assertEquals(CORNERS, corners(glass, 8, 22, 70, 100));
        phone.scroll(5);
        finger.pause(100);
        assertEquals(CORNERS, corners(finger.draw("camera-close"), 8, 22, 70, 100));
        phone.scroll(-20);
        phone.shoot();
        finger.until("the photo is saved", 10, () -> !phone.photos.all().isEmpty());
        BufferedImage photo = javax.imageio.ImageIO.read(phone.photos.all().getFirst().toFile());
        assertEquals("1385x1846", photo.getWidth() + "x" + photo.getHeight());
        assertEquals(CORNERS, List.of(photo.getRGB(9, 9), photo.getRGB(1375, 9), photo.getRGB(9, 1836), photo.getRGB(1375, 1836)), "no phone in it, and nothing's upside down");
        phone.flip();
        assertTrue(phone.selfie());
        assertEquals(Perspective.THIRD_PERSON_FRONT, client.options.getPerspective());
        phone.home();
        assertFalse(phone.selfie());
        assertEquals(Perspective.FIRST_PERSON, client.options.getPerspective());

        // The key puts it away.
        finger.close();
        finger.key(GLFW.GLFW_KEY_Y);
        assertEquals(Phone.Where.AWAY, finger.where());

        // The Nether has a ceiling, so its map is of the caves.
        new Stage(null, true);
        phone.enter(folder.resolve("nether"));
        for (int i = 0; i < 400; i++) phone.atlas.tick(client);
        phone.open(App.MAPS);
        finger.close();
        // The map is made on the side.
        finger.pause(1500);
        BufferedImage caves = finger.draw("nether");
        int white = 0;
        for (int x = 1200; x < 1700; x += 10) for (int y = 500; y < 1300; y += 10) if ((caves.getRGB(x, y) & 0xF0F0F0) == 0xF0F0F0) white++;
        assertTrue(white < 400, "the caves are on the map: " + white);
        Stage.leave();
        Studio.behind = null;
    }
}
