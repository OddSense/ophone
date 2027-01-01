package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** What Siri understands, does and shows. Nothing's said out loud, no microphone's opened, and nobody's asked but a made-up Google. */
class SiriTest {
    @Test
    void words() {
        assertEquals("what is 25 times 4", Orders.plain("What's twenty-five times four?"));
        assertEquals("set the volume to 40 percent", Orders.plain("Set the volume to 40%, please."));
        assertEquals("what is 3.5 + 1", Orders.plain("What's 3.5 + 1?"));
        assertEquals("1", number("three minus two"));
        assertEquals("14", number("what is 2 plus 3 times 4"));
        assertEquals("-6", number("four minus ten"));
        assertEquals("2.5", number("10 divided by 4"));
        assertEquals("30", number("what is 15 percent of 200"));
        assertEquals("12", number("the square root of 144"));
        assertEquals("1,000,000", number("1000 times 1,000"));
        assertNull(Orders.sums(Orders.plain("what is 2 pac")));
        assertNull(Orders.sums(Orders.plain("911")));
        assertTrue(Orders.alike("odd sense", "OddSense_") > 0.95);
        assertTrue(Orders.alike("odd cents", "OddSense_") > 0.6);
        assertEquals("Noor", Orders.closest("nor", List.of("Kai", "Noor", "Zuri"), 0.55F));
        assertNull(Orders.closest("everybody", List.of("Kai", "Noor", "Zuri"), 0.55F));
        assertEquals("mount everest", Wiki.subject("How tall is Mount Everest?"));
        assertEquals("diamonds", Wiki.subject("How do I find diamonds in Minecraft?"));
        assertEquals("photosynthesis", Wiki.subject("What is photosynthesis?"));
        assertEquals("A diamond is a mineral from diamond ore.", Wiki.read("{\"query\":{\"pages\":[{\"title\":\"Diamond\",\"extract\":\"A diamond is a mineral from diamond ore.\"}]}}"));
        assertNull(Wiki.read("{\"batchcomplete\":true}"));
    }

    @Test
    void lengths() {
        for (String[] one : new String[][]{{"5 minutes", "300"}, {"an hour", "3600"}, {"half an hour", "1800"}, {"one hour and 20 minutes", "4800"}, {"1 minute and a half", "90"}, {"1.5 hours", "5400"}, {"2 and a half minutes", "150"}, {"90 seconds", "90"},
            {"1 hour 5 minutes 3 seconds", "3903"}, {"10 min", "600"}, {"pasta", "0"}, {"5 cows", "0"}, {"5 minutes of fame", "0"}})
            assertEquals(Long.parseLong(one[1]) * 1000, Hours.length(one[0]), one[0]);
        for (Object[] one : new Object[][]{{"7", 420, false}, {"7 am", 420, true}, {"7 a m", 420, true}, {"7:30 pm", 1170, true}, {"7 30", 450, false}, {"730 am", 450, true}, {"12 am", 0, true}, {"12 pm", 720, true}, {"noon", 720, true}, {"midnight", 0, true}, {"half past 6", 390, false},
            {"quarter to 8", 465, false}, {"6 in the morning", 360, true}, {"9 at night", 1260, true}, {"5 o'clock", 300, false}, {"18:45", 1125, true}, {"one", 60, false}}) {
            Hours.Time time = Hours.time((String) one[0]);
            assertNotNull(time, (String) one[0]);
            assertEquals(one[1], time.minute(), (String) one[0]);
            assertEquals(one[2], time.sure(), (String) one[0]);
        }
        assertNull(Hours.time("the moon"));
        assertNull(Hours.time("75"));
        assertEquals(19 * 60, new Hours.Time(420, false).soon(java.time.LocalTime.of(15, 0)));
        assertEquals(420, new Hours.Time(420, false).soon(java.time.LocalTime.of(22, 0)));
        assertEquals(420, new Hours.Time(420, true).soon(java.time.LocalTime.of(15, 0)));
    }

