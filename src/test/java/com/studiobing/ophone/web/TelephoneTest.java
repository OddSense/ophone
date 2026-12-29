package com.studiobing.ophone.web;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real calls between two hidden browsers on this computer. The voices are made up, nobody hears them, and no microphone is ever opened. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class TelephoneTest {
    /** Beeps instead of the microphone. */
    static final List<String> MADE_UP = List.of("--use-fake-device-for-media-stream", "--mute-audio");

    private static final class Side implements Telephone.Ear {
        final Path folder;
        final Telephone phone;
        final List<String> said = new CopyOnWriteArrayList<>();
        final List<Telephone.State> states = new CopyOnWriteArrayList<>();
        final AtomicInteger pictures = new AtomicInteger();
        volatile byte[] pack, picture;
        volatile Boolean microphone;
        volatile boolean speaks;

        Side(String name, List<String> servers) throws Exception {
            folder = ChromeTest.folder(name);
            phone = new Telephone(folder, MADE_UP, servers, this);
        }

        /** Another line in the same browser, or in the next one if that has been closed. */
        Side(Side near, boolean again) {
            folder = near.folder;
            phone = again ? new Telephone(folder, MADE_UP, List.of(), this) : near.phone.beside(this);
        }

        @Override
        public void speaks(boolean on) {
            speaks = on;
        }

        @Override
        public void ready(byte[] pack) {
            this.pack = pack;
        }

        @Override
        public void state(Telephone.State state) {
            states.add(state);
        }

        @Override
        public void microphone(boolean there) {
            microphone = there;
        }

        @Override
        public void said(String text) {
            said.add(text);
        }

        @Override
        public void picture(byte[] jpeg) {
            picture = jpeg;
            pictures.incrementAndGet();
        }

        boolean on() {
            return !states.isEmpty() && states.getLast() == Telephone.State.CONNECTED;
        }

        double heard() throws Exception {
            JsonObject facts = phone.facts();
            return facts.has("heard") ? facts.get("heard").getAsDouble() : 0;
        }
    }

    private final List<Side> sides = new ArrayList<>();
    private Side kai, noor;

    private Side side(String name, List<String> servers) throws Exception {
        Side side = new Side(name, servers);
        sides.add(side);
        return side;
    }

    @BeforeEach
    void start() throws Exception {
        kai = side("kai", List.of());
        noor = side("noor", List.of());
    }

    @AfterEach
    void stop() throws Exception {
        for (Side side : sides) side.phone.close();
        for (Side side : sides) until("its browser is gone", 10, () -> ProcessHandle.allProcesses().noneMatch(p -> p.info().commandLine().orElse("").contains(side.folder.toString())));
    }

    private void connect() throws Exception {
        long start = System.nanoTime();
        noor.phone.offer();
        until("the first one's ready", 30, () -> noor.pack != null);
        long rung = System.nanoTime();
        noor.phone.listen();
        kai.phone.answer(noor.pack);
        kai.phone.listen();
        until("the other one's ready", 30, () -> kai.pack != null);
        noor.phone.accept(kai.pack);
        until("they're connected", 20, () -> kai.on() && noor.on());
        System.out.printf("ready after %d ms, connected %d ms later, packs of %d and %d bytes%n", (rung - start) / 1_000_000, (System.nanoTime() - rung) / 1_000_000, noor.pack.length, kai.pack.length);
    }

    static byte[] jpeg(int width, int height, Color color) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, y < height / 2 ? color.getRGB() : 0xFFFFFF);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    @Test
    void talk() throws Exception {
        connect();
        until("both have a microphone", 10, () -> Boolean.TRUE.equals(kai.microphone) && Boolean.TRUE.equals(noor.microphone));
        for (Side side : sides) {
            double before = side.heard();
            Thread.sleep(2500);
            assertTrue(side.heard() > before + 0.0001, "hears the other one: " + side.phone.facts());
        }
        kai.phone.mute(true);
        Thread.sleep(600);
        double silent = noor.heard();
        Thread.sleep(2500);
        assertEquals(silent, noor.heard(), 0.0001, "nothing while the other one's muted");
        kai.phone.mute(false);
        until("it's back", 10, () -> {
            try {
                return noor.heard() > silent + 0.0001;
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });

        kai.phone.tell("{\"cam\":\"off\"} 'quotes' \\ ä 🎈");
        until("it's told", 5, () -> noor.said.size() == 1);
        assertEquals("{\"cam\":\"off\"} 'quotes' \\ ä 🎈", noor.said.getFirst());

        // Pictures from one to the other, as sharp as they are on the phone.
        byte[] red = jpeg(432, 936, Color.RED), blue = jpeg(432, 936, Color.BLUE);
        noor.phone.watch(true);
        kai.phone.wants(true);
        long start = System.nanoTime();
        for (int i = 0; i < 90; i++) {
            kai.phone.show(i < 60 ? red : blue);
            Thread.sleep(66);
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        BufferedImage last = ImageIO.read(new ByteArrayInputStream(noor.picture));
        JsonObject facts = kai.phone.facts();
        System.out.printf("%d of 90 pictures came, %.1f a second, %dx%d, %.0f kilobits a second, %s%n", noor.pictures.get(), noor.pictures.get() / seconds, last.getWidth(), last.getHeight(), facts.get("filmed").getAsLong() * 8 / seconds / 1000, facts);
        assertTrue(noor.pictures.get() > 60, "most of them came: " + noor.pictures.get());
        assertTrue(new Color(last.getRGB(last.getWidth() / 2, last.getHeight() / 4)).getBlue() > 200, "the newest one");
        assertEquals(432 / 936.0, last.getWidth() / (double) last.getHeight(), 0.02);
        noor.phone.watch(false);
        Thread.sleep(300);
        int before = noor.pictures.get();
        for (int i = 0; i < 10; i++) {
            kai.phone.show(red);
            Thread.sleep(66);
        }
        assertEquals(before, noor.pictures.get(), "nobody looks");
    }

    private static void line(Side from, Side to) throws Exception {
        from.phone.offer();
        until("the first one's ready", 30, () -> from.pack != null);
        from.phone.listen();
        to.phone.answer(from.pack);
        to.phone.listen();
        until("the other one's ready", 30, () -> to.pack != null);
        from.phone.accept(to.pack);
        until("they're connected", 20, () -> from.on() && to.on());
    }

    private long browsers(Side side) {
        return ProcessHandle.allProcesses().filter(p -> p.info().commandLine().orElse("").contains("--user-data-dir=" + side.folder) && !p.info().commandLine().orElse("").contains("--type=")).count();
    }

    /** Three of them, everybody with everybody, and one browser for each. */
    @Test
    void several() throws Exception {
        Side efe = side("efe", List.of());
        line(noor, kai);
        Side kaiEfe = new Side(kai, false), efeNoor = new Side(efe, false), noorEfe = new Side(noor, false);
        line(efe, kaiEfe);
        line(efeNoor, noorEfe);
        List<Side> all = List.of(kai, noor, efe, kaiEfe, efeNoor, noorEfe);
        for (Side side : List.of(kai, noor, efe)) assertEquals(1, browsers(side));
        until("everybody has a microphone", 10, () -> all.stream().allMatch(one -> Boolean.TRUE.equals(one.microphone)));
        double[] before = new double[all.size()];
        for (int i = 0; i < before.length; i++) before[i] = all.get(i).heard();
        until("somebody can be seen talking", 10, () -> all.stream().allMatch(one -> one.speaks));
        Thread.sleep(2000);
        for (int i = 0; i < before.length; i++) assertTrue(all.get(i).heard() > before[i] + 0.0001, "line " + i + " hears something");

        // Only one of the others looks at the pictures from here.
        noor.phone.watch(true);
        efe.phone.watch(true);
        kai.phone.wants(true);
        byte[] red = jpeg(336, 448, Color.RED);
        for (int i = 0; i < 30; i++) {
            kai.phone.show(red);
            Thread.sleep(66);
        }
        System.out.printf("%d of 30 pictures came to whoever looks, %d to the other one%n", noor.pictures.get(), efe.pictures.get());
        assertTrue(noor.pictures.get() > 15);
        assertEquals(0, efe.pictures.get());
        kaiEfe.phone.wants(true);
        for (int i = 0; i < 30; i++) {
            kai.phone.show(red);
            Thread.sleep(66);
        }
        assertTrue(efe.pictures.get() > 15, "and now it does: " + efe.pictures.get());

        // Muted for everybody.
        kai.phone.mute(true);
        until("nobody hears anything from there", 10, () -> !noor.speaks && !efe.speaks);
        assertTrue(noorEfe.speaks);
        kai.phone.mute(false);
        until("and then again", 10, () -> noor.speaks && efe.speaks);

        // One line goes, and the others don't notice.
        kai.phone.close();
        noor.phone.close();
        Thread.sleep(1200);
        assertEquals(1, browsers(kai));
        double still = efe.heard(), other = noorEfe.heard();
        Thread.sleep(2000);
        assertTrue(efe.heard() > still + 0.0001 && noorEfe.heard() > other + 0.0001);
        // Nonsense on one of them only ends that one.
        Side wrong = new Side(noorEfe, false);
        wrong.phone.answer(new byte[]{1, 2, 3});
        until("it's refused", 10, () -> wrong.states.contains(Telephone.State.LOST));
        assertTrue(noorEfe.on());
        wrong.phone.close();

        // The last one takes the browser with it, and the next call doesn't have to wait for that.
        kaiEfe.phone.close();
        Side next = new Side(kai, true);
        next.phone.offer();
        long start = System.nanoTime();
        until("there's another browser", 30, () -> next.pack != null);
        System.out.println("called again after " + (System.nanoTime() - start) / 1_000_000 + " ms");
        assertEquals(1, browsers(kai));
        for (Side side : List.of(next, efe, efeNoor, noorEfe)) side.phone.close();
    }

    @Test
    void theOtherOneGoes() throws Exception {
        connect();
        long start = System.nanoTime();
        kai.phone.cut();
        until("that's noticed", 40, () -> !noor.on());
        System.out.println("gone after " + (System.nanoTime() - start) / 1_000_000 + " ms: " + noor.states);
        until("and then it's lost", 60, () -> noor.states.getLast() == Telephone.State.LOST);
        System.out.println("lost after " + (System.nanoTime() - start) / 1_000_000 + " ms: " + noor.states);
    }

    /** Anybody could send anything. */
    @Test
    void nonsense() throws Exception {
        noor.phone.offer();
        until("the first one's ready", 30, () -> noor.pack != null);
        byte[] wrong = noor.pack.clone();
        // A letter of its name that would start a new line.
        wrong[6] = '\n';
        kai.phone.answer(wrong);
        until("it's refused", 10, () -> kai.states.contains(Telephone.State.LOST));
        assertFalse(kai.on());
    }

    /** Asks the internet, but only what this computer looks like from outside. */
    @Test
    void fromOutside() throws Exception {
        Side far = side("far", Telephone.SERVERS);
        far.phone.offer();
        until("it's ready", 30, () -> far.pack != null);
        String own = new String(far.pack, java.nio.charset.StandardCharsets.ISO_8859_1);
        System.out.println("a pack from outside is " + far.pack.length + " bytes with " + (far.pack[5 + 1 + far.pack[5] + 1 + far.pack[5 + 1 + far.pack[5]] + 32] & 255) + " ways");
        assertTrue(own.length() < 200);
    }

    /** What the server does when there's no straight way: something on each computer takes what one browser sends and hands it to the other one. */
    @Test
    void detour() throws Exception {
        noor.phone.offer();
        until("the first one's ready", 30, () -> noor.pack != null);
        // Nothing leads to them.
        kai.phone.answer(alone(noor.pack));
        until("the other one's ready", 30, () -> kai.pack != null);
        noor.phone.accept(alone(kai.pack));
        kai.phone.listen();
        noor.phone.listen();
        String[] own = new String[1];
        kai.phone.own(address -> own[0] = address);
        until("it knows its address", 10, () -> own[0] != null);
        assertFalse(own[0].isEmpty());
        Thread.sleep(1000);
        assertFalse(kai.on());
        InetAddress here = InetAddress.getByName(own[0]);
        try (DatagramSocket one = new DatagramSocket(new InetSocketAddress(here, 0)); DatagramSocket two = new DatagramSocket(new InetSocketAddress(here, 0))) {
            SocketAddress[] at = new SocketAddress[2];
            AtomicInteger count = new AtomicInteger();
            for (int i = 0; i < 2; i++) {
                int me = i;
                Thread.ofVirtual().start(() -> {
                    byte[] room = new byte[2000];
                    while (true) try {
                        DatagramPacket packet = new DatagramPacket(room, room.length);
                        (me == 0 ? one : two).receive(packet);
                        at[me] = packet.getSocketAddress();
                        if (at[1 - me] != null) (me == 0 ? two : one).send(new DatagramPacket(room, packet.getLength(), at[1 - me]));
                        count.incrementAndGet();
                    } catch (Exception e) {
                        return;
                    }
                });
            }
            long start = System.nanoTime();
            kai.phone.detour(own[0], one.getLocalPort());
            noor.phone.detour(own[0], two.getLocalPort());
            until("they're connected", 20, () -> kai.on() && noor.on());
            System.out.println("over the detour after " + (System.nanoTime() - start) / 1_000_000 + " ms, " + count + " packets");
            double before = noor.heard();
            Thread.sleep(2500);
            assertTrue(noor.heard() > before + 0.0001);
            System.out.println(noor.phone.facts() + ", " + count + " packets");
        }
    }

    /** The same without any address in it. */
    private static byte[] alone(byte[] pack) {
        int at = 5;
        at += 1 + pack[at];
        at += 1 + pack[at];
        at += 32;
        byte[] rest = java.util.Arrays.copyOf(pack, at + 1);
        rest[at] = 0;
        return rest;
    }
}
