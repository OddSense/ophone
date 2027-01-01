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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Reminders app by hand, when it tells about something, and what Siri writes into it. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class RemindersTest {
    private static final String MAP = "minecraft:overworld";

    private static Reminders.Reminder add(Reminders to, String title, String pile) {
        Reminders.Reminder one = new Reminders.Reminder();
        one.title = title;
        one.pile = pile;
        to.set(one);
        return one;
    }

    private static Reminders.Pile pile(Reminders to, String name, int color, Canvas.Mark mark) {
        Reminders.Pile pile = new Reminders.Pile();
        pile.name = name;
        pile.color = Reminders.COLORS[color];
        pile.mark = mark;
        to.set(pile);
        return pile;
    }

    private static void fill(Reminders all) {
        LocalDate today = LocalDate.now();
        Reminders.Pile build = pile(all, "Storage Hall", 5, Canvas.Mark.PICKAXE), food = pile(all, "Groceries", 3, Canvas.Mark.CART);
        String first = all.piles().getFirst().id;
        Reminders.Reminder one = add(all, "Water the farm", first);
        one.due = Calendar.minutes(today.minusDays(1).atTime(18, 30));
        one.timed = true;
        one.repeat = Calendar.Repeat.DAILY;
        one = add(all, "Trade with the librarian", first);
        one.due = Calendar.minutes(today.atStartOfDay());
        one.notes = "Mending and Unbreaking, bring 40 emeralds and a few books";
        one.flagged = true;
        one = add(all, "Meet Noor at the End portal and bring enough blocks for a bridge", first);
        one.due = Calendar.minutes(today.atTime(23, 59));
        one.timed = true;
        one.weight = Reminders.Weight.HIGH;
        one = add(all, "Feed the wolves", first);
        one.gate = new Reminders.Gate();
        one.gate.home = true;
        all.bind(one);
        one = add(all, "Collect the iron", first);
        one.tick = 24000 * 12 + 12783;
        all.bind(one);
        one = add(all, "Sort the chests", build.id);
        for (String step : new String[]{"Stone", "Redstone", "Everything else"}) {
            Reminders.Step part = new Reminders.Step();
            part.title = step;
            part.done = step.equals("Stone");
            one.steps.add(part);
        }
        one = add(all, "Glass roof", build.id);
        one.due = Calendar.minutes(today.plusDays(3).atStartOfDay());
        for (String what : new String[]{"Golden carrots", "Steak", "Sweet berries"}) add(all, what, food.id);
        all.complete(add(all, "Bread", food.id));
        all.changed();
    }

    @Test
    void dark() throws Exception {
        look("reminders", true);
    }

    @Test
    void light() throws Exception {
        look("reminders-light", false);
    }

    private static void look(String name, boolean dark) throws Exception {
        Shots shots = new Shots(name);
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Reminders all = phone.reminders;
        phone.dark(dark);
        all.bed(new Places.Place("Home", MAP, 18, -10, 64));
        all.tick(Reminders.now(), 24000 * 11 + 4000, MAP, 0, 0);
        fill(all);
        finger.pause(300);
        shots.take("home screen");
        assertTrue(phone.unread(App.REMINDERS) >= 2);
        phone.open(App.REMINDERS);
        finger.pause(700);
        shots.take("lists");
        shots.large("lists");

        // The first list, which is on a row below the cards.
        float rows = Head.UNDER + 1.5F + 3 * 20.1F + 10.4F;
        finger.click(Canvas.X + 20, rows + Rows.ROW / 2);
        finger.pause(600);
        shots.take("a list");
        shots.large("list");
        Reminders.Reminder farm = all.in(all.piles().getFirst()).getFirst();
        assertEquals("Water the farm", farm.title);
        float circle = Head.LIST + 4.6F;
        finger.click(Canvas.X + 7, circle);
        finger.pause(250);
        shots.take("checked off");
        assertTrue(farm.late(Reminders.now()));
        // It repeats, so it's there again for tomorrow, and this time is with everything that's done.
        finger.pause(1900);
        assertFalse(farm.late(Reminders.now()));
        assertEquals(0, farm.done);
        assertEquals(2, all.count(Reminders.Smart.DONE));
        assertTrue(all.in(Reminders.Smart.DONE).stream().anyMatch(one -> one.title.equals("Water the farm")));

        // A wrong press is taken back in time.
        Reminders.Reminder iron = all.in(all.piles().getFirst()).get(4);
        assertEquals("Collect the iron", iron.title);

        // Something new, and one more right after it.
        finger.click(Canvas.RIGHT - 9, Canvas.END - 8);
        finger.pause(300);
        assertTrue(phone.page().typing());
        finger.type("Fix the bridge");
        shots.take("writing");
        shots.large("writing");
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.type("Buy rockets");
        // For tomorrow, without leaving it.
        finger.click(Canvas.MIDDLE - 13, Canvas.END - 8);
        finger.pause(400);
        shots.take("when");
        finger.click(Canvas.MIDDLE - 5, Canvas.END - 16 - Popup.high(4) + 1.5F + 10.5F * 1.5F);
        finger.pause(300);
        finger.click(Canvas.RIGHT - 8, Pieces.LINE);
        finger.pause(300);
        assertFalse(phone.page().typing());
        List<Reminders.Reminder> first = all.in(all.piles().getFirst());
        assertEquals("Buy rockets", first.getLast().title);
        assertEquals(LocalDate.now().plusDays(1), first.getLast().day());
        assertEquals("Fix the bridge", first.get(first.size() - 2).title);

        // Pushed aside.
        finger.drag(60, circle + 13, 25, circle + 13, 100);
        finger.pause(200);
        shots.take("pushed aside");
        shots.large("pushed");
        // Everything about it.
        finger.click(Canvas.RIGHT - 33, circle + 13);
        finger.pause(600);
        shots.take("details");
        shots.large("details");
        finger.drag(40, 120, 40, 60, 0);
        finger.pause(300);
        shots.take("further down");
        finger.drag(40, 60, 40, 120, 0);
        finger.pause(300);
        finger.rightClick();
        finger.pause(600);

        // One with a time in Minecraft, right from its words.
        RemindersPage page = (RemindersPage) phone.page();
        page.show(iron);
        finger.pause(500);
        shots.take("from a notification");
        shots.large("told");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 3 - 43 + 29.5F + 5);
        finger.pause(400);
        assertTrue(iron.later >= Reminders.now() + 59);
        page.show(iron);
        finger.pause(400);
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 3 - 43 + 17.5F + 5);
        finger.pause(2200);
        assertTrue(iron.done > 0);
        shots.take("done");

        // The other lists.
        finger.rightClick();
        finger.pause(500);
        finger.click(Canvas.X + 20, Head.UNDER + 10);
        finger.pause(500);
        shots.take("today");
        shots.large("today");
        finger.rightClick();
        finger.pause(500);
        finger.click(Canvas.RIGHT - 20, Head.UNDER + 10);
        finger.pause(500);
        shots.take("scheduled");
        finger.rightClick();
        finger.pause(500);
        finger.click(Canvas.X + 20, Head.UNDER + 30);
        finger.pause(500);
        shots.take("all");
        finger.rightClick();
        finger.pause(500);
        finger.click(Canvas.X + 20, Head.UNDER + 50);
        finger.pause(500);
        shots.take("completed");
        finger.rightClick();
        finger.pause(500);

        // Looking for something.
        finger.click(Canvas.X + 25, Canvas.END - 8);
        finger.type("roo");
        finger.pause(300);
        shots.take("search");
        assertEquals("Glass roof", all.search("roo").getFirst().title);
        finger.rightClick();
        finger.pause(300);

        // A new list.
        finger.click(Canvas.RIGHT - 8, Pieces.LINE);
        finger.pause(400);
        shots.take("menu");
        finger.click(Canvas.RIGHT - 15, Pieces.LINE + 6 + 1.5F + 5);
        finger.pause(700);
        finger.type("Animals");
        finger.pause(200);
        finger.click(Rows.LEFT + 1.5F + (Rows.WIDE - 3) / 6 * 1.5F, Tray.LIST + 1 + 38 + 5 + 1.5F + 10.4F * 1.5F);
        finger.pause(200);
        shots.take("new list");
        shots.large("new-list");
        finger.click(Canvas.RIGHT - 9, Tray.LINE);
        finger.pause(600);
        assertEquals("Animals", all.piles().getLast().name);
        assertEquals(Reminders.COLORS[7], all.piles().getLast().color);

        // Changing the lists: another place for one of them, and out with one.
        finger.click(Canvas.RIGHT - 8, Pieces.LINE);
        finger.pause(400);
        finger.click(Canvas.RIGHT - 15, Pieces.LINE + 6 + 1.5F + 16);
        finger.pause(500);
        shots.take("edit lists");
        finger.pull(Rows.RIGHT - 5, rows + Rows.ROW * 1.5F, Rows.RIGHT - 5, rows + Rows.ROW * 0.6F);
        shots.take("moving one");
        finger.release(Rows.RIGHT - 5, rows + Rows.ROW * 0.4F);
        finger.pause(300);
        assertEquals("Storage Hall", all.piles().getFirst().name);
        shots.close();
    }

    @Test
    void sheet() throws Exception {
        Shots shots = new Shots("reminder-sheet");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Reminders all = phone.reminders;
        all.bed(new Places.Place("Home", MAP, 18, -10, 64));
        all.tick(Reminders.now(), 24000 * 11 + 4000, MAP, 0, 0);
        phone.places.add(new Places.Place("Village", MAP, 240, -120));
        Reminders.Reminder one = add(all, "Feed the wolves", all.piles().getFirst().id);
        phone.open(App.REMINDERS, all.piles().getFirst().id);
        finger.pause(700);
        finger.drag(60, Head.LIST + 4.6F, 25, Head.LIST + 4.6F, 100);
        finger.click(Canvas.RIGHT - 33, Head.LIST + 4.6F);
        finger.pause(700);
        float date = Tray.LIST + 1 + 10.7F + 14.6F + 5 + Rows.ROW / 2;
        // A day, and a time on it.
        finger.click(Rows.RIGHT - 8, date);
        finger.pause(700);
        shots.take("date");
        shots.large("date");
        finger.click(Rows.LEFT + 30, date);
        finger.pause(500);
        finger.click(Rows.RIGHT - 8, date + Rows.ROW);
        finger.pause(700);
        shots.take("time");
        shots.large("time");
        finger.click(Rows.RIGHT - 18, date + Rows.ROW * 1.5F + 5.4F);
        finger.pause(900);
        shots.take("in Minecraft");
        shots.large("minecraft");
        // Sunset.
        finger.click(Canvas.MIDDLE, date + Rows.ROW * 1.5F + 11.5F + Wheels.HIGH + 5);
        finger.pause(900);
        finger.click(Rows.LEFT + 30, date + Rows.ROW);
        finger.pause(500);
        // Where.
        finger.drag(40, 125, 40, 80, 0);
        finger.pause(300);
        shots.take("everything else");
        finger.click(Rows.LEFT + 30, date + 2 * Rows.ROW + 5 + Rows.ROW + 5 - scrolled(phone.page()));
        finger.pause(700);
        shots.take("where");
        finger.click(Rows.LEFT + 30, Tray.LIST + 1 + 12 + 2 * Rows.ROW + 5 + 6.4F + Rows.ROW * 1.5F);
        finger.pause(300);
        shots.take("a place");
        shots.large("place");
        finger.click(Canvas.X + 9, Tray.LINE);
        finger.pause(600);
        finger.click(Canvas.RIGHT - 9, Tray.LINE);
        finger.pause(600);
        assertEquals("6:47 PM", Reminders.clock(one.tick).replace('\u202f', ' '));
        assertNotNull(one.gate);
        assertEquals("Village", one.gate.name());
        assertEquals("world", one.world);
        shots.take("kept");
        shots.close();
    }

    /** How far the sheet is scrolled. */
    private static float scrolled(Page page) throws Exception {
        Object sheet = page;
        for (String name : new String[]{"tray", "main"}) {
            var field = sheet.getClass().getDeclaredField(name);
            field.setAccessible(true);
            sheet = field.get(sheet);
        }
        return ((Page.Scroll) sheet).at;
    }

    @Test
    void tells() throws Exception {
        Shots shots = new Shots("reminders-tell");
        Phone phone = shots.phone;
        Path file = Files.createTempDirectory("ophone-reminders").resolve("reminders.json");
        Reminders all = new Reminders(phone, file);
        all.enter(shots.folder.resolve("world"));
        String list = all.piles().getFirst().id;
        long now = Reminders.now();

        // Once, at its minute.
        Reminders.Reminder soon = new Reminders.Reminder();
        soon.title = "Boss fight";
        soon.pile = list;
        soon.due = now + 10;
        soon.timed = true;
        all.set(soon);
        all.tick(now + 9, 1000, MAP, 0, 0);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        assertEquals(0, all.unread());
        all.tick(now + 10, 1020, MAP, 0, 0);
        assertEquals(1, phone.notices.count(App.REMINDERS));
        assertEquals("Boss fight", phone.notices.all().getFirst().title());
        assertEquals(1, all.unread());
        phone.notices.clear();
        all.tick(now + 11, 1040, MAP, 0, 0);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        // Later, and only then.
        soon.later = now + 20;
        all.tick(now + 19, 1060, MAP, 0, 0);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        all.tick(now + 20, 1080, MAP, 0, 0);
        assertEquals(1, phone.notices.count(App.REMINDERS));
        all.complete(soon);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        assertEquals(0, all.unread());

        // What was over when it was written down isn't news.
        Reminders.Reminder old = add(all, "Yesterday's news", list);
        old.due = now - 24 * 60;
        old.timed = true;
        all.set(old);
        all.tick(now, 1100, MAP, 0, 0);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        assertTrue(old.late(now));
        all.remove(old);

        // At sunset in Minecraft, also when somebody sleeps past it, and again after the time was changed.
        Reminders.Reminder sunset = add(all, "Light the torches", list);
        sunset.tick = all.next(18 * 60 + 47);
        all.bind(sunset);
        assertEquals(12783, sunset.tick);
        all.tick(now, 12782, MAP, 0, 0);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        all.tick(now, 24000, MAP, 0, 0);
        assertEquals(1, phone.notices.count(App.REMINDERS));
        phone.notices.clear();
        sunset.repeat = Calendar.Repeat.DAILY;
        all.complete(sunset);
        assertEquals(24000 + 12783, sunset.tick);
        sunset.tick += 24000 * 40;
        all.tick(now, 24000 + 100, MAP, 0, 0);
        assertEquals(24000 + 12783, sunset.tick);
        all.remove(sunset);

        // Coming to a place, but not while already being there, and leaving another one.
        Reminders.Reminder come = add(all, "Sell the wheat", list), leave = add(all, "Close the gate", list);
        Places.Place village = new Places.Place("Village", MAP, 100, 0);
        for (Reminders.Reminder one : List.of(come, leave)) {
            one.gate = new Reminders.Gate();
            one.gate.place = village;
            all.bind(one);
        }
        leave.gate.leaves = true;
        all.tick(now, 25000, MAP, 100, 5);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        // Not on its line yet, which is a little wider on the way out.
        all.tick(now, 25020, MAP, 127, 0.5);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        all.tick(now, 25040, MAP, 140, 0);
        assertEquals("Close the gate", phone.notices.all().getFirst().title());
        assertEquals(1, phone.notices.count(App.REMINDERS));
        all.tick(now, 25060, MAP, 110, 0);
        assertEquals("Sell the wheat", phone.notices.all().getFirst().title());
        // The same place in the Nether is another one.
        phone.notices.clear();
        all.tick(now, 25080, "minecraft:the_nether", 100, 0);
        assertEquals("Close the gate", phone.notices.all().getFirst().title());
        assertTrue(come.today(now) && come.late(now));
        all.remove(come);
        all.remove(leave);

        // Not right when it's written down, but the next time in that world, and not in another one.
        phone.notices.clear();
        Reminders.Reminder next = add(all, "Look for the lost dog", list);
        next.next = true;
        all.bind(next);
        for (int i = 0; i < 10; i++) all.tick(now, 26000, MAP, 0, 0);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        all.enter(null);
        all.enter(shots.folder.resolve("elsewhere"));
        for (int i = 0; i < 10; i++) all.tick(now, 26000, MAP, 0, 0);
        assertEquals(0, phone.notices.count(App.REMINDERS));
        all.enter(shots.folder.resolve("world"));
        for (int i = 0; i < 10; i++) all.tick(now, 26000, MAP, 0, 0);
        assertEquals(1, phone.notices.count(App.REMINDERS));

        // Everything is still there the next time, also what has only just been changed.
        Saver.finish();
        Reminders again = new Reminders(phone, file);
        assertEquals(1, again.count(Reminders.Smart.ALL));
        assertEquals("Look for the lost dog", again.today().getFirst().title());
        assertTrue(again.today().getFirst().late());
        Files.writeString(file, "{\"piles\":[null,{\"id\":\"a\",\"name\":\"Mine\",\"mark\":\"NOTHING\"}],\"all\":[null,{\"title\":\"One\",\"pile\":\"gone\",\"gate\":{}}]}");
        again = new Reminders(phone, file);
        assertEquals("Mine", again.of(again.in(Reminders.Smart.ALL).getFirst()).name);
        assertNull(again.in(Reminders.Smart.ALL).getFirst().gate);
        shots.save();
    }

    @Test
    void repeats() {
        Reminders.Reminder one = new Reminders.Reminder();
        LocalDate friday = LocalDate.of(2027, 1, 1);
        assertEquals(DayOfWeek.FRIDAY, friday.getDayOfWeek());
        one.due = Calendar.minutes(friday.atTime(9, 0));
        one.timed = true;
        one.repeat = Calendar.Repeat.WEEKDAYS;
        assertEquals(friday.plusDays(3).atTime(9, 0), Calendar.time(Reminders.after(one, one.due + 5)));
        // After some days it's the next one that isn't over.
        assertEquals(friday.plusDays(6).atTime(9, 0), Calendar.time(Reminders.after(one, Calendar.minutes(friday.plusDays(5).atTime(12, 0)))));
        assertEquals(friday.plusDays(5).atTime(9, 0), Calendar.time(Reminders.after(one, Calendar.minutes(friday.plusDays(5).atTime(8, 0)))));
        one.repeat = Calendar.Repeat.MONTHLY;
        assertEquals(LocalDate.of(2027, 2, 1).atTime(9, 0), Calendar.time(Reminders.after(one, one.due)));
    }

    @Test
    void siri() throws Exception {
        Shots shots = new Shots("reminders-siri");
        Phone phone = shots.phone;
        Reminders all = phone.reminders;
        phone.look().meetsSiri = true;
        phone.look().speaks = false;
        phone.siri.knows = (question, to) -> org.junit.jupiter.api.Assertions.fail("Google was asked: " + question);
        phone.places.add(new Places.Place("Village", MAP, 240, -120));
        all.tick(Reminders.now(), 24000 * 11 + 4000, MAP, 0, 0);
        LocalDateTime now = LocalDateTime.now();

        Reminders.Reminder one = say(phone, "Remind me to feed the wolves in 20 minutes");
        assertEquals("Feed the wolves", one.title);
        assertTrue(one.timed && Math.abs(one.due - Calendar.minutes(now) - 20) <= 1, String.valueOf(one.due - Calendar.minutes(now)));
        one = say(phone, "Remind me to call Noor at 5 PM");
        assertEquals("Call Noor", one.title);
        assertEquals(LocalTime.of(17, 0), Calendar.time(one.due).toLocalTime());
        assertTrue(Calendar.time(one.due).isAfter(now));
        one = say(phone, "remind me tomorrow to clean the house");
        assertEquals("Clean the house", one.title);
        assertEquals(now.toLocalDate().plusDays(1), one.day());
        assertFalse(one.timed);
        one = say(phone, "Remind me to meet Kai at the farm tomorrow at 3");
        assertEquals("Meet Kai at the farm", one.title);
        assertEquals(now.toLocalDate().plusDays(1).atTime(15, 0), Calendar.time(one.due));
        one = say(phone, "Set a reminder to water the crops every day at 8 in the morning");
        assertEquals("Water the crops", one.title);
        assertEquals(Calendar.Repeat.DAILY, one.repeat);
        assertEquals(LocalTime.of(8, 0), Calendar.time(one.due).toLocalTime());
        one = say(phone, "remind me on friday evening about the raid");
        assertEquals("The raid", one.title);
        assertEquals(DayOfWeek.FRIDAY, one.day().getDayOfWeek());
        assertEquals(LocalTime.of(18, 0), Calendar.time(one.due).toLocalTime());
        one = say(phone, "Remind me to light the torches at sunset");
        assertEquals("Light the torches", one.title);
        assertEquals(24000 * 11 + 12783, one.tick);
        one = say(phone, "Remind me to sell the wheat when I arrive at Village");
        assertEquals("Village", one.gate.name());
        assertFalse(one.gate.leaves);
        assertEquals("Sell the wheat", one.title);
        one = say(phone, "Remind me to lock the door when I leave the village");
        assertTrue(one.gate.leaves);
        one = say(phone, "Remind me to look for diamonds next time I'm in this world");
        assertTrue(one.next);
        assertEquals("Look for diamonds", one.title);
        one = say(phone, "Remind me to eat");
        assertEquals("Eat", one.title);
        assertEquals(0, one.due);

        // Home is where they slept, and nobody knows that yet.
        int before = all.count(Reminders.Smart.ALL);
        phone.siri.ask("Remind me to feed the cats when I get home");
        assertTrue(phone.siri.text().contains("bed"), phone.siri.text());
        assertEquals(before, all.count(Reminders.Smart.ALL));
        all.bed(new Places.Place("Home", MAP, 18, -10, 64));
        one = say(phone, "Remind me to feed the cats when I get home");
        assertTrue(one.gate.home && !one.gate.leaves);
        phone.siri.ask("Remind me to say hi when I get to Atlantis");
        assertTrue(phone.siri.text().contains("Atlantis"), phone.siri.text());

        phone.siri.ask("What are my reminders?");
        assertTrue(phone.siri.text().contains("reminder"), phone.siri.text());
        phone.siri.ask("Mark feed the wolves as done");
        assertTrue(all.in(Reminders.Smart.DONE).stream().anyMatch(done -> done.title.equals("Feed the wolves")));
        pile(all, "Groceries", 3, Canvas.Mark.CART);
        phone.siri.ask("Add golden carrots to my grocery list");
        assertEquals("Golden carrots", all.in(all.piles().getLast()).getFirst().title);
        // Without anything to be reminded of, it's a timer like before.
        phone.siri.ask("Remind me in 10 minutes");
        assertEquals(1, phone.clock.timers().size());
        shots.finger.pause(400);
        shots.save();
    }

    /** What's written down because of that. */
    private static Reminders.Reminder say(Phone phone, String what) {
        int before = phone.reminders.count(Reminders.Smart.ALL);
        phone.siri.ask(what);
        System.out.println("LIVE " + what + " -> " + phone.siri.text());
        assertEquals(before + 1, phone.reminders.count(Reminders.Smart.ALL), what + ": " + phone.siri.text());
        assertFalse(phone.siri.text().contains("ophone.") || phone.siri.text().contains("siri."), phone.siri.text());
        return phone.reminders.in(Reminders.Smart.ALL).getLast();
    }
}
