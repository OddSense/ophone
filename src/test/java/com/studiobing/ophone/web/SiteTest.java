package com.studiobing.ophone.web;

import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the phone knows about its sites, without opening any. */
class SiteTest {
    @Test
    void everySiteHasASafeAddress() {
        for (Site site : Site.values()) {
            for (String address : new String[]{site.start(false), site.start(true), site.signIn}) {
                assertEquals("https", URI.create(address).getScheme(), address);
            }
            assertTrue(site.places.stream().allMatch(place -> place.startsWith("https://") && !place.endsWith("/")), site.id);
            assertFalse(site.needsAccount() && !site.hasAccounts(), site.id);
        }
    }

    @Test
    void onlyGamesAndEditorsLieDown() {
        assertTrue(Site.GEOMETRY.sideways(Site.GEOMETRY.start(false)));
        assertFalse(Site.GEOMETRY.sideways("https://store.steampowered.com/app/322170"));
        assertTrue(Site.CAPCUT.sideways("https://www.capcut.com/login"));
        for (Site site : List.of(Site.YOUTUBE, Site.DISCORD, Site.GOOGLE, Site.ROBLOX, Site.NETFLIX)) assertFalse(site.sideways(site.start(true)), site.id);
    }

    @Test
    void phonesAndComputers() {
        for (Site site : List.of(Site.SNAPCHAT, Site.TUBI, Site.ROBLOX, Site.CAPCUT)) assertTrue(site.computer(false) && site.computer(true), site.id);
        for (Site site : List.of(Site.DISCORD, Site.NETFLIX, Site.TIKTOK)) assertTrue(!site.computer(false) && site.computer(true), site.id);
        for (Site site : List.of(Site.YOUTUBE, Site.PLUTO, Site.GEOMETRY, Site.AMAZON)) assertFalse(site.computer(true), site.id);
    }

    @Test
    void kindsOfFiles() {
        Web.Wants any = new Web.Wants(Web.Wants.kinds(""), false), pictures = new Web.Wants(Web.Wants.kinds("image/png, image/jpeg,image/jpg"), true), films = new Web.Wants(Web.Wants.kinds(" .MOV , video/*"), false);
        assertTrue(any.pictures() && any.videos());
        assertTrue(pictures.pictures() && !pictures.videos());
        assertTrue(films.videos() && !films.pictures() && films.takes("", ".mov"));
        assertTrue(new Web.Wants(List.of("*/*"), false).videos());
        assertFalse(films.takes("audio/mpeg", ".mp3"));
    }

    @Test
    void keysHaveTheirNames() {
        assertEquals(new Keys.Named("KeyW", "w", 87), Keys.of(GLFW.GLFW_KEY_W, false));
        assertEquals(new Keys.Named("KeyW", "W", 87), Keys.of(GLFW.GLFW_KEY_W, true));
        assertEquals(new Keys.Named("Digit7", "7", 55), Keys.of(GLFW.GLFW_KEY_7, false));
        assertEquals(new Keys.Named("F5", "F5", 116), Keys.of(GLFW.GLFW_KEY_F5, false));
        assertEquals(" ", Keys.of(GLFW.GLFW_KEY_SPACE, false).letter());
        assertEquals("", Keys.of(GLFW.GLFW_KEY_UP, false).letter());
        assertNull(Keys.of(GLFW.GLFW_KEY_UNKNOWN, false));
    }
}
