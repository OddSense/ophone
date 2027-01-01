package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Google Voice from the App Store to a text that arrives. Without the site itself, which wants somebody's account. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class VoiceTest {
    @Test
    void fromTheStore() throws Exception {
        Shots shots = new Shots("voice");
        Phone phone = shots.phone;
        PictureTest.set(phone, Phone.class, "where", Phone.Where.CLOSE);
        PictureTest.set(phone, Phone.class, "locked", false);
        for (String one : new String[]{"lift", "out", "close"}) PictureTest.set(phone, Phone.class, one, 1F);
        assertFalse(phone.has(App.VOICE));
        phone.open(App.VOICE);
        assertEquals(App.STORE, shots.finger.app(), "it isn't there yet");
        shots.finger.pause(500);
        shots.take("in the store");

        phone.home.install(App.VOICE);
        shots.finger.pause(2500);
        phone.open(App.VOICE);
        assertEquals(App.VOICE, shots.finger.app());
        shots.finger.pause(500);
        shots.take("asks for an account");
        phone.home();
        shots.finger.pause(700);
        // What the site would say about a text.
        phone.web.listener.note(Site.VOICE, "(555) 010-0142", "still on for building tonight?", () -> {
        });
        shots.finger.pause(300);
        assertEquals(1, phone.unread(App.VOICE));
        shots.take("a text arrives");

        phone.alerts(App.VOICE, false);
        assertTrue(phone.settings.alerts(Site.DISCORD) && !phone.settings.alerts(Site.VOICE), "each one on its own");
        phone.web.listener.note(Site.VOICE, "(555) 010-0142", "hello?", () -> {
        });
        shots.finger.pause(100);
        assertEquals(1, phone.unread(App.VOICE), "it's off");
        shots.close();
    }
}
