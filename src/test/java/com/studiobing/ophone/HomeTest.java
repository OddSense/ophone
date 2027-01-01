package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Moving things around on the home screen, the App Library, and the App Store. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class HomeTest {
    private Phone phone;
    private Finger finger;

    private Phone phone(Path folder) throws Exception {
        Settings settings = new Settings(folder.resolve("ophone.json"));
        return new Phone(settings, new Web(folder, settings, List.of()), new Photos(folder.resolve("photos")), Voice.NONE);
    }

    private Layout layout() {
        return phone.home.layout();
    }

    private float[] middle(App app) {
        Home.Place at = phone.home.place(app);
        return new float[]{at.x() + at.wide() / 2, at.y() + at.high() / 2};
    }

    private void carry(App app, float x, float y, int rest) throws Exception {
        float[] at = middle(app);
        finger.carry(at[0], at[1], x, y, rest);
        finger.pause(400);
    }

    /** The middle of a place on the page. */
    private static float[] cell(int x, int y) {
        return new float[]{Home.LEFT + x * Home.STEP + Home.ICON / 2, Home.FIRST + y * Home.ROW + Home.ICON / 2};
    }

    private String where(App app) {
        Layout.Item item = layout().with(app);
        if (item == null) return "gone";
        int page = layout().page(item);
        return page < 0 ? "dock " + layout().dock.indexOf(item) : page + ": " + item.x + ", " + item.y + (item.apps == null ? "" : " in " + item.folder);
    }

    /** The button of the question about removing something, counted from above. */
    private void minus(App app) throws Exception {
        Home.Place at = phone.home.place(app);
        finger.click(at.x(), at.y());
    }

    @Test
    void home() throws Exception {
        Studio.open();
        new Stage(null, false);
        Path folder = Files.createTempDirectory("ophone-home");
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        phone = phone(folder);
        phone.enter(folder.resolve("world"));
        finger = new Finger(phone, "home");
        for (App app : App.values()) assertEquals(!app.extra(), phone.has(app));
        // A page that's known, whatever new phones come with.
        java.util.List<Layout.Item> page = layout().pages.getFirst();
        while (layout().pages.size() > 1) layout().pages.removeLast();
        page.removeIf(item -> item.widget == null);
        App[] apps = {App.MAPS, App.PHOTOS, App.WEATHER, App.NOTES, App.JUKEBOX, App.CALCULATOR, App.STORE, App.SETTINGS};
        for (int i = 0; i < apps.length; i++) page.add(Layout.Item.of(apps[i]).at(i % 4, 2 + i / 4));

        // Holding makes everything shake, and nothing opens.
        float[] at = middle(App.PHOTOS);
        finger.drag(at[0], at[1], at[0], at[1], 650);
        assertTrue(phone.home.editing());
        assertNull(finger.app());
        finger.pause(300);
        finger.draw("shaking");
        finger.icon(App.MAPS);
        assertNull(finger.app(), "nothing opens while it shakes");

        // Somewhere else on the page, with a gap in front.
        float[] to = cell(3, 5);
        carry(App.PHOTOS, to[0], to[1], 350);
        assertEquals("0: 3, 5", where(App.PHOTOS));
        // Between two others, which make room.
        to = cell(0, 2);
        carry(App.NOTES, to[0], to[1], 350);
        assertEquals("0: 0, 2", where(App.NOTES));
        assertEquals("0: 1, 2", where(App.MAPS));

        // Out of the bottom, and something else into it.
        to = cell(0, 5);
        carry(App.CAMERA, to[0], to[1], 350);
        assertEquals("0: 0, 5", where(App.CAMERA));
        assertEquals(3, layout().dock.size());
        finger.draw("three");
        carry(App.NOTES, Canvas.MIDDLE, Home.DOCK + Home.ICON / 2, 350);
        assertEquals(4, layout().dock.size());
        assertTrue(where(App.NOTES).startsWith("dock"));

        // One on another one makes a folder.
        to = middle(App.WEATHER);
        carry(App.PHOTOS, to[0], to[1], 600);
        assertEquals(where(App.WEATHER), where(App.PHOTOS));
        assertTrue(where(App.PHOTOS).endsWith("in Utilities"), where(App.PHOTOS));
        to = middle(App.PHOTOS);
        carry(App.CALCULATOR, to[0] + 3, to[1] + 3, 600);
        assertEquals(where(App.WEATHER), where(App.CALCULATOR));
        finger.icon(App.PHOTOS);
        finger.pause(400);
        finger.draw("folder");
        // A name for it.
        finger.click(Canvas.MIDDLE, 40);
        assertTrue(phone.home.typing());
        finger.type("Sky");
        finger.key(GLFW.GLFW_KEY_ENTER);
        assertTrue(where(App.PHOTOS).endsWith("in Sky"), where(App.PHOTOS));
        // And one out of it again.
        to = cell(2, 5);
        carry(App.WEATHER, to[0], to[1] + 6, 500);
        assertEquals("0: 2, 5", where(App.WEATHER));
        finger.click(Canvas.RIGHT - 10, Canvas.Y + 6);
        assertFalse(phone.home.editing(), "done");
        finger.icon(App.PHOTOS);
        finger.icon(App.CALCULATOR);
        assertEquals(App.CALCULATOR, finger.app(), "out of the folder");
        finger.line();

        // To another page over the edge.
        finger.pause(500);
        carry(App.MAPS, Canvas.RIGHT - 2, 100, 750);
        assertEquals(2, layout().pages.size());
        assertTrue(where(App.MAPS).startsWith("1: "), where(App.MAPS));
        finger.key(GLFW.GLFW_KEY_ESCAPE);
        assertFalse(phone.home.editing());
        assertEquals(Phone.Where.CLOSE, finger.where(), "only the shaking stops");

        // Pages, and the App Library after them.
        finger.drag(60, 90, 20, 92, 0);
        finger.pause(500);
        finger.draw("library");
        finger.icon(App.SETTINGS);
        assertEquals(App.SETTINGS, finger.app(), "from the App Library");
        finger.line();
        finger.drag(20, 90, 60, 92, 0);
        finger.drag(20, 90, 60, 92, 0);
        finger.pause(500);
        assertEquals(cell(0, 5)[0], middle(App.CAMERA)[0], 0.1, "the first page");

        // Off the home screen, but still in the App Library.
        at = middle(App.SETTINGS);
        finger.drag(at[0], at[1], at[0], at[1], 650);
        minus(App.SETTINGS);
        finger.pause(200);
        finger.draw("remove");
        finger.click(55, 81 + 33 / 2F - 8);
        assertEquals("gone", where(App.SETTINGS));
        assertTrue(phone.has(App.SETTINGS));

        // A widget, and one that's changed its mind.
        finger.click(Canvas.X + 10, Canvas.Y + 6);
        finger.pause(200);
        finger.draw("menu");
        finger.click(Canvas.X + 20, 21);
        finger.pause(500);
        finger.draw("widgets");
        finger.pull(Canvas.MIDDLE, 26, Canvas.MIDDLE, 85);
        finger.draw("widgets-pulled");
        finger.release(Canvas.MIDDLE, 85);
        finger.pause(500);
        finger.click(Canvas.X + 10, Canvas.Y + 6);
        finger.click(Canvas.X + 20, 21);
        finger.pause(500);
        long widgets = layout().all().stream().filter(item -> item.widget != null).count();
        // The first one, and then the button below it.
        finger.click(Canvas.MIDDLE - 16, 50);
        finger.pause(500);
        finger.draw("one-widget");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 11);
        assertEquals(widgets + 1, layout().all().stream().filter(item -> item.widget != null).count());
        finger.pause(500);
        finger.draw("more-widgets");
        phone.home.done();

        // The App Store.
        phone.open(App.STORE);
        finger.pause(400);
        finger.draw("store");
        float get = Canvas.RIGHT - 4 - 7, first = Canvas.LARGE + 12 + 1 + StorePage.ROW / 2;
        finger.click(Canvas.RIGHT - 9, StorePage.BAR + 6);
        finger.click(Canvas.MIDDLE, Canvas.LARGE + 5);
        finger.type("youtube");
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.click(get, first);
        assertTrue(phone.has(App.YOUTUBE));
        phone.open(App.YOUTUBE);
        assertEquals(App.STORE, finger.app(), "it isn't ready yet");
        finger.pause(600);
        finger.draw("store-getting");
        finger.pause(1500);
        finger.click(get, first);
        assertEquals(App.YOUTUBE, finger.app(), "the same button opens it now");
        finger.line();
        assertNotNull(layout().with(App.YOUTUBE));
        // Opening one that isn't there shows it in the store.
        phone.open(App.DISCORD);
        assertEquals(App.STORE, finger.app());
        finger.pause(300);
        finger.draw("store-one");
        finger.line();

        // Deleting takes the account along.
        phone.settings.linked(Site.TIKTOK, true);
        phone.home.install(App.TIKTOK);
        finger.pause(2000);
        assertEquals(0, layout().page(layout().with(App.TIKTOK)), "the first page with room");
        finger.drag(20, 115, 70, 115, 0);
        finger.pause(400);
        at = middle(App.TIKTOK);
        finger.drag(at[0], at[1], at[0], at[1], 650);
        minus(App.TIKTOK);
        finger.pause(200);
        finger.draw("delete");
        finger.click(Canvas.MIDDLE, 81 - 26 + 13 + 5);
        assertFalse(phone.has(App.TIKTOK));
        assertFalse(phone.settings.linked(Site.TIKTOK));
        phone.home.done();

        // The next time it's all still like that.
        String now = new com.google.gson.Gson().toJson(layout());
        assertEquals(now, new com.google.gson.Gson().toJson(phone(folder).home.layout()));

        // An older phone writes to everybody at once: that's nowhere anymore, neither in the phone nor in the chat.
        phone.notices.clear();
        assertTrue(phone.chats.heard(Text.translatable("commands.message.display.incoming", "Kai", "[oPhone] Everyone: who's up for the dragon?")));
        assertTrue(phone.chats.heard(Text.translatable("commands.message.display.outgoing", "Kai", "[oPhone] Everyone: me")), "what's sent from here isn't in the chat either");
        assertFalse(phone.chats.heard(Text.translatable("chat.type.text", "Kai", "hello all")), "the chat stays the chat");
        assertTrue(phone.chats.all().isEmpty());
        assertEquals(0, phone.unread(App.MESSAGES));
        assertTrue(phone.notices.all().isEmpty());
        assertFalse(phone.chats.heard(Text.translatable("commands.message.display.incoming", "Kai", "psst")));
        assertEquals(1, phone.unread(App.MESSAGES));
        Stage.leave();
        phone.web.close();
    }

    /** Whoever comes from a version without the App Store keeps what they've used. */
    @Test
    void before() throws Exception {
        Studio.open();
        Path folder = Files.createTempDirectory("ophone-before");
        Settings settings = new Settings(folder.resolve("ophone.json"));
        settings.linked(Site.YOUTUBE, true);
        settings.skip(Site.INSTAGRAM);
        Phone phone = phone(folder);
        assertTrue(phone.has(App.YOUTUBE) && phone.has(App.INSTAGRAM));
        assertFalse(phone.has(App.TIKTOK) || phone.has(App.DISCORD));
        phone.web.close();
    }
}