    /** Timers, alarms, the stopwatch, the calendar, and people by what they're called on the phone. */
    @Test
    void times() throws Exception {
        Shots shots = new Shots("siri-times");
        Phone phone = shots.phone;
        Clock clock = phone.clock;
        phone.look().meetsSiri = true;
        phone.look().speaks = false;
        phone.siri.knows = (question, to) -> fail("Google was asked: " + question);
        shots.finger.close();
        String[][] all = {{"Set a timer for 5 minutes", "5 minutes"}, {"How much time is left on my timer?", "left"}, {"Set a 10-minute timer called smelting", "Smelting"}, {"Remind me in half an hour", "30 minutes"}, {"Pause the timer", "paused"}, {"Resume the timer.", "left"},
            {"Cancel all timers", "canceled"}, {"how much time is left", "No timer"}, {"Wake me up at 7:30 a.m.", "7:30"}, {"Set an alarm for 6 AM every day", "Every Day"}, {"Set an alarm for sunrise", "Minecraft"}, {"When's my next alarm?", "at "}, {"Turn off all alarms", "off"}, {"What's on my calendar today?", "Nothing"},
            {"Remind me to call Noor tomorrow at 5 PM", "Call Noor"}, {"Add Build battle to my calendar tomorrow at 3", "Build battle"}, {"Remind me to feed the cows in half an hour", "Feed the cows"}, {"what do I have tomorrow", "Build battle"}, {"How many steps have I taken today?", "steps"}, {"How are my rings?", "Explore"}};
        for (String[] one : all) {
            phone.siri.ask(one[0]);
            assertEquals(Siri.State.ANSWERS, phone.siri.state(), one[0]);
            System.out.println("LIVE " + one[0] + " -> " + phone.siri.text());
            assertTrue(phone.siri.text().contains(one[1]) && !phone.siri.text().contains("ophone.") && !phone.siri.text().contains("siri."), one[0] + ": " + phone.siri.text());
            if (one[0].startsWith("Remind me in half")) {
                assertEquals(3, clock.timers().size());
                shots.finger.pause(500);
                shots.take("timers");
            }
        }
        assertEquals(0, clock.timers().size());
        assertEquals(3, clock.alarms().size());
        var tomorrow = phone.calendar.on(java.time.LocalDate.now().plusDays(1));
        assertEquals(java.util.List.of(java.time.LocalTime.of(15, 0)), tomorrow.stream().map(one -> one.start().toLocalTime()).toList());
        assertEquals(java.util.Set.of("Call Noor", "Feed the cows"), new java.util.HashSet<>(phone.reminders.in(Reminders.Smart.SCHEDULED).stream().map(one -> one.title).toList()));
        phone.siri.stop();
        phone.siri.ask("Start the stopwatch");
        assertTrue(clock.runs());
        shots.finger.pause(400);
        assertEquals(App.CLOCK, shots.finger.app());
        phone.siri.ask("Stop the stopwatch");
        assertFalse(clock.runs());
        phone.siri.stop();
        // Somebody with a name of their own on this phone.
        phone.contacts.add(null, "xX_Dragon_Xx").nickname = "Uncle Bob";
        phone.contacts.changed();
        phone.siri.ask("Text uncle bob dinner is ready");
        assertTrue(phone.siri.text().contains("Uncle Bob") && phone.siri.text().contains("Dinner is ready"), phone.siri.text());
        shots.finger.pause(500);
        shots.take("text");
        phone.siri.ask("no");
        assertFalse(phone.siri.on());
        shots.save();
    }

    private static String number(String said) {
        return Orders.sums(Orders.plain(said)).text();
    }

