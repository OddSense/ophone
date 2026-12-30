package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.CubitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

/** Everywhere that a live can be found. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class LiveFindTest {
    /** Whoever is live can be found at home, in their profile, and in messages, and somebody decides about reports. */
    @Test
    void finds() throws Exception {
        try (CubitPageTest.Scene scene = new CubitPageTest.Scene("live-find", CubitTest.BOSS)) {
            Feed feed = scene.feed;
            Finger finger = scene.finger;
            Shots shots = scene.shots;
            Phone phone = scene.phone;
            phone.look().cubit = true;
            String[] names = {"Alex", "Milo", "Zuri", "Noor", "Efe"};
            CubitTest.Someone[] all = new CubitTest.Someone[names.length];
            for (int i = 0; i < names.length; i++) all[i] = scene.other(names[i]);
            scene.until("connected", () -> feed.cubit.connected() && java.util.Arrays.stream(all).allMatch(one -> one.cubit.connected()));
            feed.follow(all[2].account.id(), true);
            // Somebody who's followed goes live while the phone shows something else.
            all[2].cubit.go("z", "Ice spikes");
            scene.until("told", () -> phone.notices.banner() != null);
            scene.wait(500);
            shots.take("told");
            assertEquals("Zuri is live", phone.notices.banner().text());
            phone.notices.hide();
            finger.icon(App.CUBIT);
            all[0].cubit.go("a", "Castle tour");
            scene.until("two", () -> feed.lives().size() == 2);
            assertEquals(all[2].account.id(), feed.lives().getFirst().player(), "the ones who are followed come first");
            scene.wait(400);
            shots.take("two of them");
            all[1].cubit.go("m", "");
            all[3].cubit.go("n", "Speedrun practice");
            all[4].cubit.go("e", "Farming");
            scene.until("five", () -> feed.lives().size() == 5);
            scene.wait(400);
            shots.take("five of them");
            shots.large("five");
            finger.click(Canvas.RIGHT - 10, Canvas.LARGE + 22);
            scene.wait(500);
            shots.take("all of them");
            scene.page().person(all[0].account.id());
            scene.wait(600);
            shots.take("in the profile");
            shots.large("profile");

            // In a message.
            Bit live = feed.live(all[0].account.id());
            String link = feed.link(live);
            assertArrayEquals(new String[]{"Alex", live.id(), "live"}, Feed.linked(link));
            phone.chats.talk("Kai");
            phone.open(App.MESSAGES);
            phone.talk("Kai");
            phone.chats.heard(net.minecraft.text.Text.literal("Kai whispers to you: hi"));
            phone.chats.heard(net.minecraft.text.Text.literal("Kai whispers to you: " + link));
            scene.wait(700);
            shots.take("in a message");
            shots.large("message");

            // Three reports, and it's gone for everybody until somebody has decided.
            for (int i = 1; i < 4; i++) all[i].cubit.say(Bit.Kind.REPORT, live.id(), null, true, "live rude");
            phone.open(App.CUBIT);
            scene.until("reported", () -> feed.reported(live.id()) == 3);
            assertNull(feed.live(all[0].account.id()));
            assertTrue(feed.judged().contains(live));
            scene.page().go(new ReviewView(scene.page()));
            scene.wait(700);
            shots.take("to decide about");
            shots.large("review");
            assertTrue(feed.unknown().isEmpty());
            all[0].cubit.over();
            scene.until("it's over", () -> feed.judged().isEmpty());
            assertTrue(feed.unknown().isEmpty(), "there's nothing left to decide about");
        }
    }
}
