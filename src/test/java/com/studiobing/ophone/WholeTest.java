package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.joml.Vector2f;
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

/** From a click in the window to the video on the phone, with the real sites. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class WholeTest {
    private Finger finger;
    private Phone phone;

    private void clickSite(double x, double y) throws Exception {
        finger.click(Canvas.X + x / Web.WIDTH * Canvas.WIDTH, Canvas.TOP + y / Web.WIDTH * Canvas.WIDTH);
    }

    private SitePage.Sheet sheet() {
        return ((SitePage) phone.page()).sheet();
    }

    /** How different the site's part of two pictures is, from 0 to 1. */
    private static double different(BufferedImage a, BufferedImage b) {
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        Vector2f from = pose.show(pose.turn(), 6, 30, 0), to = pose.show(pose.turn(), 60, 120, 0);
        int all = 0, other = 0;
        for (int y = (int) from.y; y < to.y; y += 5) {
            for (int x = (int) from.x; x < to.x; x += 5) {
                all++;
                int one = a.getRGB(x, y), two = b.getRGB(x, y);
                if (Math.abs((one >> 8 & 255) - (two >> 8 & 255)) > 24) other++;
            }
        }
        return other / (double) all;
    }

    private void showsUp(BufferedImage empty, double much) throws Exception {
        finger.until("something shows up", 40, () -> {
            try {
                return different(empty, finger.draw(null)) > much;
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    @Test
    void sites() throws Exception {
        Studio.open();
        Path folder = Files.createTempDirectory("ophone-whole");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        try {
            finger = new Finger(phone, "whole");
            for (App app : new App[]{App.YOUTUBE, App.TIKTOK, App.DISCORD}) phone.home.install(app);
            finger.pause(2000);
            finger.icon(App.YOUTUBE);
            assertEquals(SitePage.Sheet.LINK, sheet());
            finger.pause(300);
            finger.draw("link");
            finger.click(Canvas.MIDDLE, 142);
            assertEquals(SitePage.Sheet.SITE, sheet());
            assertTrue(settings.skipped(Site.YOUTUBE));
            finger.pause(300);
            showsUp(finger.draw("loading"), 0.6);
            finger.pause(2500);
            BufferedImage first = finger.draw("first");
            // The phone knows when a video can be heard, and can stop it for a song.
            finger.until("it's heard", 5, phone.web::loud);
            phone.web.hush();
            finger.until("it's quiet", 5, () -> !phone.web.loud());

            // The keys and the wheel.
            finger.key(GLFW.GLFW_KEY_DOWN);
            finger.pause(2500);
            BufferedImage second = finger.draw("second");
            System.out.println("LIVE whole: after a swipe " + different(first, second));
            assertTrue(different(first, second) > 0.4, "the video is the same");
            finger.screen.mouseScrolled(Finger.WIDTH / 2.0 / Finger.SCALE, Finger.HEIGHT / 2.0 / Finger.SCALE, 0, -1);
            finger.pause(2000);

            // Searching: the letters go to the site, also the one that puts the phone away.
            clickSite(337, 23);
            finger.until("a text field", 10, phone.web::typing);
            finger.type("yellow");
            finger.pause(1200);
            assertEquals(Phone.Where.CLOSE, finger.where());
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.until("not writing anymore", 8, () -> !phone.web.typing() && phone.web.url().contains("yellow"));
            finger.pause(2000);
            finger.draw("results");

            // Google, by its address bar.
            finger.line();
            assertNull(finger.app());
            finger.icon(App.GOOGLE);
            assertEquals(App.GOOGLE, finger.app());
            finger.pause(800);
            finger.click(Canvas.MIDDLE, Canvas.END - 5);
            assertTrue(phone.page().typing(), "ready to write");
            for (char one : "example.com".toCharArray()) finger.screen.charTyped(new net.minecraft.client.input.CharInput(one, 0));
            finger.key(GLFW.GLFW_KEY_ENTER);
            assertFalse(phone.page().typing());
            finger.until("the website", 30, () -> phone.web.url().startsWith("https://example.com"));
            finger.pause(1500);
            finger.draw("website");
            assertFalse(phone.sideways());

            // TikTok wants an account after a few videos.
            finger.line();
            finger.icon(App.TIKTOK);
            assertEquals(SitePage.Sheet.LINK, sheet());
            finger.click(Canvas.MIDDLE, 142);
            assertEquals(SitePage.Sheet.SITE, sheet());
            finger.pause(6000);
            for (int i = 0; i < 8 && sheet() == SitePage.Sheet.SITE; i++) {
                finger.key(GLFW.GLFW_KEY_DOWN);
                finger.pause(1500);
            }
            assertEquals(SitePage.Sheet.LINK, sheet());
            finger.pause(300);
            finger.draw("tiktok");
            finger.click(Canvas.MIDDLE, 142);
            assertNull(finger.app());

            // Without an account there's nothing to do in Discord.
            finger.icon(App.DISCORD);
            assertEquals(SitePage.Sheet.LINK, sheet());
            finger.pause(300);
            finger.draw("discord");
        } finally {
            phone.web.close();
        }
        assertEquals(0, ProcessHandle.allProcesses().filter(p -> p.info().commandLine().orElse("").contains(folder.toString())).count(), "Chrome is still running");
    }
}
