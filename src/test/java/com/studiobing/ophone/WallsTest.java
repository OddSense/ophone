package com.studiobing.ophone;

import com.google.gson.JsonParser;
import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The phone's own wallpapers. */
class WallsTest {
    private static byte[] file(String name) throws Exception {
        try (var in = WallsTest.class.getResourceAsStream("/assets/ophone/" + name)) {
            assertNotNull(in, name);
            return in.readAllBytes();
        }
    }

    @Test
    void files() throws Exception {
        var words = JsonParser.parseString(new String(file("lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        List<String> all = new ArrayList<>();
        for (Wallpaper.Group group : Wallpaper.GROUPS) {
            assertTrue(words.has("ophone." + group.title()), group.title());
            for (String word : group.words()) all.add(word.substring(Wallpaper.ART.length()));
        }
        assertEquals(46, all.size());
        assertEquals(new HashSet<>(all), Wallpaper.OWN);
        assertEquals(Wallpaper.USUAL, all.getFirst(), "the usual one is the first");
        for (String own : all) {
            assertTrue(words.has("ophone.wall." + own), own);
            try (NativeImage large = Jpeg.read(file("textures/gui/wall/" + own + ".jpg")); NativeImage small = Jpeg.read(file("textures/gui/wall/small/" + own + ".jpg"))) {
                assertEquals(936F / 432, (float) large.getHeight() / large.getWidth(), 0.01F, own);
                assertTrue(large.getWidth() >= 432, own);
                assertEquals(240, small.getWidth(), own);
                assertEquals(520, small.getHeight(), own);
            }
        }
    }

    @Test
    void gone() throws Exception {
        Shots shots = new Shots("walls gone");
        Phone phone = shots.phone;
        assertEquals("art:reef", Wallpaper.now(phone), "without a choice");
        // What was the usual one until 0.27.0 isn't there anymore.
        phone.settings.wallpaper("art:evening");
        assertEquals("art:reef", Wallpaper.now(phone));
        assertEquals("art:reef", Wallpaper.of(phone, "art:"));
        phone.settings.wallpaper("art:nether");
        assertEquals("art:nether", Wallpaper.now(phone));
        phone.settings.wallpaper("color:3");
        assertEquals("color:3", Wallpaper.now(phone));
        phone.settings.wallpaper("not-there.png");
        assertEquals("art:reef", Wallpaper.now(phone));
        assertEquals(Wallpaper.tint(phone, "art:reef"), Wallpaper.tint(phone, "art:evening"));
    }

    /** However many are looked at, only a few large ones are kept. */
    @Test
    void room() throws Exception {
        Shots shots = new Shots("walls room");
        Field field = Walls.class.getDeclaredField("large");
        field.setAccessible(true);
        Map<?, ?> large = (Map<?, ?>) field.get(null);
        for (String own : Wallpaper.OWN) {
            shots.phone.settings.wallpaper(Wallpaper.of(own));
            shots.finger.until("the large one is there", 20, () -> large.containsKey(own));
            assertTrue(large.size() <= 6, large.size() + " large ones");
        }
        shots.close();
    }

    /** What they look like, and that everything on the almost white ones can be read. */
    @Test
    void looks() throws Exception {
        Shots shots = new Shots("walls");
        shots.across = 8;
        shots.wide = 360;
        Phone phone = shots.phone;
        for (String own : List.of("reef", "silver", "pearl", "whitetiles", "goldenforest", "meadow", "haze", "graphite")) {
            phone.settings.wallpaper(Wallpaper.of(own));
            shots.finger.lock();
            shots.finger.pause(500);
            shots.take(own + " lock");
        }
        for (String own : List.of("reef", "silver", "pearl", "whitetiles", "goldenforest", "meadow", "haze", "graphite")) {
            phone.settings.wallpaper(Wallpaper.of(own));
            phone.home();
            shots.finger.set("locked", false);
            shots.finger.pause(500);
            shots.take(own + " home");
            shots.large(own + " home");
        }
        // A folder, the App Library and the controls are on top of it too.
        phone.settings.wallpaper("art:pearl");
        Layout layout = phone.home.layout();
        Layout.Item notes = layout.pages.getFirst().stream().filter(item -> item.app == App.NOTES).findFirst().orElseThrow();
        notes.apps = new ArrayList<>(List.of(App.NOTES, App.MAPS, App.CLOCK));
        notes.app = null;
        notes.folder = "Useful";
        shots.finger.pause(300);
        shots.take("with a folder");
        shots.finger.click(Canvas.MIDDLE - 9, 76);
        shots.finger.pause(700);
        shots.take("the folder");
        shots.finger.click(Canvas.MIDDLE, 150);
        shots.finger.pause(700);
        for (int i = 0; i < 3; i++) {
            shots.finger.drag(Canvas.RIGHT - 10, 120, Canvas.X + 10, 120, 0);
            shots.finger.pause(700);
        }
        shots.take("library");
        for (int i = 0; i < 3; i++) {
            shots.finger.drag(Canvas.X + 10, 120, Canvas.RIGHT - 10, 120, 0);
            shots.finger.pause(700);
        }
        phone.shade.open(Shade.Over.CONTROLS);
        shots.finger.pause(700);
        shots.take("controls");
        phone.home();
        shots.finger.pause(700);
        phone.look().large = true;
        shots.take("large");
        shots.close();
    }

    /** On the almost white ones, and only there, the top is black, but not on the lock screen, which has a shade. */
    @Test
    void light() throws Exception {
        Shots shots = new Shots("walls light");
        Phone phone = shots.phone;
        for (String own : Wallpaper.OWN) {
            phone.settings.wallpaper(Wallpaper.of(own));
            shots.finger.screens();
            shots.finger.until("it's there", 5, () -> phone.home.light() == List.of("silver", "pearl", "whitetiles").contains(own));
            assertEquals(phone.home.light(), phone.pale(), own);
        }
        phone.settings.wallpaper("art:pearl");
        shots.finger.until("it's light", 5, () -> phone.pale());
        shots.finger.lock();
        assertFalse(phone.pale());
    }

    @Test
    void choosing() throws Exception {
        Shots shots = new Shots("walls choosing");
        shots.across = 5;
        Phone phone = shots.phone;
        phone.open(App.SETTINGS, "wallpaper");
        shots.finger.pause(500);
        shots.take("wallpaper");
        var type = Class.forName("com.studiobing.ophone.SettingsPage$Part");
        var jump = SettingsPage.class.getDeclaredMethod("jump", type);
        jump.setAccessible(true);
        jump.invoke(phone.page(), type.getEnumConstants()[List.of(type.getEnumConstants()).stream().map(Object::toString).toList().indexOf("GALLERY")]);
        shots.finger.pause(500);
        for (int i = 0; i < 9; i++) {
            shots.take("gallery " + i);
            shots.finger.wheel(Canvas.MIDDLE, 100, -6);
            shots.finger.pause(500);
        }
        shots.close();
    }
}
