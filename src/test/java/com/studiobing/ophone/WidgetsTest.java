package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.LocalDateTime;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every widget in every size on the home screen, what happens when one is pressed, and the list where they're chosen. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class WidgetsTest {
    private static void event(Phone phone, String name, LocalDateTime from, int minutes, int color, boolean all) {
        Calendar.Event event = new Calendar.Event();
        event.title = name;
        event.from = Calendar.minutes(from);
        event.to = event.from + minutes;
        event.color = color;
        event.all = all;
        phone.calendar.set(event);
    }

    /** Somebody who has used the phone for a while. */
    static void live(Phone phone) {
        LocalDateTime now = LocalDateTime.now(), noon = now.toLocalDate().atTime(12, 0);
        event(phone, "Raid practice", now.plusMinutes(now.getHour() == 23 ? 5 : 45), 45, 3, false);
        event(phone, "Build day", noon.toLocalDate().atStartOfDay(), 0, 1, true);
        event(phone, "Trade with Kai", noon.plusDays(1), 60, 4, false);
        event(phone, "End fight", noon.plusDays(1).plusHours(4), 90, 0, false);
        event(phone, "Movie night", noon.plusDays(3).plusHours(7), 120, 5, false);
        event(phone, "Server reset", noon.plusDays(6), 60, 6, false);
        for (String name : new String[]{"Kai", "Noor", "Zuri", "Rosie"}) {
            phone.contacts.add(null, name).favorite = name.equals("Noor");
        }
        for (App app : new App[]{App.SPOTIFY, App.APPLEMUSIC, App.YTMUSIC, App.YOUTUBE, App.CHATGPT, App.CLAUDE}) phone.home.layout().install(app);
        var player = MinecraftClient.getInstance().player;
        player.equipStack(EquipmentSlot.MAINHAND, worn(new ItemStack(Items.DIAMOND_PICKAXE), 0.35F));
        player.equipStack(EquipmentSlot.CHEST, worn(new ItemStack(Items.ELYTRA), 0.87F));
        player.equipStack(EquipmentSlot.FEET, worn(new ItemStack(Items.NETHERITE_BOOTS), 0.1F));
        phone.look().charge = 82;
        try {
            tools(phone);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /** What the newer apps know about. */
    private static void tools(Phone phone) throws Exception {
        LocalDateTime day = LocalDateTime.now().toLocalDate().atStartOfDay();
        remind(phone, "Water the farm", day, 0);
        remind(phone, "Trade with the librarian", day.plusHours(18), 0);
        remind(phone, "Collect the iron", day.plusHours(23).plusMinutes(59), 0);
        remind(phone, "Feed the wolves", day.plusHours(23).plusMinutes(59), 0);
        remind(phone, "Bring blocks for a bridge to the End", day, 0);
        int minute = 60_000;
        App[] used = {App.YOUTUBE, App.CUBIT, App.MESSAGES, App.MAPS, App.CLOCK, App.PHOTOS, App.WEATHER};
        for (int i = 0; i < used.length; i++) phone.screen.look(used[i], (21 - i * 3) * minute);
        Path world = Files.createTempDirectory("ophone-widgets").resolve("world");
        Files.createDirectories(world);
        phone.findmy.enter(world);
        String map = Atlas.name(MinecraftClient.getInstance().world);
        var me = MinecraftClient.getInstance().player;
        List<FindMy.Friend> friends = kept(phone.findmy, "friends");
        String[] names = {"Kai", "Noor", "Zuri"};
        for (int i = 0; i < names.length; i++) {
            FindMy.Friend one = new FindMy.Friend();
            one.uuid = UUID.nameUUIDFromBytes(names[i].getBytes());
            one.name = names[i];
            one.theirs = true;
            one.on = "world";
            one.world = i == 2 ? "minecraft:the_nether" : map;
            one.x = me.getX() + 14 + i * 40;
            one.y = me.getY();
            one.z = me.getZ() - 9;
            one.seen = System.currentTimeMillis();
            friends.add(one);
        }
        List<Pets.Pet> pets = kept(phone.findmy.pets, "pets");
        String[][] all = {{"wolf", "Biscuit", "wolf/wolf_tame"}, {"cat", "Moon", "cat/all_black"}, {"parrot", "Pepper", "parrot/parrot_green"}};
        for (int i = 0; i < all.length; i++) {
            Pets.Pet one = new Pets.Pet();
            one.uuid = UUID.nameUUIDFromBytes(all[i][1].getBytes());
            one.kind = "minecraft:" + all[i][0];
            one.called = all[i][1];
            one.face = "minecraft:textures/entity/" + all[i][2] + ".png";
            one.world = map;
            one.x = me.getX() - 12 - i * 9;
            one.y = me.getY();
            one.z = me.getZ() + 6;
            one.seen = System.currentTimeMillis();
            pets.add(one);
        }
        var ops = TestWorld.registries.getOps(net.minecraft.nbt.NbtOps.INSTANCE);
        for (int i = 0; i < 2; i++) {
            Trades.Receipt one = new Trades.Receipt();
            one.with = names[i];
            one.time = System.currentTimeMillis() - i * 5_000_000L;
            one.gave = Parcel.pack(List.of(new ItemStack(Items.EMERALD, 12)), ops);
            one.got = Parcel.pack(i == 0 ? List.of(new ItemStack(Items.TRIDENT), new ItemStack(Items.GOLDEN_APPLE, 6), new ItemStack(Items.ENDER_PEARL, 16)) : List.of(new ItemStack(Items.NETHERITE_INGOT, 2)), ops);
            phone.trades.past().add(one);
        }
        phone.shazam.enter(world);
        String[][] heard = {{"Creeper", "Hissing"}, {"Pigstep", ""}, {"Villager", "Trading"}};
        for (String[] text : heard) {
            Shazam.Found one = new Shazam.Found();
            one.name = text[0];
            one.doing = text[1];
            if (text[1].isEmpty()) one.artist = "Lena Raine";
            one.time = System.currentTimeMillis();
            phone.shazam.all().add(one);
        }
    }

    private static void remind(Phone phone, String title, LocalDateTime when, int pile) {
        Reminders.Reminder one = new Reminders.Reminder();
        one.title = title;
        one.pile = phone.reminders.piles().get(pile).id;
        one.due = Calendar.minutes(when);
        one.timed = when.getHour() > 0;
        phone.reminders.set(one);
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> kept(Object in, String list) throws Exception {
        var saved = in.getClass().getDeclaredField("saved");
        saved.setAccessible(true);
        var all = saved.get(in).getClass().getDeclaredField(list);
        all.setAccessible(true);
        return (List<T>) all.get(saved.get(in));
    }

    private static ItemStack worn(ItemStack item, float much) {
        item.setDamage(Math.round(item.getMaxDamage() * much));
        return item;
    }

    private static void only(Phone phone, Layout.Item... items) {
        Layout layout = phone.home.layout();
        layout.pages.clear();
        layout.pages.add(new ArrayList<>(List.of(items)));
        phone.home.fitted();
    }

    /** All of them, light and dark, on every width there is. */
    @Test
    void looks() throws Exception {
        Shots shots = new Shots("widgets");
        shots.wide = 330;
        shots.across = 6;
        Phone phone = shots.phone;
        live(phone);
        phone.photos.refresh();
        shots.finger.pause(600);
        assertFalse(phone.photos.pictures().isEmpty(), "photos in " + shots.folder);
        Layout.Widget[] all = Layout.Widget.values();
        List<Layout.Item> small = new ArrayList<>(), medium = new ArrayList<>(), large = new ArrayList<>();
        for (Layout.Widget one : all) for (Layout.Size size : one.sizes) (size == Layout.Size.SMALL ? small : size == Layout.Size.MEDIUM ? medium : large).add(Layout.Item.of(one, size));
        for (boolean dark : new boolean[]{false, true}) {
            phone.dark(dark);
            for (int i = 0; i < small.size(); i += 6) {
                List<Layout.Item> page = small.subList(i, Math.min(i + 6, small.size()));
                for (int j = 0; j < page.size(); j++) page.get(j).at(j % 2 * 2, j / 2 * 2);
                only(phone, page.toArray(Layout.Item[]::new));
                shots.finger.pause(400);
                shots.take(dark ? "dark" : "light");
            }
            for (int i = 0; i < medium.size(); i += 3) {
                List<Layout.Item> page = medium.subList(i, Math.min(i + 3, medium.size()));
                for (int j = 0; j < page.size(); j++) page.get(j).at(0, j * 2);
                only(phone, page.toArray(Layout.Item[]::new));
                shots.finger.pause(400);
                shots.take(dark ? "dark" : "light");
            }
            for (Layout.Item one : large) {
                only(phone, one.at(0, 0));
                shots.finger.pause(400);
                shots.take(one.widget + "");
            }
            shots.save();
        }
        shots.close();
    }

    /** The small ones below the clock of the lock screen. */
    @Test
    void lock() throws Exception {
        Shots shots = new Shots("widgets-lock");
        shots.wide = 330;
        shots.across = 5;
        Phone phone = shots.phone;
        live(phone);
        Clock.Alarm alarm = new Clock.Alarm();
        alarm.minute = 6 * 60 + 45;
        shots.finger.lock();
        List<LockWidget> next = new ArrayList<>(), all = List.of(LockWidget.values());
        for (int i = 0; i < all.size(); i++) {
            next.add(all.get(i));
            if (i + 1 < all.size() && all.get(i + 1).fits(next)) continue;
            if (next.contains(LockWidget.ALARM)) phone.clock.set(alarm, System.currentTimeMillis());
            phone.look().widgets = new ArrayList<>(next);
            shots.finger.pause(200);
            shots.take("lock " + i);
            next.clear();
        }
        // A wide one between two small ones, and nothing more fits.
        phone.look().widgets = new ArrayList<>(List.of(LockWidget.HEARTS, LockWidget.FORECAST, LockWidget.TO_DO));
        shots.finger.pause(200);
        shots.take("both");
        shots.large("both");
        assertFalse(LockWidget.FOOD.fits(phone.look().widgets));
        assertEquals(List.of(LockWidget.HEARTS, LockWidget.FORECAST, LockWidget.FOOD), LockWidget.fitting(java.util.Arrays.asList(LockWidget.HEARTS, null, LockWidget.FORECAST, LockWidget.CHARGE, LockWidget.HEARTS, LockWidget.FOOD, LockWidget.MOON)));
        phone.front.edit();
        shots.finger.pause(300);
        shots.finger.click(Canvas.MIDDLE, 51);
        shots.finger.pause(500);
        shots.take("choosing");
        // Those that aren't in sight yet.
        shots.finger.wheel(Canvas.MIDDLE, 120, -4);
        shots.finger.pause(300);
        shots.take("further down");
        shots.finger.wheel(Canvas.MIDDLE, 120, -30);
        shots.finger.pause(300);
        shots.take("the wide ones");
        // Without one of those at the top there's room for another wide one.
        phone.look().widgets = new ArrayList<>(List.of(LockWidget.FORECAST));
        shots.finger.pause(200);
        shots.finger.click(Canvas.MIDDLE + 15, 146);
        shots.finger.pause(300);
        assertEquals(2, phone.look().widgets.size());
        shots.take("two of them");
        shots.save();
        shots.close();
    }

    @Test
    void nothing() throws Exception {
        Shots shots = new Shots("widgets-empty");
        shots.wide = 330;
        shots.across = 6;
        Phone phone = shots.phone;
        phone.dark(false);
        for (Contacts.Contact one : List.copyOf(phone.contacts.all())) phone.contacts.remove(one);
        var player = MinecraftClient.getInstance().player;
        for (EquipmentSlot slot : EquipmentSlot.values()) player.equipStack(slot, ItemStack.EMPTY);
        only(phone, Layout.Item.of(Layout.Widget.UP_NEXT, false).at(0, 0), Layout.Item.of(Layout.Widget.CONTACT, false).at(2, 0), Layout.Item.of(Layout.Widget.CONTACTS, true).at(0, 2),
            Layout.Item.of(Layout.Widget.BATTERIES, true).at(0, 4));
        shots.finger.pause(300);
        shots.take("With nothing");
        shots.close();
    }

    /** A widget opens what's under the finger, and holding it moves it as before. */
    @Test
    void presses() throws Exception {
        Shots shots = new Shots("widgets-press");
        shots.wide = 330;
        shots.across = 6;
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        live(phone);
        only(phone, Layout.Item.of(Layout.Widget.CONTACTS, true).at(0, 0), Layout.Item.of(Layout.Widget.BATTERIES, false).at(0, 2), Layout.Item.of(Layout.Widget.UP_NEXT, false).at(2, 2),
            Layout.Item.of(Layout.Widget.SUGGESTIONS, true).at(0, 4));
        phone.recents().clear();
        finger.pause(400);
        shots.take("Before");
        float step = Home.STEP;
        // The second face.
        finger.click(Home.LEFT + step * 1.1F + 2, Home.FIRST + 9);
        finger.pause(450);
        assertEquals(App.CONTACTS, finger.app());
        shots.take("One of the faces");
        phone.home();
        finger.pause(500);
        finger.click(Home.LEFT + 8, Home.FIRST + 2 * Home.ROW + 9);
        finger.pause(450);
        assertEquals(App.SETTINGS, finger.app());
        shots.take("Batteries");
        phone.home();
        finger.pause(500);
        // The event at the bottom of the small one.
        finger.click(Home.LEFT + 2 * step + 9, Home.FIRST + 2 * Home.ROW + 24);
        finger.pause(450);
        assertEquals(App.CALENDAR, finger.app());
        shots.take("An event");
        phone.home();
        finger.pause(500);
        phone.recents().clear();
        finger.pause(60);
        finger.click(Home.LEFT + 1.5F + (3 * step + Home.ICON - 4) / 4 * 0.5F, Home.FIRST + 4 * Home.ROW + 6);
        finger.pause(60);
        shots.take("Out of its icon");
        finger.pause(450);
        assertEquals(App.CAMERA, finger.app());
        phone.home();
        finger.pause(500);
        // Held for a moment, it comes along instead.
        finger.drag(Home.LEFT + 8, Home.FIRST + 2 * Home.ROW + 9, Home.LEFT + 8, Home.FIRST + 2 * Home.ROW + 9, 650);
        assertTrue(phone.home.editing());
        assertNull(finger.app());
        shots.close();
    }

    @Test
    void gallery() throws Exception {
        Shots shots = new Shots("widgets-gallery");
        shots.wide = 330;
        shots.across = 6;
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        live(phone);
        phone.dark(true);
        only(phone, Layout.Item.of(App.NOTES).at(0, 0));
        phone.photos.refresh();
        finger.pause(300);
        // Holding an empty place, then the button at the top.
        finger.drag(Canvas.MIDDLE, 110, Canvas.MIDDLE, 110, 650);
        assertTrue(phone.home.editing());
        finger.pause(200);
        finger.click(Canvas.X + 11, Canvas.Y + 7);
        finger.pause(300);
        shots.take("Edit");
        finger.click(Canvas.X + 24, Canvas.Y + 19);
        finger.pause(700);
        shots.take("Gallery");
        shots.large("gallery");
        finger.scroll(Canvas.MIDDLE, 100, -8);
        finger.pause(300);
        shots.take("Further down");
        finger.scroll(Canvas.MIDDLE, 100, 20);
        finger.pause(300);
        finger.click(Canvas.MIDDLE, Home.SHEET + 7);
        assertTrue(phone.home.typing());
        finger.type("clo");
        finger.pause(200);
        shots.take("Looking for the clock");
        finger.click(Canvas.MIDDLE, Home.SHEET + 13 + 8);
        finger.pause(120);
        shots.take("On its way");
        finger.pause(500);
        assertFalse(phone.home.typing());
        shots.take("Clock");
        // The next one is to the right.
        finger.drag(Canvas.MIDDLE + 20, 90, Canvas.MIDDLE - 20, 90, 0);
        finger.pause(500);
        shots.take("World Clock");
        finger.drag(Canvas.MIDDLE + 20, 90, Canvas.MIDDLE - 20, 90, 0);
        finger.pause(500);
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 11);
        finger.pause(800);
        Layout.Item added = phone.home.layout().all().stream().filter(one -> one.widget != null).findFirst().orElse(null);
        assertNotNull(added, "nothing was added");
        assertEquals(Layout.Widget.CITIES, added.widget);
        assertEquals(Layout.Size.MEDIUM, added.size());
        shots.take("Added");
        // One step back at a time.
        finger.click(Canvas.X + 11, Canvas.Y + 7);
        finger.pause(300);
        finger.click(Canvas.X + 24, Canvas.Y + 19);
        finger.pause(700);
        finger.click(Canvas.MIDDLE - 16, Home.SHEET + 25);
        finger.pause(500);
        shots.take("Weather");
        finger.wheel(Canvas.MIDDLE, 90, -1);
        finger.pause(500);
        finger.wheel(Canvas.MIDDLE, 90, -1);
        finger.pause(500);
        shots.take("Large");
        assertTrue(phone.home.back());
        finger.pause(500);
        shots.take("Back in the list");
        assertTrue(phone.home.back());
        finger.pause(500);
        shots.take("Closed");
        shots.close();
    }

    /** The other phones are wider, where everything's larger. */
    @Test
    void wide() throws Exception {
        Shots shots = new Shots("widgets-wide");
        shots.across = 4;
        Phone phone = shots.phone;
        live(phone);
        int before = 0;
        for (Handset one : Handset.values()) {
            phone.become(one);
            phone.home();
            shots.finger.pause(400);
            if (Canvas.WIDTH == before) continue;
            before = Canvas.WIDTH;
            only(phone, Layout.Item.of(Layout.Widget.UP_NEXT, false).at(0, 0), Layout.Item.of(Layout.Widget.MONTH, false).at(2, 0), Layout.Item.of(Layout.Widget.CITIES, true).at(0, 2),
                Layout.Item.of(Layout.Widget.JUKEBOX, true).at(0, 4));
            shots.finger.pause(400);
            shots.take(one + "");
        }
        shots.close();
    }
}