    @Test
    void does() throws Exception {
        Shots shots = new Shots("siri");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        List<String> said = new ArrayList<>(), questions = new ArrayList<>();
        List<Consumer<Siri.Answer>> waiting = new ArrayList<>();
        phone.siri.voice = new Siri.Voice() {
            @Override
            public void say(String text, float loud) {
                said.add(text);
            }

            @Override
            public void hush() {
            }
        };
        phone.music.speaker = new MusicTest.Quiet();
        phone.siri.knows = (question, to) -> {
            questions.add(question);
            waiting.add(to);
        };
        finger.close();
        // It says what it does before it ever listens.
        phone.siri();
        finger.pause(500);
        assertEquals(Siri.State.WELCOME, phone.siri.state());
        shots.take("welcome");
        finger.click(Canvas.MIDDLE, 106);
        assertTrue(phone.look().meetsSiri);
        finger.pause(300);
        shots.take("no microphone");
        phone.siri.stop();
        phone.look().siri = false;

        for (String[] one : new String[][]{{"Turn on the flashlight", "Flashlight"}, {"turn the flashlight off.", "Flashlight"}, {"Dark mode", "Dark"}, {"Turn off dark mode", "Dark"}, {"Set the volume to 30%", "30"}, {"What's the weather like?", "°"},
            {"What time is it?", "It's"}, {"How much battery do I have left?", "%"}, {"Where am I?", ","}, {"Flip a coin", "s!"}, {"tell me a joke", "?"}, {"Roll a die", ""}, {"What's 12 times 12?", "144"}, {"How much health do I have?", "hearts"}, {"Any new messages?", ""}}) {
            phone.siri.ask(one[0]);
            assertEquals(Siri.State.ANSWERS, phone.siri.state(), one[0]);
            assertTrue(phone.siri.text().contains(one[1]) && !phone.siri.text().contains("ophone."), one[0] + ": " + phone.siri.text());
            System.out.println("LIVE " + one[0] + " -> " + phone.siri.text());
        }
        assertFalse(phone.look().flashlight);
        assertFalse(phone.look().dark);
        assertEquals(0.3F, phone.settings.volume(), 0.01F);
        assertEquals(said.getLast(), phone.siri.text());
        assertEquals(0, questions.size(), "none of that is Google's business");
        phone.siri.stop();
        phone.siri.ask("Open the calculator");
        finger.pause(400);
        assertEquals(App.CALCULATOR, finger.app());
        assertFalse(phone.siri.on());
        phone.siri.ask("open Maps please");
        finger.pause(400);
        assertEquals(App.MAPS, finger.app());
        phone.siri.ask("Go home");
        finger.pause(400);
        assertNull(phone.page());
        phone.siri.ask("play Sweden");
        assertEquals("Sweden", phone.music.song().title());
        phone.music.pause();
        phone.siri.ask("What time is it?");
        finger.pause(500);
        shots.take("time");
        phone.siri.stop();

        // Something for Google.
        phone.siri.ask("how tall is Mount Everest?");
        assertEquals(Siri.State.THINKS, phone.siri.state());
        finger.pause(400);
        shots.take("thinking");
        waiting.getFirst().accept(new Siri.Answer(Siri.Kind.AI, "Mount Everest is 29,031.7 feet (8,848.86 meters) tall. That's its height above sea level, which makes it the highest mountain on Earth. China and Nepal measured it together in 2020.", null));
        finger.pause(500);
        assertEquals(Siri.State.ANSWERS, phone.siri.state());
        assertTrue(said.getLast().startsWith("Mount Everest"));
        shots.take("answer");
        shots.large("siri-answer");
        // Whoever has asked something else in the meantime doesn't get the old answer.
        phone.siri.ask("who invented the piano?");
        phone.siri.stop();
        waiting.getLast().accept(new Siri.Answer(Siri.Kind.AI, "Bartolomeo Cristofori", null));
        finger.pause(200);
        assertFalse(phone.siri.on());
        phone.look().airplane = true;
        phone.siri.ask("who invented the piano?");
        assertEquals(Siri.State.ANSWERS, phone.siri.state());
        assertEquals(2, questions.size());
        phone.look().airplane = false;
        phone.siri.stop();

        // On the lock screen, and with nothing but the orb and what's being said.
        finger.lock();
        finger.pause(400);
        phone.siri.sound = to -> () -> {
        };
        phone.siri.show("What's the weather like today");
        finger.pause(500);
        assertTrue(phone.locked());
        shots.take("listening");
        phone.siri.ask("What's the weather like today?");
        finger.pause(500);
        shots.take("weather");
        assertTrue(phone.locked(), "it answers without unlocking");
        phone.siri.ask("open notes");
        finger.pause(400);
        assertEquals(App.NOTES, finger.app());
        assertFalse(phone.locked());
        shots.save();
    }
}
