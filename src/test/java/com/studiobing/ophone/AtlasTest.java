package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtlasTest {
    /** Goes to every place once, and to the near ones first. */
    @Test
    void spiral() {
        Set<Long> seen = new HashSet<>();
        int before = 0;
        for (int i = 0; i < 33 * 33; i++) {
            int[] at = Atlas.spiral(i);
            int ring = Math.max(Math.abs(at[0]), Math.abs(at[1]));
            assertTrue(ring >= before && ring <= 16, i + " is at " + at[0] + ", " + at[1]);
            before = ring;
            assertTrue(seen.add((long) at[0] << 32 | at[1] & 0xFFFFFFFFL), "twice: " + i);
        }
        assertEquals(33 * 33, seen.size());
    }

    @Test
    void folders() {
        assertEquals("server_play.example.com_25565", OPhone.clean("server_play.example.com:25565"));
        assertEquals("world_My World", OPhone.clean("world_My World"));
        assertTrue(!OPhone.clean("server_../../etc").contains("/"));
    }
}
