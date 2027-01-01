package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Which iPhone somebody has gets to everybody else, on servers with oPhone and on those without. */
class WearTest {
    @Test
    void numbers() {
        Set<Integer> all = new HashSet<>();
        for (Handset what : Handset.values()) {
            for (Finish finish : Finish.values()) {
                for (boolean open : what.folds() ? new boolean[]{false, true} : new boolean[]{false}) {
                    Look look = new Look();
                    look.handset = what;
                    look.shade = finish;
                    look.opened = open;
                    int number = Wear.number(look);
                    assertEquals(number, number & Wear.ALL);
                    assertTrue(all.add(number), what + " " + finish + " is the same as another one");
                    Wear wear = Wear.of(number);
                    assertEquals(what, wear.what());
                    assertEquals(open, wear.open());
                    assertEquals(finish, wear.finish());
                    assertEquals(Wear.of(look), wear);
                    // Without oPhone on the server, the mark says it: first the color, then the model, and then what the color is exactly.
                    assertEquals(number, sent(number));
                    // A phone from before only looks at the first parts of it, and still finds the right model in a color that's much like it.
                    Wear before = Wear.of(number & (1 << Wear.BITS) - 1);
                    assertEquals(what, before.what());
                    assertTrue(far(before.finish(), finish) < 130, what + " " + finish + " looks like " + before.finish());
                }
            }
        }
        assertEquals(Finish.values().length, new HashSet<>(List.of(Finish.LIST)).size(), "every color can be chosen");
        assertEquals(Finish.values().length, Finish.LIST.length);
        assertTrue(Finish.values().length < 1 << Wear.TINT);
        // Those who never changed anything still say what they always did.
        assertTrue(Wear.number(new Look()) < 16);
        // From a phone that knows more of them.
        assertEquals(Handset.PRO_16, Wear.of(31 << Wear.PLAIN | 3).what());
    }

    private static double far(Finish one, Finish other) {
        int red = (one.back >> 16 & 255) - (other.back >> 16 & 255), green = (one.back >> 8 & 255) - (other.back >> 8 & 255), blue = (one.back & 255) - (other.back & 255);
        return Math.sqrt(red * red + green * green + blue * blue);
    }

    /** What was chosen before every color was for every model. */
    @Test
    void before() {
        com.google.gson.Gson gson = new com.google.gson.Gson();
        assertEquals(Finish.OCEAN_BLUE, gson.fromJson("{\"handset\":\"THIRTEEN\",\"finish\":2,\"body\":\"RED\"}", Look.class).mended().finish());
        assertEquals(Finish.RED, gson.fromJson("{\"handset\":\"THIRTEEN\",\"finish\":-1,\"body\":\"RED\"}", Look.class).mended().finish());
        assertEquals(Finish.TITANIUM, gson.fromJson("{}", Look.class).mended().finish());
        // And it stays that way.
        Look look = gson.fromJson("{\"handset\":\"DUO\",\"finish\":1}", Look.class).mended();
        look.shade = Finish.LIME;
        assertEquals(Finish.LIME, gson.fromJson(gson.toJson(look), Look.class).mended().finish());
    }

    private static int sent(int number) {
        Signals mine = new Signals(), theirs = new Signals();
        UUID who = UUID.randomUUID();
        mine.tick(true, number);
        for (int tick = 0; tick < Signals.EVERY; tick++) {
            mine.tick(true, number);
            theirs.next();
            theirs.see(who, mine.marked());
        }
        Signals.State state = theirs.of(who);
        assertNotNull(state);
        assertTrue(state.out());
        return state.body();
    }

    /** Whenever it's opened or closed, others know it a few seconds later. */
    @Test
    void soon() {
        Look look = new Look();
        look.handset = Handset.DUO;
        int closed = Wear.number(look);
        look.opened = true;
        int open = Wear.number(look);
        int most = 0;
        for (int late = 0; late < 3; late++) {
            for (int after = 1; after < 2 * Signals.EVERY; after += 7) {
                java.util.Random random = new java.util.Random(after);
                Signals mine = new Signals(), theirs = new Signals();
                UUID who = UUID.randomUUID();
                int arrives = -1, right = -1;
                boolean seen = true, going = true;
                for (int tick = 0; tick < after + 2 * Signals.EVERY; tick++) {
                    if (mine.tick(true, tick < after ? closed : open)) {
                        going = mine.marked();
                        arrives = late == 0 ? 0 : random.nextInt(late + 1);
                    }
                    if (arrives-- == 0) seen = going;
                    theirs.next();
                    theirs.see(who, seen);
                    Signals.State state = theirs.of(who);
                    boolean good = state != null && state.body() == open;
                    if (good && right < 0) right = tick;
                    if (!good && tick > after) right = -1;
                }
                assertTrue(right >= 0, "never after " + after + " with " + late);
                most = Math.max(most, right - after);
            }
        }
        System.out.println("SOON " + most + " ticks at most");
        assertTrue(most < 240, "" + most);
    }

    /** Somebody else's opens in a moment, and not at once. */
    @Test
    void opens() throws Exception {
        Signals theirs = new Signals();
        UUID who = UUID.randomUUID();
        assertEquals(0, theirs.open(who, false));
        Thread.sleep(20);
        float first = theirs.open(who, true);
        assertTrue(first > 0 && first < 0.5F, "" + first);
        for (int i = 0; i < 60; i++) {
            Thread.sleep(25);
            float next = theirs.open(who, true);
            assertTrue(next >= first);
            first = next;
        }
        assertEquals(1, first);
        theirs.clear();
        assertEquals(1, theirs.open(who, true), "nobody saw it closed");
    }
}
