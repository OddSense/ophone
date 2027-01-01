package com.studiobing.ophone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which microphone the phone uses. Nothing in here opens one. */
class MicrophonesTest {
    private static final Microphones.Finder REAL = Microphones.finder;

    @AfterEach
    void back() {
        Microphones.finder = REAL;
        Microphones.chosen = null;
        com.studiobing.ophone.web.Web.microphone = "";
    }

    private static void has(String... names) throws InterruptedException {
        Map<String, javax.sound.sampled.Mixer.Info> all = new LinkedHashMap<>();
        for (String name : names) all.put(name, null);
        Microphones.finder = () -> all;
        Microphones.look();
        for (int i = 0; i < 100 && !Microphones.names().equals(List.of(names)); i++) Thread.sleep(10);
    }

    @Test
    void names() {
        for (String usual : List.of("Default Audio Device", "default [default]", "Primary Sound Capture Driver")) assertTrue(Microphones.usual(usual), usual);
        for (String real : List.of("MacBook Air Microphone", "Microphone (USB Audio)", "Defaultish")) assertFalse(Microphones.usual(real), real);
        assertEquals("Microphone (USB Audio)", Microphones.name("Microphone (USB Audio)", "Direct Audio Device: DirectSound Capture"));
        assertEquals("HDA Intel PCH ALC295 Analog", Microphones.name("PCH [plughw:0,0]", "Direct Audio Device: HDA Intel PCH, ALC295 Analog, ALC295 Analog"));
    }

    @Test
    void looksWithoutListening() {
        // The real ones, whose names are nobody's business.
        System.out.println("LIVE this computer has " + REAL.find().size() + " microphones");
        Microphones.chosen = "one that isn't there";
        assertNull(Microphones.get());
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void inTheSettings() throws Exception {
        has("Studio Microphone", "Headset", "Built-in Microphone");
        Shots shots = new Shots("microphone");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        phone.open(App.SETTINGS);
        Class<?> part = Class.forName("com.studiobing.ophone.SettingsPage$Part");
        var jump = SettingsPage.class.getDeclaredMethod("jump", part);
        jump.setAccessible(true);
        for (Object one : part.getEnumConstants()) if (one.toString().equals("SOUNDS")) jump.invoke(phone.page(), one);
        finger.pause(500);
        shots.take("sounds");
        float first = Canvas.LIST + 3 + 6.4F + 2 * Rows.ROW + 5;
        finger.click(Canvas.MIDDLE, first + Rows.ROW / 2);
        finger.pause(500);
        shots.take("ringtones");
        finger.click(Canvas.MIDDLE, Canvas.LIST + 3 + Rows.ROW * 2.5F);
        assertEquals(Tones.rings().get(2).name(), phone.look().ring);
        shots.take("another one");
        phone.back();
        finger.pause(500);
        finger.click(Canvas.MIDDLE, first + Rows.ROW * 1.5F);
        finger.pause(500);
        shots.take("alerts");
        phone.back();
        finger.pause(500);
        finger.click(Canvas.MIDDLE, first + Rows.ROW * 2.5F + 5);
        finger.pause(500);
        shots.take("microphones");
        finger.click(Canvas.MIDDLE, Canvas.LIST + 3 + Rows.ROW + 5 + Rows.ROW * 1.5F);
        assertEquals("Headset", phone.look().microphone);
        assertEquals("Headset", Microphones.chosen);
        assertEquals("Headset", com.studiobing.ophone.web.Web.microphone);
        shots.take("the headset");
        has("Studio Microphone", "Built-in Microphone");
        shots.take("unplugged");
        finger.click(Canvas.MIDDLE, Canvas.LIST + 3 + Rows.ROW / 2);
        assertNull(phone.look().microphone);
        assertEquals("", com.studiobing.ophone.web.Web.microphone);
        phone.back();
        finger.pause(500);
        shots.take("back");
        shots.close();
    }
}
