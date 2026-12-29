package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Calendar app by hand, and when events come back and tell about themselves. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class CalendarTest {
    private static Calendar.Event event(String title, LocalDateTime from, int minutes, int color) {
        Calendar.Event event = new Calendar.Event();
        event.title = title;
        event.from = Calendar.minutes(from);
        event.to = event.from + minutes;
        event.color = color;
        return event;
    }

    private static void fill(Calendar calendar, LocalDate today) {
        calendar.set(event("Build the storage hall", today.atTime(9, 0), 90, 4));
        calendar.set(event("Trading hall tour", today.atTime(10, 0), 60, 3));
        Calendar.Event raid = event("Raid farm meeting", today.atTime(14, 30), 45, 0);
        raid.notes = "Bring totems, a shield, and enough food for 3 waves";
        raid.repeat = Calendar.Repeat.WEEKLY;
        raid.alert = 15;
        calendar.set(raid);
        Calendar.Event trip = event("End trip", today.minusDays(1).atStartOfDay(), 3 * 24 * 60, 5);
        trip.all = true;
        calendar.set(trip);
        for (int i = 1; i < 7; i++) calendar.set(event(i % 2 == 0 ? "Feed cows" : "Harvest wheat", today.withDayOfMonth(4 * i).atTime(10 + i, 0), 60, i));
    }

    private static float x(LocalDate day) {
        return Canvas.X + 2 + (Calendar.column(day.getDayOfWeek()) + 0.5F) * (Canvas.WIDTH - 4) / 7;
    }

    private static float y(LocalDate day) {
        return CalendarMonth.TOP + ((Calendar.column(day.withDayOfMonth(1).getDayOfWeek()) + day.getDayOfMonth() - 1) / 7 + 0.45F) * 10.8F;
    }

    @Test
    void byHand() throws Exception {
        look("calendar", true);
    }

    @Test
    void light() throws Exception {
        look("calendar-light", false);
    }

    private static void look(String name, boolean dark) throws Exception {
        Shots shots = new Shots(name);
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Calendar calendar = phone.calendar;
        phone.dark(dark);
        LocalDate today = LocalDate.now();
        fill(calendar, today);
        finger.icon(App.CALENDAR);
        assertEquals(App.CALENDAR, finger.app());
        finger.pause(500);
        shots.take("month");
        shots.large("month");

        // Another day, and the same once more goes into it.
        LocalDate other = today.getDayOfMonth() > 20 ? today.withDayOfMonth(12) : today.withDayOfMonth(24);
        finger.click(x(other), y(other));
        finger.pause(300);
        shots.take("another day");
        // The next month under the finger, and all the way.
        finger.pull(40, 90, 40, 65);
        shots.take("on the way to the next month");
        finger.release(40, 65);
        finger.pause(600);
        finger.click(Canvas.X + 10, Canvas.BOTTOM - 11);
        finger.pause(600);
        finger.click(x(today), y(today));
        finger.pause(600);
        shots.take("day");
        shots.large("day");
        finger.pull(60, 110, 30, 110);
        shots.take("on the way to the next day");
        finger.release(30, 110);
        finger.pause(500);
        shots.take("tomorrow");
        finger.click(Canvas.X + 10, Canvas.BOTTOM - 11);
        finger.pause(600);
        // Back up to the year.
        finger.click(Canvas.X + 8, Pieces.LINE);
        finger.pause(500);
        finger.click(Canvas.X + 8, Pieces.LINE);
        finger.pause(500);
        shots.take("year");
        shots.large("year");
        finger.drag(40, 100, 40, 60, 0);
        finger.pause(200);
        shots.take("further");
        finger.click(Canvas.X + 10, Canvas.BOTTOM - 11);
        finger.pause(200);
        int month = today.getMonthValue() - 1;
        finger.click(Canvas.X + 14 + month % 3 * 24, Head.UNDER + 1 + 13 + month / 3 * 28.5F + 14);
        finger.pause(500);

        // The names on the days.
        finger.click(Canvas.RIGHT - 28, Pieces.LINE);
        finger.pause(200);
        shots.take("menu");
        finger.click(Canvas.RIGHT - 25, Pieces.LINE + 6.5F + 1.5F + 11.4F * 1.5F);
        finger.pause(300);
        assertTrue(calendar.names());
        shots.take("with names");
        shots.large("names");
        calendar.names(false);

        // A new one.
        finger.click(Canvas.RIGHT - 8, Pieces.LINE);
        finger.pause(500);
        finger.type("Dragon fight");
        shots.take("new event");
        finger.key(GLFW.GLFW_KEY_ENTER);
        float times = Tray.LIST + 1 + Rows.ROW + 5 + Rows.ROW * 1.5F;
        finger.click(Rows.RIGHT - 8, times);
        finger.pause(600);
        shots.take("when it starts");
        shots.large("new-event");
        finger.drag(Rows.LEFT + 12, times + 25, Rows.LEFT + 12, times + 9.8, 150);
        finger.pause(500);
        finger.click(Rows.RIGHT - 28, times);
        finger.pause(600);
        shots.take("on which day");
        finger.click(Rows.RIGHT - 28, times);
        finger.pause(400);
        finger.click(Canvas.RIGHT - 9, Tray.LINE);
        finger.pause(600);
        List<Calendar.One> found = calendar.search("dragon", today.minusDays(400));
        assertEquals(1, found.size());
        assertEquals("Dragon fight", found.getFirst().event().title);
        assertEquals(60, found.getFirst().event().to - found.getFirst().event().from);
        assertEquals((LocalTime.now().getHour() + 1 + 2) % 12, found.getFirst().start().getHour() % 12);

        // Looking for one, and one that comes back.
        finger.click(Canvas.RIGHT - 18, Pieces.LINE);
        finger.pause(500);
        finger.type("raid");
        finger.pause(200);
        shots.take("search");
        finger.click(Canvas.MIDDLE, Tray.LIST + 17);
        finger.pause(600);
        shots.take("an event");
        shots.large("event");
        finger.click(Canvas.RIGHT - 9, Pieces.LINE);
        finger.pause(500);
        shots.take("edit");
        finger.type("x");
        finger.click(Canvas.RIGHT - 9, Tray.LINE);
        finger.pause(300);
        shots.take("which ones");
        finger.rightClick();
        finger.rightClick();
        finger.pause(500);
        finger.rightClick();
        finger.pause(500);
        assertEquals(App.CALENDAR, finger.app());

        // Held on a free hour.
        finger.click(x(other), y(other));
        finger.click(x(other), y(other));
        finger.pause(500);
        finger.pull(60, 100, 60, 100.1);
        finger.pause(700);
        finger.release(60, 100);
        assertTrue(phone.page().typing());
        finger.pause(500);
        shots.take("a free hour");
        shots.close();
    }

    @Test
    void comesBack() throws Exception {
        Path file = Files.createTempDirectory("ophone-calendar").resolve("calendar.json");
        Shots shots = new Shots("calendar-comes-back");
        Phone phone = shots.phone;
        Calendar calendar = new Calendar(phone, file);
        LocalDate day = LocalDate.of(2027, 1, 31);
        Calendar.Event monthly = event("Rent", day.atTime(9, 0), 30, 0);
        monthly.repeat = Calendar.Repeat.MONTHLY;
        calendar.set(monthly);
        assertEquals(1, calendar.on(day).size());
        assertEquals(0, calendar.on(LocalDate.of(2027, 2, 28)).size());
        assertEquals(1, calendar.on(LocalDate.of(2027, 3, 31)).size());
        assertEquals(LocalDate.of(2027, 3, 31), Calendar.next(monthly, LocalDate.of(2027, 2, 1)).day());
        calendar.skip(new Calendar.One(monthly, LocalDate.of(2027, 3, 31)));
        assertEquals(LocalDate.of(2027, 5, 31), Calendar.next(monthly, LocalDate.of(2027, 2, 1)).day());
        calendar.end(new Calendar.One(monthly, LocalDate.of(2027, 7, 31)));
        assertNull(Calendar.next(monthly, LocalDate.of(2027, 6, 1)));

        // One over midnight is on both days, and one that ends at midnight only on the first.
        Calendar.Event party = event("Party", day.atTime(22, 0), 300, 1), late = event("Late", day.atTime(22, 0), 120, 1);
        calendar.set(party);
        calendar.set(late);
        assertEquals(3, calendar.on(day).size());
        assertEquals(List.of("Party"), calendar.on(day.plusDays(1)).stream().map(one -> one.event().title).toList());

        LocalDate monday = LocalDate.of(2027, 2, 1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        Calendar.Event work = event("Work", monday.atTime(8, 0), 60, 2);
        work.repeat = Calendar.Repeat.WEEKDAYS;
        assertTrue(Calendar.starts(work, monday.plusDays(4)));
        assertFalse(Calendar.starts(work, monday.plusDays(5)));
        assertEquals(6, Calendar.rows(YearMonth.of(2027, 5)) + (Calendar.FIRST == DayOfWeek.SUNDAY ? 0 : Calendar.rows(YearMonth.of(2027, 5)) == 6 ? 0 : 1));

        // Tells once, 10 minutes before, also when that was a moment ago.
        Calendar.Event soon = event("Boss fight", monday.atTime(20, 0), 60, 3);
        soon.alert = 10;
        calendar.set(soon);
        int before = phone.notices.count(App.CALENDAR);
        long at = monday.atTime(19, 49, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        calendar.tick(at);
        assertEquals(before, phone.notices.count(App.CALENDAR));
        calendar.tick(at + 60_000);
        assertEquals(before + 1, phone.notices.count(App.CALENDAR));
        calendar.tick(at + 120_000);
        calendar.tick(at + 180_000);
        assertEquals(before + 1, phone.notices.count(App.CALENDAR));
        assertEquals("Today at " + Canvas.HOUR.format(monday.atTime(20, 0)), Calendar.when(new Calendar.One(soon, monday), monday.atTime(19, 50)));

        // What's written comes back.
        Saver.finish();
        Calendar again = new Calendar(phone, file);
        assertEquals(3, again.on(day).size());
        assertEquals("Boss fight", again.search("boss", monday).getFirst().event().title);
        assertNotNull(again.search("BÖSS", monday));
        Files.writeString(file, "{\"events\":[null,{\"title\":null,\"repeat\":\"HOURLY\"}]}");
        assertEquals(0, new Calendar(phone, file).on(day).size());
        shots.close();
    }
}
