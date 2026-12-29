package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.joml.Vector2f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The phone's own screens around a website, in the dark look and in the light one. */
class SiteLooksTest {
    private Phone phone;

    @AfterEach
    void dark() {
        Canvas.dress(true);
    }

    private BufferedImage draw(App app, SitePage.Sheet expected) throws Exception {
        assertEquals(expected, ((SitePage) phone.page()).sheet());
        BufferedImage image = null;
        for (int i = 0; i < 2; i++) {
            PictureTest.set(phone, Phone.class, "lastDrawn", System.nanoTime());
            PictureTest.set(phone, Phone.class, "changed", 0L);
            image = Studio.draw(Finger.WIDTH / Finger.SCALE, Finger.HEIGHT / Finger.SCALE, Finger.SCALE, 0xFF7FA6C9, context -> phone.draw(context, -1, -1));
        }
        return image;
    }

    /** How bright the glass is in a corner without anything, and what differs the most from that around its middle. */
    private static int[] light(BufferedImage image, float from, float to) {
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        Vector2f corner = pose.show(pose.turn(), Canvas.X + 4, 100, 0), a = pose.show(pose.turn(), Canvas.X + 5, from, 0), b = pose.show(pose.turn(), Canvas.RIGHT - 5, to, 0);
        int back = image.getRGB((int) corner.x, (int) corner.y) >> 8 & 255, most = back;
        for (int x = (int) a.x; x < b.x; x++) for (int y = (int) a.y; y < b.y; y++) {
            int green = image.getRGB(x, y) >> 8 & 255;
            if (Math.abs(green - back) > Math.abs(most - back)) most = green;
        }
        return new int[]{back, most};
    }

    @Test
    void bothLooks() throws Exception {
        Studio.open();
        Path folder = Files.createTempDirectory("ophone-looks");
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        for (String field : new String[]{"out", "close"}) PictureTest.set(phone, Phone.class, field, 1F);
        PictureTest.set(phone, Phone.class, "where", Phone.Where.CLOSE);
        PictureTest.set(phone, Phone.class, "locked", false);
        phone.lift = 1;
        settings.linked(Site.NETFLIX, true);
        settings.skip(Site.GEMINI);
        String save = System.getProperty("pictures");
        for (boolean dark : new boolean[]{true, false}) {
            phone.look().dark = dark;
            Canvas.dress(dark);
            BufferedImage all = null;
            int at = 0;
            for (Object[] one : new Object[][]{{App.SNAPCHAT, SitePage.Sheet.LINK}, {App.TWITCH, SitePage.Sheet.LINK}, {App.NETFLIX, SitePage.Sheet.LINK}, {App.TWITCH, SitePage.Sheet.SIGNING_IN}, {App.GEMINI, SitePage.Sheet.DOWNLOAD},
                {App.GEMINI, SitePage.Sheet.TROUBLE}, {App.GEMINI, SitePage.Sheet.SITE}, {App.GOOGLE, SitePage.Sheet.SITE}, {App.GEOMETRY, SitePage.Sheet.SITE}}) {
                App app = (App) one[0];
                SitePage.Sheet sheet = (SitePage.Sheet) one[1];
                PictureTest.set(phone.web, Web.class, "state", Web.State.FINE);
                SitePage page = new SitePage(phone, app);
                PictureTest.set(phone, Phone.class, "page", page);
                PictureTest.set(page, SitePage.class, "ready", sheet != SitePage.Sheet.DOWNLOAD && sheet != SitePage.Sheet.TROUBLE);
                PictureTest.set(page, SitePage.class, "asking", sheet == SitePage.Sheet.LINK);
                if (sheet == SitePage.Sheet.TROUBLE) PictureTest.set(phone.web, Web.class, "state", Web.State.FAILED);
                if (sheet == SitePage.Sheet.SIGNING_IN) PictureTest.set(phone.web, Web.class, "state", Web.State.SIGNING_IN);
                BufferedImage image = draw(app, sheet);
                if (sheet != SitePage.Sheet.SITE) {
                    int[] light = light(image, 70, 77);
                    assertEquals(dark ? 0 : 255, light[0], app + " " + sheet);
                    assertTrue(Math.abs(light[1] - light[0]) > 200, app + " " + sheet + " can't be read, " + light[1] + " on " + light[0]);
                }
                Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
                int wide = (int) (pose.scale() * Pose.WIDTH), left = (int) (pose.x() - wide / 2F);
                if (all == null) all = new BufferedImage(wide * 9, image.getHeight(), BufferedImage.TYPE_INT_RGB);
                all.getGraphics().drawImage(image.getSubimage(left, 0, wide, image.getHeight()), wide * at++, 0, null);
            }
            if (save != null) Studio.save(all, new File(save, "looks-" + (dark ? "dark" : "light") + ".png"));
        }
    }
}
