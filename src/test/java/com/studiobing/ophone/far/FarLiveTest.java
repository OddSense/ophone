package com.studiobing.ophone.far;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.studiobing.ophone.far.Side.until;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A few letters and one made-up photo over the real relays, from two made-up players that exist only for this. Only with -Prelays, because it leaves this computer. */
class FarLiveTest {
    @Test
    void real() throws Exception {
        assumeTrue(System.getProperty("relays") != null);
        byte[] photo = new byte[180_000];
        new Random().nextBytes(photo);
        Path folder = Files.createTempDirectory("ophone-far"), file = Files.write(folder.resolve("a.jpg"), photo);
        try (Side one = new Side(new TestAccount(UUID.randomUUID(), "test_a")); Side two = new Side(new TestAccount(UUID.randomUUID(), "test_b"))) {
            one.knows(two);
            two.knows(one);
            until("both are connected", () -> one.far.connected() && two.far.connected());
            Thread.sleep(3000);
            long since = System.nanoTime();
            Letter hello = one.far.text(two.id(), "hello", null);
            until("it has arrived", () -> one.states.get(hello.id()) == Far.State.ARRIVED);
            System.out.println("LIVE hello and back in " + (System.nanoTime() - since) / 1_000_000 + " ms");
            assertEquals(List.of("hello"), two.texts());
            two.close();
            Letter later = one.far.text(two.id(), "hello again", null);
            until("it's kept", () -> one.states.get(later.id()) == Far.State.SENT);
            two.open();
            until("it has arrived", () -> one.states.get(later.id()) == Far.State.ARRIVED);
            since = System.nanoTime();
            two.letters.clear();
            one.far.parcel(two.id(), file, Letter.Parcel.Sort.PHOTO, 3, 4, 0, new byte[0]);
            until("the photo's letter is there", () -> !two.letters.isEmpty());
            Boolean[] done = {null};
            two.far.fetch(two.letters.getFirst(), folder.resolve("b.jpg"), fine -> done[0] = fine);
            until("the photo is there", () -> done[0] != null);
            System.out.println("LIVE photo in " + (System.nanoTime() - since) / 1_000_000 + " ms, from " + two.letters.getFirst().parcel().places().stream().map(place -> place.split("/")[2]).toList());
            assertArrayEquals(photo, Files.readAllBytes(folder.resolve("b.jpg")));
            // Long enough to take the photo away again.
            Thread.sleep(6000);
        }
    }
}
