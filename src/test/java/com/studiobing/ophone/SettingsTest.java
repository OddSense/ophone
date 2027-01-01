package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {
    @Test
    void remembers() throws Exception {
        Path file = Files.createTempDirectory("ophone-settings").resolve("config/ophone.json");
        Settings one = new Settings(file);
        assertEquals(0.6F, one.volume());
        one.volume(9);
        one.muted(true);
        one.linked(Site.TIKTOK, true);
        one.skip(Site.YOUTUBE);
        Settings two = new Settings(file);
        assertEquals(1, two.volume());
        assertEquals(0, two.loudness());
        assertTrue(two.linked(Site.TIKTOK) && two.skipped(Site.YOUTUBE) && !two.linked(Site.INSTAGRAM));
        two.volume(0.5F);
        assertEquals(0.25F, two.loudness(), "turning it up or down unmutes");
        two.linked(Site.GOOGLE, true);
        assertTrue(new Settings(file).linked(Site.YOUTUBE), "the same account");
        assertFalse(two.answered(Site.UBEREATS), "somebody who had an older version");
        two.answered(Site.UBEREATS, true);
        assertTrue(new Settings(file).answered(Site.UBEREATS) && !new Settings(file).answered(Site.UBER));
        two.answered(Site.UBEREATS, false);
        assertFalse(new Settings(file).answered(Site.UBEREATS));
        two.wallpaper("a.png");
        two.quiet(true);
        two.alerts(Site.DISCORD, false);
        Settings three = new Settings(file);
        assertTrue(three.quiet() && !three.alerts(Site.DISCORD) && three.alerts(Site.VOICE) && "a.png".equals(three.wallpaper()));
        assertNull(three.allowed(Site.DISCORD, Web.Wish.CAMERA), "nobody has been asked");
        three.allow(Site.DISCORD, Web.Wish.CAMERA, true);
        three.allow(Site.DISCORD, Web.Wish.MICROPHONE, false);
        three.fahrenheit(true);
        Settings four = new Settings(file);
        assertEquals(true, four.allowed(Site.DISCORD, Web.Wish.CAMERA));
        assertEquals(false, four.allowed(Site.DISCORD, Web.Wish.MICROPHONE));
        assertNull(four.allowed(Site.GOOGLE, Web.Wish.CAMERA));
        assertTrue(four.fahrenheit());
        four.fahrenheit(false);
        assertFalse(new Settings(file).fahrenheit());
        for (String broken : new String[]{"", "{", "[]", "{\"linked\":null,\"answered\":null,\"microphone\":null,\"camera\":{\"MYSPACE\":true}}", "{\"linked\":[\"MYSPACE\"],\"volume\":-4}"}) {
            Files.writeString(file, broken);
            Settings back = new Settings(file);
            assertFalse(back.linked(Site.TIKTOK));
            assertNull(back.allowed(Site.DISCORD, Web.Wish.CAMERA));
            back.linked(Site.TIKTOK, true);
            assertTrue(new Settings(file).linked(Site.TIKTOK), broken);
        }
    }

    /** From when it was called something else. */
    @Test
    void takesOverTheOldOnes() throws Exception {
        Path folder = Files.createTempDirectory("ophone-before");
        Files.writeString(folder.resolve("doomphone.json"), "{\"volume\":3,\"muted\":false,\"linked\":[\"YOUTUBE\"],\"skipped\":[\"INSTAGRAM\"]}");
        Settings settings = new Settings(folder.resolve("ophone.json"));
        assertEquals(0.3F, settings.volume());
        assertTrue(settings.linked(Site.YOUTUBE) && settings.skipped(Site.INSTAGRAM) && settings.alerts(Site.DISCORD) && settings.alerts(Site.VOICE));
        assertFalse(Files.exists(folder.resolve("doomphone.json")));
    }
}
