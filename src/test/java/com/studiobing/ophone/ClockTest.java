package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Clock app by hand, and everything that goes on without anybody looking at it. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class ClockTest {
    private static final float TAB = Canvas.BOTTOM - 11;

    private static float tab(int which) {
        return Canvas.X + 4.3F + (which + 0.5F) * (Canvas.WIDTH - 8.6F) / 4;
    }

    private static long at(LocalDateTime time) {
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static LocalDateTime time(long at) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault());
    }

    @Test
    void byHand() throws Exception {
        Shots shots = new Shots("clock");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Clock clock = phone.clock;
        finger.icon(App.CLOCK);
        assertEquals(App.CLOCK, finger.app());
        finger.pause(400);
        shots.take("World Clock");
        shots.large("world");

        // Another city, by looking for it.
        finger.click(Canvas.RIGHT - 8, Pieces.LINE);
        finger.pause(500);
        shots.take("add a city");
        finger.click(Canvas.MIDDLE, Tray.LIST + 4);
        assertTrue(phone.page().typing());
        finger.type("los");
        finger.pause(200);
        shots.take("looking for one");
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.pause(500);
        assertEquals(List.of(Clock.WORLD, "New York", "London", "Tokyo", "Los Angeles"), clock.cities());

        // Pushed away.
        finger.pull(60, Head.LIST + 21 * 2.5F, 42, Head.LIST + 21 * 2.5F);
        shots.take("pushed aside");
        finger.release(42, Head.LIST + 21 * 2.5F);
        finger.click(Canvas.RIGHT - 9, Head.LIST + 21 * 2.5F);
        assertFalse(clock.cities().contains("London"));
        // Another order.
        finger.click(Canvas.X + 8, Pieces.LINE);
        finger.pause(400);
        shots.take("edit");
        finger.drag(Canvas.RIGHT - 7, Head.LIST + 21 * 1.5F, Canvas.RIGHT - 7, Head.LIST + 21 * 2.6F, 0);
        assertEquals(List.of(Clock.WORLD, "Tokyo", "New York", "Los Angeles"), clock.cities());
        finger.click(Canvas.X + 8, Pieces.LINE);

        // An alarm.
        finger.click(tab(1), TAB);
        shots.take("no alarms");
        finger.click(Canvas.RIGHT - 8, Pieces.LINE);
        finger.pause(500);
        shots.take("new alarm");
        shots.large("new-alarm");
        float wheel = Tray.LIST + 12 + Wheels.HIGH / 2;
        finger.drag(20, wheel, 20, wheel + 20, 200);
        finger.pause(300);
        finger.click(Canvas.MIDDLE, wheel + Wheels.HIGH / 2 + 2 + Rows.ROW / 2);
        finger.pause(400);
        shots.take("repeat");
        for (int i = 1; i < 6; i++) finger.click(Canvas.MIDDLE, Tray.LIST + 1 + Rows.ROW * (i + 0.5F));
        finger.click(Canvas.X + 9, Tray.LINE);
        finger.pause(400);
        finger.click(Canvas.MIDDLE, wheel + Wheels.HIGH / 2 + 2 + Rows.ROW * 1.5F);
        finger.type("Feed the axolotls");
        shots.take("weekdays, with a name");
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.click(Canvas.RIGHT - 9, Tray.LINE);
        finger.pause(500);
        assertEquals(1, clock.alarms().size());
        Clock.Alarm alarm = clock.alarms().getFirst();
        assertEquals("Feed the axolotls", alarm.label);
        assertEquals(Calendar.FIRST.getValue() == 7 ? Clock.WEEKDAYS : alarm.days, alarm.days);
        assertTrue(alarm.next > System.currentTimeMillis());
        // One for the world.
        finger.click(Canvas.RIGHT - 8, Pieces.LINE);
        finger.pause(500);
        finger.click(Canvas.MIDDLE + 16, Tray.LIST + 5);
        finger.pause(700);
        shots.take("sunrise in Minecraft");
        finger.click(Canvas.RIGHT - 9, Tray.LINE);
        finger.pause(500);
        assertEquals(5 * 60 + 12, clock.alarms().getLast().minute);
        assertTrue(clock.alarms().getLast().world);
        shots.take("two alarms");

        // The stopwatch, set back by hand so it shows something.
        finger.click(tab(2), TAB);
        finger.pause(300);
        finger.click(Canvas.RIGHT - 16, 88);
        assertTrue(clock.runs());
        finger.pause(300);
        finger.click(Canvas.X + 16, 88);
        finger.pause(600);
        finger.click(Canvas.X + 16, 88);
        finger.pause(200);
        finger.click(Canvas.X + 16, 88);
        assertEquals(3, clock.laps().size());
        shots.take("stopwatch");
        finger.drag(60, 55, 12, 55, 0);
        finger.pause(500);
        shots.take("with hands");
        shots.large("hands");

        // A timer from the wheels, which start with 5 minutes or so.
        finger.click(tab(3), TAB);
        finger.pause(400);
        shots.take("timers");
        shots.large("timers");
        finger.click(Canvas.RIGHT - 16, Head.LIST + Wheels.HIGH + 14);
        assertEquals(1, clock.timers().size());
        clock.start(25 * Clock.MINUTE, "Smelting", 2, System.currentTimeMillis() - 11 * Clock.MINUTE);
        finger.pause(400);
        shots.take("two timers");
        finger.click(Canvas.RIGHT - 8, Pieces.LINE);
        finger.pause(500);
        shots.take("another one");
        finger.rightClick();
        finger.pause(500);

        // On the home screen the island shows them.
        finger.line();
        finger.pause(600);
        assertNull(finger.app());
        shots.take("island");
        finger.pull(Canvas.MIDDLE - 5, 9, Canvas.MIDDLE - 5, 9.1);
        finger.pause(500);
        finger.release(Canvas.MIDDLE - 5, 9);
        assertTrue(phone.island.isOpen());
        finger.pause(300);
        shots.take("open island");
        shots.large("island");
        shots.close();
    }

    @Test
    void light() throws Exception {
        Shots shots = new Shots("clock-light");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Clock clock = phone.clock;
        phone.dark(false);
        long now = System.currentTimeMillis();
        clock.start(5 * Clock.MINUTE, "", 0, now);
        clock.timers().clear();
        Clock.Alarm alarm = new Clock.Alarm();
        alarm.minute = 6 * 60 + 45;
        alarm.days = Clock.EVERY;
        clock.set(alarm, now);
        finger.icon(App.CLOCK);
        finger.pause(500);
        shots.take("World Clock");
        finger.click(tab(1), TAB);
        finger.pause(300);
        shots.take("alarms");
        finger.click(Canvas.MIDDLE - 10, Head.LIST + 8);
        finger.pause(500);
        shots.take("edit alarm");
        finger.drag(Canvas.MIDDLE, Tray.LINE, Canvas.MIDDLE, 120, 0);
        finger.pause(400);
        finger.click(tab(2), TAB);
        finger.pause(300);
        shots.take("stopwatch");
        finger.click(tab(3), TAB);
        finger.pause(300);
        shots.take("timers");

        // Something rings while the phone's in use, then while it's locked.
        clock.start(Clock.SECOND, "", 1, now - Clock.SECOND);
        clock.tick(now, 0);
        assertTrue(clock.rings());
        finger.pause(600);
        shots.take("a timer ends");
        assertTrue(phone.island.isOpen());
        clock.stop();
        finger.lock();
        clock.start(Clock.SECOND, "Smelting", 1, now - Clock.SECOND);
        clock.tick(now, 0);
        finger.pause(500);
        shots.take("on the lock screen");
        clock.stop();
        Clock.Alarm wake = new Clock.Alarm();
        LocalDateTime minute = LocalDateTime.now().plusMinutes(1);
        wake.minute = minute.getHour() * 60 + minute.getMinute();
        clock.set(wake, now);
        clock.tick(wake.next, 0);
        assertTrue(clock.rings());
        assertFalse(wake.on);
        finger.pause(300);
        shots.take("an alarm");
        shots.large("alarm");
        // Snooze is the upper one.
        finger.click(Canvas.MIDDLE, Canvas.END - 9 - 17 - 4 - 8);
        assertFalse(clock.rings());
        assertTrue(wake.snoozed > now + 8 * Clock.MINUTE);
        shots.take("snoozed");

        shots.close();
    }

    /** What happens over time, without a finger. */
    @Test
    void goesOn() throws Exception {
        Path folder = Files.createTempDirectory("ophone-clock"), file = folder.resolve("clock.json");
        Shots shots = new Shots("clock-goes-on");
        Phone phone = shots.phone;
        Clock clock = new Clock(phone, file);
        // A Monday in summer.
        LocalDateTime monday = LocalDate.of(2026, 6, 1).atTime(12, 0);
        Clock.Alarm alarm = new Clock.Alarm();
        alarm.minute = 7 * 60;
        assertEquals(monday.toLocalDate().plusDays(1).atTime(7, 0), time(Clock.next(alarm, at(monday))));
        alarm.days = Clock.WEEKENDS;
        assertEquals(LocalDate.of(2026, 6, 6).atTime(7, 0), time(Clock.next(alarm, at(monday))));
        alarm.days = 1;
        assertEquals(LocalDate.of(2026, 6, 8).atTime(7, 0), time(Clock.next(alarm, at(monday))));

        // Rings, is put off, rings again, and gives up after a while with a notice.
        alarm.days = 0;
        clock.set(alarm, at(monday));
        long rings = alarm.next;
        clock.tick(rings - 1, -1);
        assertFalse(clock.rings());
        clock.tick(rings, -1);
        assertTrue(clock.rings());
        assertFalse(alarm.on);
        clock.snooze(rings);
        assertFalse(clock.rings());
        assertEquals(alarm, clock.snoozing());
        clock.tick(rings + Clock.SNOOZE, -1);
        assertTrue(clock.rings());
        alarm.snooze = false;
        int before = phone.notices.count(App.CLOCK);
        clock.tick(rings + Clock.SNOOZE + 2 * Clock.MINUTE, -1);
        assertFalse(clock.rings());
        assertEquals(before + 1, phone.notices.count(App.CLOCK));

        // A timer that's paused doesn't go on, and one that ended while the game was closed is only told about.
        long now = rings + Clock.MINUTE * 60;
        Clock.Timer timer = clock.start(10 * Clock.MINUTE, "Long", 0, now);
        clock.pause(timer, now + Clock.MINUTE);
        assertEquals(9 * Clock.MINUTE, timer.left(now + 30 * Clock.MINUTE));
        clock.pause(timer, now + 30 * Clock.MINUTE);
        Saver.finish();
        Clock again = new Clock(phone, file);
        assertEquals(1, again.timers().size());
        assertEquals(now + 39 * Clock.MINUTE, again.timers().getFirst().ends);
        assertEquals("Long", again.recents().getFirst().label);
        again.tick(now + 60 * Clock.MINUTE, -1);
        assertFalse(again.rings());
        assertTrue(again.timers().isEmpty());
        assertEquals(before + 2, phone.notices.count(App.CLOCK));

        // The stopwatch too.
        clock.watch();
        Thread.sleep(30);
        clock.lap();
        Saver.finish();
        again = new Clock(phone, file);
        assertTrue(again.runs());
        assertEquals(1, again.laps().size());
        assertTrue(again.watch(System.currentTimeMillis()) >= 30);

        // Noon in Minecraft is tick 6000, sunrise comes when everybody has slept, and it isn't rung for a time that was jumped over for long.
        assertEquals(6000, Clock.ticks(12 * 60));
        assertEquals(12 * 60, Clock.minute(6000));
        assertEquals(0, Clock.minute(18_000));
        Clock.Alarm noon = new Clock.Alarm();
        noon.world = true;
        noon.minute = 12 * 60;
        noon.days = Clock.EVERY;
        clock.set(noon, now);
        clock.tick(now, 5999);
        assertFalse(clock.rings());
        clock.tick(now, 6000);
        assertTrue(clock.rings());
        clock.stop();
        clock.tick(now, 6001);
        clock.tick(now, 24_000 + 5000);
        assertFalse(clock.rings());
        clock.tick(now, 24_000 + 6020);
        assertTrue(clock.rings());
        clock.stop();
        clock.tick(now, 3 * 24_000);
        clock.tick(now, 3 * 24_000 + 12_000);
        assertFalse(clock.rings());

        ZonedDateTime here = ZonedDateTime.of(2026, 1, 5, 20, 0, 0, 0, ZoneId.of("Europe/Berlin"));
        assertEquals("Tomorrow, +8HRS", CitiesTab.away(here, here.withZoneSameInstant(ZoneId.of("Asia/Tokyo"))));
        assertEquals("Today, -1HR", CitiesTab.away(here, here.withZoneSameInstant(ZoneId.of("Europe/London"))));
        assertEquals("Tomorrow, +4:30HRS", CitiesTab.away(here, here.withZoneSameInstant(ZoneId.of("Asia/Kolkata"))));
        assertEquals("1 hr 30 min", Clock.spoken(90 * Clock.MINUTE));
        List<String> all = new ArrayList<>();
        for (Cities.City city : Cities.all()) {
            assertNotNull(city.zone());
            assertFalse(all.contains(city.name()), city.name());
            all.add(city.name());
        }
        assertTrue(all.size() > 115);
        shots.close();
    }
}
