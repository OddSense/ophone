package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Screen Time: what it counts, what it closes and when, and all of its pages by hand. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class ScreenTimeTest {
    /** A Wednesday. */
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 30, 14, 20);
    private static final int MINUTE = ScreenTime.MINUTE;

    private static void at(Phone phone, LocalDateTime time) {
        phone.screen.time = () -> time;
    }

    /** Two weeks of somebody who watches a lot of videos. */
    private static void fill(Phone phone) {
        ScreenTime screen = phone.screen;
        for (App app : new App[]{App.YOUTUBE, App.TIKTOK, App.SPOTIFY, App.BLOCKS}) phone.home.install(app);
        App[] apps = {App.YOUTUBE, App.MESSAGES, App.CUBIT, App.MAPS, App.SPOTIFY, App.BLOCKS, App.CAMERA, App.NOTES, App.WEATHER, App.TIKTOK};
        int[] much = {26, 17, 21, 6, 9, 13, 4, 2, 1, 11};
        for (int back = 13; back >= 0; back--) {
            LocalDate day = NOW.toLocalDate().minusDays(back);
            for (int hour = 8; hour < (back == 0 ? 15 : 23); hour++) {
                LocalDateTime time = day.atTime(hour, 5);
                at(phone, time);
                for (int i = 0; i < apps.length; i++) {
                    int some = (hour * 7 + back * 5 + i * 11) % 13;
                    if (some >= 4) continue;
                    if (some < 2) screen.picked();
                    screen.look(apps[i], much[i] * MINUTE * (some + 2) / 6);
                    if (i < 3) for (int j = 0; j <= some; j++) screen.heard(apps[i]);
                }
                screen.tick((20 + (hour * 11 + back * 3) % 41) * MINUTE, false);
            }
        }
        at(phone, NOW);
        phone.notices.clear();
        phone.notices.hide();
        screen.judge();
    }

    // ---------------------------------------------------------------- what it counts

    @Test
    void counts() throws Exception {
        Shots shots = new Shots("screentime-counts");
        Phone phone = shots.phone;
        ScreenTime screen = phone.screen;
        at(phone, NOW);
        LocalDate today = NOW.toLocalDate();

        // Only an app that's open on an unlocked phone that somebody can see, in a game that goes on.
        phone.open(App.NOTES);
        screen.tick(1000, true);
        screen.tick(1000, true);
        assertEquals(2000, screen.time(today, App.NOTES));
        assertEquals(2000, screen.total());
        screen.tick(1000, false);
        screen.tick(0, true);
        assertEquals(2000, screen.total());
        assertEquals(3000, screen.played(today));
        PictureTest.set(phone, Phone.class, "locked", true);
        screen.tick(1000, true);
        PictureTest.set(phone, Phone.class, "locked", false);
        phone.home();
        screen.tick(1000, true);
        assertEquals(2000, screen.total());
        PictureTest.set(phone, Phone.class, "where", Phone.Where.AWAY);
        screen.tick(1000, true);
        assertEquals(1, screen.pickups(today));
        PictureTest.set(phone, Phone.class, "where", Phone.Where.HAND);
        phone.open(App.MAPS);
        screen.tick(500, true);
        assertEquals(2, screen.pickups(today));
        assertEquals(500, screen.time(today, App.MAPS));
        assertEquals(List.of(App.MAPS, App.NOTES), screen.first(List.of(today)).stream().map(ScreenTime.Use::app).sorted().toList());

        // By the hour, and the next day starts with nothing.
        at(phone, NOW.plusHours(2));
        screen.look(App.MAPS, 30 * MINUTE);
        assertEquals(30 * MINUTE, screen.hours()[16]);
        assertEquals(2500, screen.hours()[14]);
        assertEquals(new ScreenTime.Use(App.MAPS, 30 * MINUTE + 500), screen.top(1).getFirst());
        at(phone, NOW.plusDays(1));
        assertEquals(0, screen.total());
        screen.look(App.MAPS, 10 * MINUTE);
        LocalDate week = Calendar.week(today);
        assertEquals((40 * MINUTE + 2500) / 2, screen.average(week));
        assertNull(screen.change(week));
        assertEquals(App.Group.UTILITIES, screen.groups(screen.week(week)).getFirst().group());

        // Who tells how often.
        phone.notices.post(App.MESSAGES, "a", "a", "a", () -> {
        });
        phone.notices.post(App.MESSAGES, "a", "a", "b", () -> {
        });
        assertEquals(new ScreenTime.Use(App.MESSAGES, 2), screen.notices(List.of(today.plusDays(1))).getFirst());

        // Half as much as in the week before.
        LocalDate next = week.plusWeeks(1);
        at(phone, next.atTime(9, 0));
        // Four days of that one count, as nobody was there before.
        screen.look(App.MAPS, (40 * MINUTE + 2500) / 8);
        assertEquals(-50, screen.change(next));

        // All of it is still there after the game was closed, but nothing that's very old.
        screen.save();
        Saver.finish();
        Path file = shots.folder.resolve("ophone").resolve("screentime.json");
        assertTrue(Files.isRegularFile(file));
        ScreenTime again = new ScreenTime(phone, file);
        again.time = screen.time;
        assertEquals(30 * MINUTE + 500, again.time(today, App.MAPS));
        assertEquals(2, again.pickups(today));
        again.time = () -> NOW.plusDays(60);
        again.look(App.MAPS, 1);
        assertEquals(0, again.time(today, App.MAPS));

        // Somebody who doesn't want it isn't watched.
        int before = screen.total();
        screen.on(false);
        screen.tick(1000, true);
        assertEquals(before, screen.total());
        assertEquals("1h 5m", ScreenTime.length(65 * MINUTE));
        assertEquals("2h", ScreenTime.length(120 * MINUTE));
        assertEquals("45m", ScreenTime.length(45 * MINUTE + 59_000));
        assertEquals("12s", ScreenTime.length(12_400));
        assertEquals("0m", ScreenTime.length(0));
        shots.close();
    }

    @Test
    void mends() throws Exception {
        Shots shots = new Shots("screentime-mends");
        Path file = shots.folder.resolve("broken.json");
        Files.writeString(file, """
            {"on":true,"days":{"yesterday":{},"2026-12-29":null,"2026-12-30":{"apps":{"maps":{"14":60000,"15":-5},"notes":null,"someday":{"3":7}},"game":null}},
            "limits":[null,{"apps":["SOMEDAY"],"minutes":5},{"apps":["NOTES",null],"groups":["GAMES","NOTHING"],"minutes":-3,"days":1023,"on":true}],
            "always":["MAPS","WHATEVER"],"from":-20,"to":99999,"ignored":{"maps":null},"code":"abc"}""");
        ScreenTime screen = new ScreenTime(shots.phone, file);
        screen.time = () -> NOW;
        assertEquals(MINUTE, screen.total());
        assertEquals(1, screen.limits().size());
        assertEquals(1, screen.limits().getFirst().minutes);
        assertEquals(ScreenTime.EVERY, screen.limits().getFirst().days);
        assertEquals(List.of(App.NOTES), screen.limits().getFirst().apps);
        assertEquals(List.of(App.Group.GAMES), screen.limits().getFirst().groups);
        assertFalse(screen.coded());
        assertTrue(screen.always(App.MAPS));
        assertEquals(0, screen.from());
        Files.writeString(file, "not even close");
        assertEquals(0, new ScreenTime(shots.phone, file).limits().size());
        shots.close();
    }

    // ---------------------------------------------------------------- what it closes

    private static ScreenTime.Limit limit(Phone phone, int minutes, App app, App.Group group) {
        ScreenTime.Limit limit = new ScreenTime.Limit();
        if (app != null) limit.apps.add(app);
        if (group != null) limit.groups.add(group);
        limit.minutes = minutes;
        phone.screen.set(limit);
        return limit;
    }

    @Test
    void closes() throws Exception {
        Shots shots = new Shots("screentime-closes");
        Phone phone = shots.phone;
        ScreenTime screen = phone.screen;
        at(phone, NOW);
        phone.open(App.NOTES);
        Page notes = phone.page();
        ScreenTime.Limit limit = limit(phone, 30, App.NOTES, null);
        screen.look(App.NOTES, 24 * MINUTE);
        screen.judge();
        assertEquals(0, phone.notices.count(App.SETTINGS));
        // It tells once that it's almost over.
        screen.look(App.NOTES, 2 * MINUTE);
        screen.judge();
        screen.judge();
        assertEquals(1, phone.notices.count(App.SETTINGS));
        assertEquals("Notes", phone.notices.all().getFirst().title());
        assertEquals("5 minutes left today", phone.notices.all().getFirst().text());
        assertInstanceOf(NotesPage.class, phone.page());
        screen.look(App.NOTES, 4 * MINUTE);
        screen.judge();
        assertInstanceOf(TimeUp.class, phone.page());
        assertEquals(App.NOTES, phone.page().app);
        assertTrue(screen.closed(App.NOTES));
        assertFalse(screen.closed(App.MAPS));
        // Looking at that page isn't using the app.
        screen.look(App.NOTES, MINUTE);
        assertEquals(0, screen.left(limit));

        // One more minute, once a day, with the same page as before.
        assertTrue(screen.spare(App.NOTES));
        screen.ignore(App.NOTES, ScreenTime.Way.MINUTE);
        assertEquals(notes, phone.page());
        assertFalse(screen.spare(App.NOTES));
        at(phone, NOW.plusSeconds(61));
        screen.judge();
        assertInstanceOf(TimeUp.class, phone.page());
        screen.ignore(App.NOTES, ScreenTime.Way.QUARTER);
        at(phone, NOW.plusMinutes(16));
        assertNull(screen.why(App.NOTES));
        at(phone, NOW.plusMinutes(17));
        assertNotNull(screen.why(App.NOTES));
        screen.ignore(App.NOTES, ScreenTime.Way.TODAY);
        at(phone, NOW.withHour(23).withMinute(59));
        assertNull(screen.why(App.NOTES));
        // Tomorrow it all starts again.
        at(phone, NOW.plusDays(1));
        screen.look(App.NOTES, 30 * MINUTE);
        assertNotNull(screen.why(App.NOTES));
        assertTrue(screen.spare(App.NOTES));

        // Only on its days.
        ScreenTime.Limit other = limit.copy();
        other.days = 1 << DayOfWeek.WEDNESDAY.ordinal();
        screen.set(other);
        assertEquals(1, screen.limits().size());
        assertNull(screen.why(App.NOTES));
        screen.remove(other);
        assertTrue(screen.limits().isEmpty());

        // Everything of a kind together, except what's always allowed.
        limit(phone, 20, null, App.Group.SOCIAL);
        screen.look(App.CUBIT, 15 * MINUTE);
        screen.look(App.MESSAGES, 15 * MINUTE);
        assertNull(screen.why(App.CUBIT));
        screen.look(App.FINDMY, 5 * MINUTE);
        assertNotNull(screen.why(App.CUBIT));
        assertNotNull(screen.why(App.CONTACTS));
        assertNull(screen.why(App.MESSAGES));
        assertNull(screen.why(App.CALLS));
        screen.always(App.MESSAGES, false);
        assertNotNull(screen.why(App.MESSAGES));
        // Nothing is ever in the way of a call.
        PictureTest.set(phone.calls, Calls.class, "state", Calls.State.TALKING);
        assertTrue(phone.calls.busy());
        assertNull(screen.why(App.MESSAGES));
        assertNotNull(screen.why(App.CUBIT));
        PictureTest.set(phone.calls, Calls.class, "state", Calls.State.NONE);
        for (App app : new App[]{App.CALLS, App.CLOCK, App.SETTINGS}) assertFalse(ScreenTime.limits(app));

        // What an app should do waits until it's open.
        limit(phone, 1, App.REMINDERS, null);
        screen.look(App.REMINDERS, MINUTE);
        phone.open(App.REMINDERS, "today");
        assertInstanceOf(TimeUp.class, phone.page());
        screen.ignore(App.REMINDERS, ScreenTime.Way.TODAY);
        assertInstanceOf(RemindersPage.class, phone.page());

        // Its songs stop with it.
        phone.music.speaker = new MusicTest.Quiet();
        phone.music.play(phone.music.songs(), 0);
        assertTrue(phone.music.playing());
        limit(phone, 1, App.JUKEBOX, null);
        assertTrue(phone.music.playing());
        screen.look(App.JUKEBOX, MINUTE);
        screen.judge();
        assertFalse(phone.music.playing());
        // Without Screen Time nothing is closed.
        screen.on(false);
        assertNull(screen.why(App.JUKEBOX));
        shots.close();
    }

    @Test
    void downtime() throws Exception {
        Shots shots = new Shots("screentime-downtime");
        Phone phone = shots.phone;
        ScreenTime screen = phone.screen;
        at(phone, NOW.withHour(21).withMinute(54));
        // From Wednesday evening until the morning, but only on Wednesdays.
        screen.schedule(true, 22 * 60, 7 * 60, 1 << DayOfWeek.WEDNESDAY.ordinal());
        assertNull(screen.down());
        assertEquals(0, phone.notices.count(App.SETTINGS));
        at(phone, NOW.withHour(21).withMinute(56));
        screen.judge();
        assertEquals("Starts in 5 minutes", phone.notices.all().getFirst().text());
        at(phone, NOW.withHour(22).withMinute(0));
        LocalDateTime morning = NOW.plusDays(1).withHour(7).withMinute(0);
        assertEquals(morning, screen.down());
        assertNotNull(screen.why(App.NOTES));
        assertNull(screen.why(App.NOTES).limit());
        for (App app : new App[]{App.MESSAGES, App.MAPS, App.CALLS, App.CLOCK, App.SETTINGS}) assertNull(screen.why(app), app.id);
        at(phone, morning.minusMinutes(1));
        assertEquals(morning, screen.down());
        at(phone, morning);
        assertNull(screen.down());
        at(phone, NOW.plusDays(1).withHour(23));
        assertNull(screen.down());

        // Going on until it's over, which isn't at midnight.
        at(phone, NOW.withHour(23));
        screen.ignore(App.NOTES, ScreenTime.Way.TODAY);
        at(phone, morning.minusMinutes(1));
        assertNull(screen.why(App.NOTES));
        assertNotNull(screen.why(App.CUBIT));
        // Off by hand until the next time, and on by hand until tomorrow.
        screen.down(false);
        assertNull(screen.down());
        at(phone, NOW.plusDays(7).withHour(23));
        assertNotNull(screen.down());
        screen.schedule(false, 22 * 60, 7 * 60, ScreenTime.EVERY);
        at(phone, NOW);
        screen.down(true);
        assertEquals(NOW.toLocalDate().plusDays(1).atStartOfDay(), screen.down());
        screen.down(false);
        assertNull(screen.down());

        // The game itself has no limit, however long somebody plays.
        phone.notices.clear();
        screen.tick(9 * 60 * MINUTE, false);
        screen.judge();
        assertEquals(0, phone.notices.count(App.SETTINGS));
        assertNull(screen.why(App.NOTES));
        shots.close();
    }

    @Test
    void passcode() throws Exception {
        Shots shots = new Shots("screentime-code");
        Phone phone = shots.phone;
        ScreenTime screen = phone.screen;
        at(phone, NOW);
        assertTrue(screen.opens("anything"));
        screen.code("0420");
        assertTrue(screen.coded());
        assertFalse(screen.opens("0421"));
        assertTrue(screen.opens("0420"));
        Saver.finish();
        String file = Files.readString(shots.folder.resolve("ophone").resolve("screentime.json"));
        assertFalse(file.contains("0420"));
        // Whoever has forgotten it waits a day, and that ends as soon as somebody knows it again.
        screen.forget();
        at(phone, NOW.plusHours(23));
        screen.judge();
        assertTrue(screen.coded() && screen.forgotten());
        assertTrue(screen.opens("0420"));
        assertFalse(screen.forgotten());
        screen.forget();
        at(phone, NOW.plusHours(48));
        screen.judge();
        assertFalse(screen.coded());
        assertEquals("Passcode turned off", phone.notices.all().getFirst().text());
        shots.close();
    }

    // ---------------------------------------------------------------- by hand

    @Test
    void dark() throws Exception {
        look("screentime", true);
    }

    @Test
    void light() throws Exception {
        look("screentime-light", false);
    }

    /** Where the first card of a page in the settings starts. */
    private static final float FIRST = Canvas.LIST + 3, CHART = 23 + 33 + 3.6F;

    private static void look(String name, boolean dark) throws Exception {
        Shots shots = new Shots(name);
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        ScreenTime screen = phone.screen;
        phone.dark(dark);
        fill(phone);
        phone.open(App.SETTINGS, "screentime");
        finger.pause(700);
        shots.take("screen time");
        shots.large("main");
        finger.wheel(Canvas.MIDDLE, 110, -8);
        finger.pause(300);
        shots.take("further down");
        finger.wheel(Canvas.MIDDLE, 110, 20);

        // Everything that was used, by the week and by the day.
        finger.click(Canvas.MIDDLE, FIRST + CHART + Rows.ROW / 2);
        finger.pause(600);
        shots.take("activity");
        shots.large("activity");
        finger.wheel(Canvas.MIDDLE, 110, -5);
        finger.pause(300);
        shots.take("most used");
        finger.wheel(Canvas.MIDDLE, 110, -7);
        finger.pause(300);
        shots.take("minecraft");
        finger.wheel(Canvas.MIDDLE, 110, -30);
        finger.pause(300);
        shots.take("pickups");
        finger.wheel(Canvas.MIDDLE, 110, 60);
        finger.click(Canvas.RIGHT - 18, FIRST + 4);
        finger.pause(300);
        shots.take("a day");
        shots.large("day");
        finger.click(Rows.LEFT + 4, FIRST + 14.5F);
        finger.pause(300);
        shots.take("yesterday");

        // One app, and a limit for it.
        finger.wheel(Canvas.MIDDLE, 110, -6);
        finger.pause(300);
        phone.back();
        finger.pause(500);
        finger.wheel(Canvas.MIDDLE, 110, -6);
        finger.pause(300);
        shots.take("rows");
        phone.open(App.SETTINGS, "screentime");
        finger.pause(300);
        float rows = FIRST + CHART + Rows.ROW + 5;
        finger.click(Canvas.MIDDLE, rows + Rows.ROW * 1.5F);
        finger.pause(600);
        shots.take("no limits");
        finger.click(Canvas.MIDDLE, FIRST + Rows.ROW / 2);
        finger.pause(600);
        finger.click(Rows.LEFT + 6, FIRST + Rows.ROW / 2);
        finger.pause(200);
        finger.click(Rows.RIGHT - 6, FIRST + 1.5F * Rows.ROW + 3);
        finger.pause(300);
        shots.take("choose apps");
        finger.click(Rows.LEFT + 6, FIRST + 2.5F * Rows.ROW + 3);
        finger.pause(200);
        shots.large("choose");
        finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6F);
        finger.pause(600);
        float wheel = FIRST + Rows.ROW + 5 + 1.5F + Wheels.HIGH / 2;
        finger.wheel(Rows.LEFT + 16, wheel, -1);
        finger.pause(600);
        shots.take("limit");
        shots.large("limit");
        finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6F);
        finger.pause(600);
        shots.take("limits");
        assertEquals(1, screen.limits().size());
        assertEquals(120, screen.limits().getFirst().minutes);
        assertEquals(List.of(App.Group.SOCIAL), screen.limits().getFirst().groups);
        assertEquals(1, screen.limits().getFirst().apps.size());

        // Downtime, and what's open then.
        phone.back();
        finger.pause(500);
        finger.click(Canvas.MIDDLE, rows + Rows.ROW / 2);
        finger.pause(600);
        float second = FIRST + Rows.ROW + 5 - 4 + 3 + 1.6F;
        for (int i = 0; i < 2; i++) second += 3.7F;
        finger.click(Rows.RIGHT - 8, second + Rows.ROW / 2);
        finger.pause(300);
        assertTrue(screen.scheduled());
        finger.click(Rows.RIGHT - 10, second + Rows.ROW * 1.5F);
        finger.pause(600);
        shots.take("downtime");
        shots.large("downtime");
        phone.back();
        finger.pause(500);
        finger.click(Canvas.MIDDLE, rows + Rows.ROW * 2.5F);
        finger.pause(600);
        shots.take("always allowed");
        phone.back();
        finger.pause(500);

        // The passcode: twice when it's new, and shaking when it's wrong.
        finger.wheel(Canvas.MIDDLE, 110, -20);
        finger.pause(300);
        shots.take("at the end");
        PictureTest.set(phone.page(), SettingsPage.class, "ask", null);
        float lock = Canvas.BOTTOM - 8 - 5 - Rows.ROW - 5 - Rows.ROW / 2;
        finger.click(Canvas.MIDDLE, lock);
        finger.pause(500);
        shots.take("new passcode");
        finger.type("04");
        finger.pause(200);
        shots.take("two of four");
        shots.large("passcode");
        finger.type("20");
        finger.pause(200);
        for (int i = 0; i < 4; i++) finger.click(Canvas.MIDDLE, 104);
        finger.pause(100);
        shots.take("another one");
        assertFalse(screen.coded());
        finger.type("0420");
        assertTrue(screen.coded());
        finger.pause(500);
        shots.take("locked");
        phone.open(App.SETTINGS, "screentime");

        // The page over an app, and the home screen.
        screen.limits().getFirst().minutes = 30;
        screen.judge();
        phone.open(App.CUBIT);
        finger.pause(700);
        assertInstanceOf(TimeUp.class, phone.page());
        shots.take("time limit");
        shots.large("time-limit");
        finger.click(Canvas.MIDDLE, Canvas.END - 8);
        finger.pause(500);
        shots.take("ignore");
        shots.large("ignore");
        finger.click(Canvas.MIDDLE, Canvas.END - 15 - 1.5F - 5);
        finger.pause(500);
        shots.take("passcode to ignore");
        finger.type("1111");
        finger.pause(500);
        assertInstanceOf(TimeUp.class, phone.page());
        finger.type("0420");
        finger.pause(500);
        assertInstanceOf(CubitPage.class, phone.page());
        screen.down(true);
        finger.pause(300);
        shots.take("downtime page");
        finger.click(Canvas.MIDDLE, Canvas.END - 21);
        finger.pause(900);
        assertNull(phone.page());
        shots.take("home screen");
        shots.large("home");
        shots.close();
    }

    /** Next to each other on the phone that opens, and on the widest one. */
    @Test
    void wide() throws Exception {
        Shots shots = new Shots("screentime-wide");
        shots.across = 2;
        shots.wide = 800;
        Phone phone = shots.phone;
        fill(phone);
        phone.become(Handset.DUO);
        phone.look().opened = true;
        shots.finger.pause(600);
        phone.open(App.SETTINGS, "screentime");
        shots.finger.pause(700);
        shots.take("wide");
        phone.screen.look(App.NOTES, 5 * MINUTE);
        limit(phone, 5, App.NOTES, null);
        phone.open(App.NOTES);
        shots.finger.pause(700);
        shots.take("time limit");
        // The one next to the app that's used has limits too.
        phone.open(App.CALCULATOR);
        PictureTest.set(phone.split, Split.class, "other", phone.beside(App.WEATHER));
        shots.finger.pause(700);
        assertInstanceOf(WeatherPage.class, phone.split.other());
        phone.screen.look(App.WEATHER, 60 * MINUTE);
        limit(phone, 5, App.WEATHER, null);
        assertInstanceOf(TimeUp.class, phone.split.other());
        assertInstanceOf(CalculatorPage.class, phone.page());
        shots.finger.pause(300);
        shots.take("next to another one");
        phone.screen.ignore(App.WEATHER, ScreenTime.Way.TODAY);
        assertInstanceOf(WeatherPage.class, phone.split.other());
        shots.close();
    }
}
