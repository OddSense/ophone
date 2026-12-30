package com.studiobing.ophone.web;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.*;

/** A live from one hidden browser to another one on this computer. The voice is made up, nobody hears it, and no microphone is ever opened. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class BroadcastTest {
    private static final int WIDE = 480, HIGH = 1040;

    private static final class Side implements Broadcast.Ear {
        final Path folder;
        final Broadcast live;
        final Map<Integer, byte[]> pieces = new ConcurrentSkipListMap<>();
        final Map<Integer, Long> when = new ConcurrentSkipListMap<>();
        /** Which second each picture is from, and when it came. */
        final List<long[]> seen = new CopyOnWriteArrayList<>();
        volatile Boolean microphone;
        volatile boolean broken;
        volatile byte[] last;

        Side(String name) throws Exception {
            folder = ChromeTest.folder(name);
            live = new Broadcast(folder, TelephoneTest.MADE_UP, this);
        }

        @Override
        public void piece(int number, int milliseconds, byte[] what) {
            assertEquals(4000, milliseconds);
            when.put(number, System.nanoTime());
            pieces.put(number, what);
        }

        @Override
        public void picture(byte[] jpeg) {
            last = jpeg;
            seen.add(new long[]{second(jpeg), System.nanoTime() / 1_000_000});
        }

        @Override
        public void microphone(boolean there) {
            microphone = there;
        }

        @Override
        public void broken() {
            broken = true;
        }
    }

    /** The time is on it as light and dark fields, a quarter of a second each. */
    private static byte[] frame(long time) throws Exception {
        BufferedImage image = new BufferedImage(WIDE, HIGH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(40, 90, 160));
        g.fillRect(0, 0, WIDE, HIGH);
        g.setColor(new Color(220, 120, 40));
        g.fillOval((int) (time / 6 % WIDE) - 60, 500, 120, 120);
        for (int i = 0; i < 8; i++) {
            g.setColor((time / 250 >> i & 1) == 1 ? Color.WHITE : Color.BLACK);
            g.fillRect(i * 60, 0, 60, 60);
        }
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    private static long second(byte[] jpeg) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(jpeg));
            assertEquals(WIDE, image.getWidth());
            assertEquals(HIGH, image.getHeight());
            int time = 0;
            for (int i = 0; i < 8; i++) if (new Color(image.getRGB(i * 60 + 30, 30)).getGreen() > 128) time |= 1 << i;
            return time * 250L;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void fromOneToTheOther() throws Exception {
        Side host = new Side("live-host"), guest = new Side("live-guest");
        try {
            long begins = System.nanoTime();
            host.live.begin(WIDE, HIGH, 20, 750_000);
            host.live.facts();
            System.out.printf("LIVE ready after %d ms%n", (System.nanoTime() - begins) / 1_000_000);
            long start = System.nanoTime(), sounds = 0;
            host.live.listen();
            Thread bringing = null;
            int given = 0;
            boolean muted = false, rested = false, back = false;
            Double level = null;
            while (true) {
                long time = (System.nanoTime() - start) / 1_000_000;
                if (time > 27_000) break;
                if (time > 13_500 && !rested) {
                    host.live.rest(true);
                    rested = true;
                }
                if (time > 20_500 && !back) {
                    host.live.rest(false);
                    back = true;
                }
                if (!rested || back) host.live.show(frame(time), time);
                // A tone from the game, a second at a time and a little late.
                while (time > sounds + 1250) {
                    short[] some = new short[44_100 * 2];
                    for (int i = 0; i < 44_100; i++) some[i * 2] = some[i * 2 + 1] = (short) (6000 * Math.sin((sounds * 44.1 + i) * 2 * Math.PI * 440 / 44_100));
                    host.live.sound(sounds, 1000, sounds >= 8000 && sounds < 10_000 ? null : some);
                    sounds += 1000;
                }
                for (int number : host.pieces.keySet()) if (number >= given) {
                    guest.live.take(host.pieces.get(number));
                    given = number + 1;
                }
                if (level == null && time > 9000) level = guest.live.level();
                Thread.sleep(35);
            }
            assertFalse(host.broken || guest.broken);
            assertEquals(Boolean.TRUE, host.microphone);
            JsonObject facts = host.live.facts();
            System.out.println("LIVE " + facts + " loud " + level);
            host.pieces.forEach((number, piece) -> System.out.printf("LIVE piece %d has %d KB and was done %d ms after its end%n", number, piece.length / 1024, (host.when.get(number) - start) / 1_000_000 - (number + 1) * 4000L));
            assertTrue(host.pieces.keySet().containsAll(List.of(0, 1, 2, 3, 5)), host.pieces.keySet().toString());
            assertFalse(host.pieces.containsKey(4), "nobody sees or hears anything of a break");
            for (int number : host.pieces.keySet()) assertTrue(host.pieces.get(number).length < 700_000);
            assertTrue(level > 0.02, "it can be heard");

            // In their order, as fast as they were, and never far behind.
            until("the end is there", 15, () -> !guest.seen.isEmpty() && guest.seen.getLast()[0] > 22_000);
            long before = -1, most = 0;
            for (long[] one : guest.seen) {
                assertTrue(one[0] >= before, "never back");
                before = one[0];
                most = Math.max(most, one[1] - start / 1_000_000 - one[0]);
            }
            long early = guest.seen.stream().filter(one -> one[0] >= 2000 && one[0] < 12_000).count();
            System.out.printf("LIVE %d pictures in ten seconds, at most %d ms behind%n", early, most);
            assertTrue(early > 120, "smooth: " + early);
            assertTrue(most < 9000, "behind by " + most);
            long[] a = guest.seen.stream().filter(one -> one[0] == 4000).findFirst().orElseThrow(), b = guest.seen.stream().filter(one -> one[0] == 12_000).findFirst().orElseThrow();
            assertEquals(8000, b[1] - a[1], 700, "as fast as it was");
            // Whatever it is that somebody sends.
            guest.live.take(new byte[]{1, 2, 3});
            guest.live.take(new byte[500]);
            byte[] cut = java.util.Arrays.copyOf(host.pieces.get(0), 9000);
            guest.live.take(cut);
            guest.live.facts();
            assertFalse(guest.broken);
        } finally {
            host.live.close();
            guest.live.close();
        }
        for (Side side : List.of(host, guest)) until("its browser is gone", 10, () -> ProcessHandle.allProcesses().noneMatch(p -> p.info().commandLine().orElse("").contains(side.folder.toString())));
    }
}
