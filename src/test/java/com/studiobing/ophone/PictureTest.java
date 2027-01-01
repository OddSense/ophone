package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.texture.NativeImage;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the phone looks like, drawn by the game's own code without a game. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class PictureTest {
    private static final int W = 3840, H = 2160;
    private final File folder = new File(System.getProperty("pictures"));
    private Phone phone;
    private BufferedImage world;
    private final java.util.Map<Integer, GpuTexture> worlds = new java.util.HashMap<>();
    private boolean faked;
    private final List<java.util.concurrent.CompletableFuture<Void>> saving = new java.util.ArrayList<>();

    /** Puts a picture on the site like Chrome does. */
    private void site(Site site, String name) throws Exception {
        File file = new File(folder, name);
        if (!file.isFile()) return;
        var out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(javax.imageio.ImageIO.read(file), "jpg", out);
        var accept = phone.web.frames.getClass().getDeclaredMethod("accept", Site.class, String.class);
        accept.setAccessible(true);
        long before = phone.web.frames.count();
        accept.invoke(phone.web.frames, site, Base64.getEncoder().encodeToString(out.toByteArray()));
        for (int i = 0; i < 200 && phone.web.frames.count() == before; i++) Thread.sleep(10);
    }

    static void set(Object on, Class<?> type, String field, Object value) throws Exception {
        var f = type.getDeclaredField(field);
        f.setAccessible(true);
        f.set(on, value);
    }

    private void set(String field, Object value) throws Exception {
        set(phone, Phone.class, field, value);
    }

    private void web(String field, Object value) throws Exception {
        set(phone.web, Web.class, field, value);
    }

    /** What the game has drawn before the phone, upside down like the graphics chip has it. */
    private void world(int width, int height) throws Exception {
        if (world == null) return;
        GpuTexture texture = worlds.get(width);
        if (texture == null) {
            BufferedImage fit = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = fit.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(world, 0, height, width, -height, null);
            g.dispose();
            texture = RenderSystem.getDevice().createTexture("world", 15, TextureFormat.RGBA8, width, height, 1, 1);
            try (NativeImage image = new NativeImage(width, height, false)) {
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setColorArgb(x, y, 0xFF000000 | fit.getRGB(x, y));
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image);
            }
            worlds.put(width, texture);
        }
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(texture, MinecraftClient.getInstance().getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, width, height);
    }

    private BufferedImage draw(int width, int height, int scale, Vector2f mouse, String save) throws Exception {
        Studio.behind = () -> {
            try {
                world(width, height);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        // Pictures that are still being read are there the second time.
        BufferedImage image = null;
        for (int i = 0; i < 3; i++) {
            set("lastDrawn", System.nanoTime());
            Pose pose = Pose.close(width, height);
            Vector2f at = mouse == null ? new Vector2f(-1, -1) : pose.show(pose.turn(), mouse.x, mouse.y, 0);
            image = Studio.draw(width / scale, height / scale, scale, 0xFF7FA6C9, context -> phone.draw(context, at.x, at.y));
            if (!faked) break;
            Thread.sleep(60);
            chores();
        }
        BufferedImage done = image;
        // Each one is big, so only a few wait at once.
        if (saving.size() >= 4) saving.get(saving.size() - 4).join();
        if (save != null) saving.add(java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                Studio.save(done, new File(folder, "phone-" + save + ".png"));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }));
        return image;
    }

    /** What the game does between two frames. */
    private static void chores() throws Exception {
        MinecraftClient client = MinecraftClient.getInstance();
        var tasks = net.minecraft.util.thread.ThreadExecutor.class.getDeclaredMethod("runTasks");
        tasks.setAccessible(true);
        tasks.invoke(client);
    }

    private void close(String name) throws Exception {
        close(name, null);
    }

    private void close(String name, Vector2f mouse) throws Exception {
        where(Phone.Where.CLOSE);
        draw(W, H, 4, mouse, name);
    }

    /** One picture isn't enough for something that's on its way in. */
    private static void there(Bloom bloom) throws Exception {
        for (bloom.go(true); !bloom.ready(); bloom.go(true)) Thread.sleep(16);
        Thread.sleep(200);
        bloom.go(true);
    }

    private void hand(String name) throws Exception {
        where(Phone.Where.HAND);
        draw(W, H, 4, null, name);
    }

    private void where(Phone.Where where) throws Exception {
        set("where", where);
        set("locked", where == Phone.Where.AWAY);
        set("lift", where == Phone.Where.AWAY ? 0F : 1F);
        set("out", where == Phone.Where.AWAY ? 0F : 1F);
        set("close", where == Phone.Where.CLOSE || where == Phone.Where.AIM ? 1F : 0F);
        set("changed", -10_000L);
        set("leaving", null);
    }

    private Settings settings;
    private Stage stage;

    /** Somebody's phone after a while of playing. */
    private void prepare() throws Exception {
        Studio.open();
        MinecraftClient client = MinecraftClient.getInstance();
        TestWorld.putAny(net.minecraft.util.thread.ThreadExecutor.class, client, "tasks", new java.util.concurrent.ConcurrentLinkedQueue<>());
        faked = true;
        String skin = System.getProperty("skin"), behind = System.getProperty("behind");
        stage = new Stage(skin == null ? null : Path.of(skin), false);
        int px = (int) Math.floor(client.player.getX()), pz = (int) Math.floor(client.player.getZ());
        stage.move(px + 0.5, Stage.ground(px, pz) + 1, pz + 0.5, client.player.getYaw());
        if (behind != null) world = javax.imageio.ImageIO.read(new File(behind));
        Path temp = Files.createTempDirectory("ophone-look"), shots = temp.resolve("photos");
        Files.createDirectories(shots);
        if (world != null) for (int i = 0; i < 8; i++) {
            BufferedImage photo = new BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB);
            int high = world.getHeight() * (i % 3 + 2) / 5, wide = high * 3 / 4, x = (world.getWidth() - wide) * (i * 37 % 100) / 100, y = (world.getHeight() - high) * (i * 53 % 60) / 100;
            Graphics2D g = photo.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(world, 0, 0, 600, 800, x, y, x + wide, y + high, null);
            g.dispose();
            javax.imageio.ImageIO.write(photo, "png", shots.resolve("2026-12-2" + i + "_12.00.00.png").toFile());
        }
        settings = new Settings(temp.resolve("ophone.json"));
        CallsPictures voice = new CallsPictures();
        phone = new Phone(settings, new Web(temp, settings, List.of()), new Photos(shots), voice);
        settings.linked(Site.YOUTUBE, true);
        settings.skip(Site.INSTAGRAM);
        for (App app : App.values()) if (app.extra()) phone.home.install(app);
        phone.enter(temp.resolve("world"));
        for (int i = 0; i < 400; i++) {
            phone.atlas.tick(client);
            if (i % 20 == 0) Thread.sleep(5);
        }
        String map = Atlas.name(stage.world);
        phone.places.add(new Places.Place("House", map, 18, -10));
        phone.places.add(new Places.Place("Iron Farm", map, 61, 44));
        long now = System.currentTimeMillis(), minute = 60_000;
        talk("Kai", now - 26 * 60 * minute, "yo are you on later?", "yeah after 6");
        talk("Kai", now - 9 * minute, "found a village past the river", "no way, send coords", "x 412 z -88", "bring your axe, there's a pillager outpost right next to it", "omw");
        talk("Noor", now - 40 * minute, "can I borrow your trident");
        talk("Zuri", now - 5 * minute, "who's up for the dragon?", "me", "give me 5 minutes");
        phone.chats.talk("Noor").unread = 1;
        // Until all of them are there.
        Thread.sleep(2000);
    }

    private void news() {
        phone.notices.post(App.CALLS, "Zuri", "Zuri", Canvas.say("missed_call"), () -> {
        });
        phone.notices.post(App.DISCORD, "Efe", "Efe", "did you see the new snapshot? copper everything", () -> {
        });
        phone.notices.post(App.MESSAGES, "Noor", "Noor", "can I borrow your trident", () -> {
        });
    }

    private void outside(long time, float rain, float thunder, Object biome) throws Exception {
        MinecraftClient client = MinecraftClient.getInstance();
        ((net.minecraft.client.world.ClientWorld.Properties) client.world.getLevelProperties()).setTimeOfDay(24000L * 12 + time);
        for (String name : new String[]{"rainGradient", "lastRainGradient"}) TestWorld.putFloat(net.minecraft.world.World.class, client.world, name, rain);
        for (String name : new String[]{"thunderGradient", "lastThunderGradient"}) TestWorld.putFloat(net.minecraft.world.World.class, client.world, name, thunder);
        @SuppressWarnings("unchecked") var key = (net.minecraft.registry.RegistryKey<net.minecraft.world.biome.Biome>) biome;
        var entry = TestWorld.registries.getOrThrow(net.minecraft.registry.RegistryKeys.BIOME).getOrThrow(key);
        TestWorld.putAny(net.minecraft.world.World.class, client.world, "biomeAccess", new net.minecraft.world.biome.source.BiomeAccess((x, y, z) -> entry, 0));
        set(phone.weather, Weather.class, "looked", -100_000L);
    }

    /** The lock screen, the weather in every kind of world, and what a site may ask for. */
    @Test
    void newer() throws Exception {
        prepare();
        lock("lock-empty");
        news();
        phone.notices.hide();
        lock("lock");
        set("lift", 0.35F);
        set("holdsLock", true);
        draw(W, H, 4, null, "lock-pushed");
        set("holdsLock", false);
        where(Phone.Where.HAND);
        set("locked", true);
        set("lift", 0F);
        draw(W, H, 4, null, "lock-hand");
        where(Phone.Where.CLOSE);
        set("locked", true);
        set("lift", 0F);
        draw(1920, 1080, 2, null, "lock-1080");
        close("home-small-window-check");
        where(Phone.Where.CLOSE);
        draw(1920, 1080, 2, null, "home-1080");

        app(App.WEATHER, "weather-sun");
        phone.page().wheel(new Vector2f(39, 140), 20);
        close("weather-sun-down");
        hand("weather-hand");
        var biomes = net.minecraft.world.biome.BiomeKeys.class;
        Object[][] all = {{"night", 16000L, 0F, 0F, "PLAINS"}, {"evening", 12400L, 0F, 0F, "CHERRY_GROVE"}, {"rain", 5000L, 1F, 0F, "SWAMP"}, {"thunder", 15000L, 1F, 1F, "DARK_FOREST"}, {"snow", 4000L, 1F, 0F, "SNOWY_PLAINS"}, {"desert", 7000L, 0F, 0F, "DESERT"}};
        for (Object[] one : all) {
            outside((Long) one[1], (Float) one[2], (Float) one[3], biomes.getField((String) one[4]).get(null));
            phone.page().opened();
            close("weather-" + one[0]);
            if (!one[0].equals("rain") && !one[0].equals("night")) continue;
            phone.page().wheel(new Vector2f(39, 140), 20);
            close("weather-" + one[0] + "-down");
        }
        phone.home();
        close("home-snow");
        settings.fahrenheit(true);
        settings.allow(Site.DISCORD, Web.Wish.MICROPHONE, true);
        settings.allow(Site.DISCORD, Web.Wish.CAMERA, true);
        settings.allow(Site.TIKTOK, Web.Wish.MICROPHONE, false);
        app(App.SETTINGS, "settings-top");
        phone.page().wheel(new Vector2f(39, 100), 30);
        close("settings-down");
        app(App.DISCORD, "asking-before");
        set(phone.page(), SitePage.class, "ready", true);
        site(Site.DISCORD, "site-youtube-first.png");
        set("question", new Phone.Question(App.DISCORD, "Discord", Web.Wish.CAMERA, yes -> {
        }));
        there(phone.shade.asks);
        close("question", new Vector2f(50, 97));
        set("question", new Phone.Question(App.GOOGLE, "www.example.com", Web.Wish.MICROPHONE, yes -> {
        }));
        phone.open(App.GOOGLE);
        set("question", new Phone.Question(App.GOOGLE, "www.example.com", Web.Wish.MICROPHONE, yes -> {
        }));
        there(phone.shade.asks);
        close("question-google");
        saving.forEach(java.util.concurrent.CompletableFuture::join);
        Stage.leave();
    }

    private void lock(String name) throws Exception {
        where(Phone.Where.CLOSE);
        set("locked", true);
        set("lift", 0F);
        draw(W, H, 4, null, name);
    }

    @Test
    void look() throws Exception {
        prepare();
        MinecraftClient client = MinecraftClient.getInstance();
        long now = System.currentTimeMillis(), minute = 60_000;

        // The home screen and what comes down over it.
        close("home");
        hand("home-hand");
        close("home-hover", new Vector2f(phone.home.place(App.NOTES).x() + 6, phone.home.place(App.NOTES).y() + 6));
        if (System.getProperty("only") != null) {
            where(Phone.Where.HAND);
            set("close", 0.5F);
            set("lastDrawn", System.nanoTime());
            close("half");
            client.options.getMainArm().setValue(net.minecraft.util.Arm.LEFT);
            hand("right");
            client.options.getMainArm().setValue(net.minecraft.util.Arm.RIGHT);
            saving.forEach(java.util.concurrent.CompletableFuture::join);
            Stage.leave();
            return;
        }
        news();
        since(phone.notices, "bannerSince", net.minecraft.util.Util.getMeasuringTimeMs() - 1000);
        close("banner");
        where(Phone.Where.AWAY);
        since(phone.notices, "bannerSince", net.minecraft.util.Util.getMeasuringTimeMs() - 1000);
        draw(W, H, 4, null, "banner-away");
        phone.notices.hide();
        shade(Shade.Over.CONTROLS, "controls");

        // Its own apps.
        app(App.MESSAGES, "messages");
        phone.talk("Kai");
        close("talk");
        hand("talk-hand");
        phone.talk("Zuri");
        ((MessagesPage) phone.page()).type("on my way");
        close("talk-writing");
        phone.home();
        app(App.MAPS, "maps");
        hand("maps-hand");
        phone.page().down(new Vector2f(30, 60));
        phone.page().up(new Vector2f(30, 60));
        close("maps-pin");
        tap(39, 146);
        phone.places.go(phone.places.all().getLast());
        close("maps-route");
        phone.places.go(null);
        set(phone.page(), MapsPage.class, "listing", true);
        close("maps-list");
        set(phone.page(), MapsPage.class, "listing", false);
        app(App.PHOTOS, "photos");
        if (!phone.photos.all().isEmpty()) {
            phone.photo(phone.photos.all().get(1));
            close("photo");
            phone.home();
            app(App.PHOTOS, "photos-again");
            var select = PhotosPage.class.getDeclaredMethod("select");
            select.setAccessible(true);
            select.invoke(phone.page());
            close("photo-choose");
        }
        app(App.CAMERA, "camera");
        app(App.SETTINGS, "settings");

        app(App.CALLS, "contacts");
        phone.calls.past().add(new Calls.Past("Zuri", now - 3 * minute, false, -1));
        phone.calls.past().add(new Calls.Past("Kai", now - 70 * minute, true, 312));
        phone.calls.past().add(new Calls.Past("Noor", now - 30 * 60 * minute, false, 45));
        phone.home();
        set(phone.calls, Calls.class, "past", phone.calls.past());
        app(App.CALLS, "calls-empty-tab");
        var choose = CallsPage.class.getDeclaredMethod("choose", boolean.class);
        choose.setAccessible(true);
        choose.invoke(phone.page(), false);
        close("recents");
        phone.calls.signal(false, "Zuri", "[oPhone] Calling (abcdefgh)");
        close("ringing");
        where(Phone.Where.AWAY);
        set("out", 1F);
        draw(W, H, 4, null, "ringing-hand");
        set(phone.calls, Calls.class, "state", Calls.State.TALKING);
        set(phone.calls, Calls.class, "ticks", 20 * 83);
        close("talking");
        phone.home();
        close("island");
        set(phone.calls, Calls.class, "state", Calls.State.NONE);

        // Websites.
        phone.open(App.YOUTUBE);
        set(phone.page(), SitePage.class, "ready", true);
        site(Site.YOUTUBE, "site-youtube-first.png");
        where(Phone.Where.CLOSE);
        // Nothing may be over what's compared.
        phone.notices.hide();
        BufferedImage close = draw(W, H, 4, null, "youtube");
        hand("youtube-hand");
        same(close);
        where(Phone.Where.CLOSE);
        draw(1920, 1080, 2, null, "youtube-1080");
        where(Phone.Where.HAND);
        draw(1920, 1080, 2, null, "youtube-1080-hand");
        phone.louder(Settings.STEP);
        close("volume");
        shade(Shade.Over.APPS, "apps");
        client.options.getMainArm().setValue(net.minecraft.util.Arm.LEFT);
        hand("youtube-right");
        client.options.getMainArm().setValue(net.minecraft.util.Arm.RIGHT);
        phone.open(App.TIKTOK);
        set(phone.page(), SitePage.class, "ready", true);
        close("link", new Vector2f(39, 125));
        phone.open(App.DISCORD);
        set(phone.page(), SitePage.class, "ready", true);
        set(phone.page(), SitePage.class, "asking", false);
        close("needed");
        phone.open(App.INSTAGRAM);
        set(phone.page(), SitePage.class, "ready", true);
        close("loading");
        web("state", Web.State.DOWNLOADING);
        web("progress", 0.63);
        close("downloading");
        web("state", Web.State.FINE);
        phone.open(App.GOOGLE);
        set(phone.page(), SitePage.class, "ready", true);
        site(Site.GOOGLE, "site-google-first.png");
        close("google");

        // A wide video.
        if (new File(folder, "site-youtube-wide.png").isFile()) {
            phone.open(App.YOUTUBE);
            set(phone.page(), SitePage.class, "ready", true);
            site(Site.YOUTUBE, "site-youtube-wide.png");
            // Stands in for Chrome, which is what knows that a video is wide.
            Class<?> type = Class.forName("com.studiobing.ophone.web.Tab");
            Object tab = TestWorld.make(type);
            set(tab, type, "sideways", true);
            web("open", tab);
            set("turn", 1F);
            close("wide");
            hand("wide-hand");
            set("turn", 0.5F);
            hand("wide-turning");
            client.options.getMainArm().setValue(net.minecraft.util.Arm.LEFT);
            set("turn", 1F);
            hand("wide-right");
            close("wide-close-right");
            client.options.getMainArm().setValue(net.minecraft.util.Arm.RIGHT);
            web("open", null);
            set("turn", 0F);
        }

        // An app on its way out of its icon.
        phone.home();
        phone.open(App.MESSAGES);
        where(Phone.Where.CLOSE);
        set("jumped", false);
        faked = false;
        set("changed", net.minecraft.util.Util.getMeasuringTimeMs() - 25);
        draw(W, H, 4, null, "opening");

        saving.forEach(java.util.concurrent.CompletableFuture::join);
        Stage.leave();
    }

    /** What it costs to draw, which happens every frame. */
    @Test
    void cost() throws Exception {
        prepare();
        MinecraftClient client = MinecraftClient.getInstance();
        for (String what : new String[]{"home", "home", "lock", "weather", "messages"}) {
            if (what.equals("weather")) phone.open(App.WEATHER);
            else if (what.equals("messages")) phone.talk("Kai");
            else phone.home();
            where(Phone.Where.HAND);
            if (what.equals("lock")) {
                news();
                phone.notices.hide();
                set("locked", true);
                set("lift", 0F);
            }
            Thread main = Thread.currentThread();
            java.util.Map<String, Integer> seen = new java.util.HashMap<>();
            boolean[] over = {false};
            Thread watcher = new Thread(() -> {
                while (!over[0]) {
                    for (StackTraceElement at : main.getStackTrace()) {
                        String name = at.getClassName();
                        if (name.startsWith("com.studiobing")) {
                            seen.merge(name.substring(name.lastIndexOf('.') + 1) + "." + at.getMethodName(), 1, Integer::sum);
                            break;
                        }
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(400_000);
                }
            });
            for (int i = 0; i < 1500; i++) phone.draw(new DrawContext(client, new GuiRenderState(), -1, -1), -1, -1);
            watcher.start();
            long start = System.nanoTime();
            for (int i = 0; i < 1000; i++) phone.draw(new DrawContext(client, new GuiRenderState(), -1, -1), -1, -1);
            long took = (System.nanoTime() - start) / 1000 / 1000;
            over[0] = true;
            watcher.join();
            System.out.println("PICTURE " + what + " in the hand takes " + took + " microseconds a frame " + seen.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(9).toList());
        }
        Stage.leave();
    }

    private void since(Object on, String field, long value) throws Exception {
        set(on, on.getClass(), field, value);
    }

    private void shade(Shade.Over what, String name) throws Exception {
        phone.shade.open(what);
        phone.shade.pull.part = 1;
        close(name);
        phone.shade.over = Shade.Over.NONE;
        phone.shade.pull.part = 0;
    }

    private void app(App app, String name) throws Exception {
        phone.open(app);
        close(name);
    }

    private void tap(float x, float y) {
        Canvas.Spot spot = phone.spot(new Vector2f(x, y));
        if (spot != null) spot.action().run();
    }

    private void talk(String name, long time, String... lines) {
        Chats.Talk talk = phone.chats.talk(name);
        for (int i = 0; i < lines.length; i++) {
            boolean mine = i % 2 == 1;
            Chats.Line line = new Chats.Line(mine, mine ? "OddSense_" : name, lines[i], time + i * 20_000L);
            talk.lines.add(line);
        }
    }

    /** A voice chat with nobody in it. */
    static final class CallsPictures implements Voice {
        @Override
        public boolean muted() {
            return false;
        }

        @Override
        public void muted(boolean muted) {
        }
    }

    /** Up close, every pixel of the site is exactly one in the window. */
    private void same(BufferedImage window) throws Exception {
        File file = new File(folder, "site-youtube-first.png");
        if (!file.isFile()) return;
        BufferedImage site = javax.imageio.ImageIO.read(file);
        if (site.getHeight() != Web.HEIGHT * 2) {
            System.out.println("PICTURE the site's picture is from another version, so it can't be compared");
            return;
        }
        Pose pose = Pose.close(window.getWidth(), window.getHeight());
        Vector2f at = pose.show(pose.turn(), Pose.GLASS_X, Pose.GLASS_Y + Pose.STATUS, 0);
        int x = Math.round(at.x), y = Math.round(at.y), far = 0;
        for (int j = 4; j < site.getHeight() - 4; j += 3) {
            for (int i = 4; i < site.getWidth() - 4; i += 3) {
                int a = site.getRGB(i, j), b = window.getRGB(x + i, y + j);
                for (int shift = 0; shift < 24; shift += 8) if (Math.abs((a >> shift & 255) - (b >> shift & 255)) > 40) far++;
            }
        }
        double part = far / (double) (site.getWidth() * site.getHeight() / 3);
        System.out.printf("PICTURE %.3f%% of the site's colors are off, the rest is within what JPEG does%n", part * 100);
        assertTrue(part < 0.02, "the site isn't sharp or not in its place: " + part);
        assertEquals(828, site.getWidth());
    }
}
