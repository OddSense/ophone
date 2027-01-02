package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.joml.Vector2f;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Somebody's phone after a while of playing, with a finger to use it, and a sheet of pictures of it next to each other to look at.
 * Only saves them when the test runs with -Ppictures=(folder).
 */
final class Shots implements AutoCloseable {
    /** How wide one is on the sheet, and how many are next to each other there. */
    int wide = 400, across = 4;
    final Phone phone;
    final Settings settings;
    final Finger finger;
    final Stage stage;
    final Path folder;
    private final String name;
    private final List<BufferedImage> taken = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private int sheets;

    Shots(String name) throws Exception {
        this.name = name;
        Studio.open();
        Studio.behind = null;
        MinecraftClient client = MinecraftClient.getInstance();
        TestWorld.putAny(net.minecraft.util.thread.ThreadExecutor.class, client, "tasks", new java.util.concurrent.ConcurrentLinkedQueue<>());
        String skin = System.getProperty("skin"), behind = System.getProperty("behind");
        stage = new Stage(skin == null ? null : Path.of(skin), false);
        int px = (int) Math.floor(client.player.getX()), pz = (int) Math.floor(client.player.getZ());
        stage.move(px + 0.5, Stage.ground(px, pz) + 1, pz + 0.5, client.player.getYaw());
        folder = Files.createTempDirectory("ophone-shots");
        Path photos = folder.resolve("photos");
        Files.createDirectories(photos);
        BufferedImage world = behind == null ? null : javax.imageio.ImageIO.read(new File(behind));
        if (world != null) for (int i = 0; i < 8; i++) {
            BufferedImage photo = new BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB);
            int high = world.getHeight() * (i % 3 + 2) / 5, wide = high * 3 / 4, x = (world.getWidth() - wide) * (i * 37 % 100) / 100, y = (world.getHeight() - high) * (i * 53 % 60) / 100;
            Graphics2D g = photo.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(world, 0, 0, 600, 800, x, y, x + wide, y + high, null);
            g.dispose();
            javax.imageio.ImageIO.write(photo, "png", photos.resolve("2026-12-2" + i + "_12.00.00.png").toFile());
        }
        settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        phone = new Phone(settings, new Web(folder, settings, List.of("--use-fake-device-for-media-stream", "--mute-audio")), new Photos(photos), new PictureTest.CallsPictures());
        // Nobody's voice, whatever a test films.
        phone.films.microphone = (rate, ear) -> () -> {
        };
        // And nothing's ever said out loud on the computer that runs it.
        phone.siri.kore.other = new Siri.Voice() {
            @Override
            public void say(String text, float loud) {
            }

            @Override
            public void hush() {
            }
        };
        phone.enter(folder.resolve("world"));
        for (int i = 0; i < 300; i++) {
            phone.atlas.tick(client);
            if (i % 20 == 0) Thread.sleep(3);
        }
        String map = Atlas.name(stage.world);
        phone.places.add(new Places.Place("House", map, 18, -10));
        finger = new Finger(phone, name);
        finger.pause(300);
    }

    /** Something new from three apps. */
    void news() {
        phone.notices.post(App.CALLS, "Zuri", "Zuri", Canvas.say("missed_call"), () -> {
        });
        phone.notices.post(App.DISCORD, "Efe", "Efe", "did you see the new snapshot? copper everything", () -> {
        });
        phone.notices.post(App.MESSAGES, "Noor", "Noor", "can I borrow your trident", () -> {
        });
        phone.notices.hide();
    }

    /** Remembers what it looks like now. */
    void take(String label) throws Exception {
        take(label, null);
    }

    /** @param mouse where it is on the phone, or null */
    void take(String label, Vector2f mouse) throws Exception {
        if (System.getProperty("pictures") == null) return;
        // Pictures that are still being read are there after a moment.
        finger.pause(120);
        boolean sideways = phone.sideways();
        Pose pose = sideways ? Pose.wide(Finger.WIDTH, Finger.HEIGHT) : Pose.close(Finger.WIDTH, Finger.HEIGHT);
        Vector2f at = mouse == null ? new Vector2f(-1, -1) : pose.show(pose.turn(), mouse.x, mouse.y, 0);
        BufferedImage all = Studio.draw(Finger.WIDTH / Finger.SCALE, Finger.HEIGHT / Finger.SCALE, Finger.SCALE, 0xFF7FA6C9, context -> phone.draw(context, at.x, at.y));
        Vector2f from = pose.show(pose.turn(), Pose.LEFT - 4, Pose.TOP - 3, 0), to = pose.show(pose.turn(), Pose.right() + 4, Pose.bottom() + 3, 0);
        int x = Math.max(0, (int) Math.min(from.x, to.x)), y = Math.max(0, (int) Math.min(from.y, to.y)), w = Math.min(all.getWidth() - x, (int) Math.abs(to.x - from.x)), h = Math.min(all.getHeight() - y, (int) Math.abs(to.y - from.y));
        BufferedImage small = new BufferedImage(wide, Math.round((float) wide * h / w), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.drawImage(all.getSubimage(x, y, w, h).getScaledInstance(small.getWidth(), small.getHeight(), java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();
        taken.add(small);
        labels.add(label);
        if (taken.size() == 2 * across) save();
    }

    /** One at full size, for details. */
    void large(String label) throws Exception {
        finger.pause(120);
        finger.draw(label);
    }

    /** Writes the sheet with everything since the last one: (name)-sheet1.png and so on. */
    void save() throws Exception {
        String to = System.getProperty("pictures");
        if (to == null || taken.isEmpty()) return;
        int row = taken.stream().mapToInt(BufferedImage::getHeight).max().orElse(0) + 24, count = Math.min(across, taken.size());
        BufferedImage sheet = new BufferedImage(count * (wide + 10), (taken.size() + across - 1) / across * row, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        g.setColor(Color.WHITE);
        for (int i = 0; i < taken.size(); i++) {
            int x = i % across * (wide + 10) + 5, y = i / across * row;
            g.drawString(labels.get(i), x + 4, y + 16);
            g.drawImage(taken.get(i), x, y + 22, null);
        }
        g.dispose();
        Studio.save(sheet, new File(to, name + "-sheet" + ++sheets + ".png"));
        taken.clear();
        labels.clear();
    }

    /** Everything's put away again for the next test. */
    @Override
    public void close() throws Exception {
        save();
        phone.web.close();
        Stage.leave();
    }
}
