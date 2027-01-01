package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two whole phones on a server that has oPhone. Somebody made up talks into both of them, nobody hears anything, and calls ring without a browser. */
final class Pair implements AutoCloseable {
    /** One of the two. What it sends waits until the next step. */
    static final class One implements Handoff.Wire {
        final Phone phone;
        final String name;
        final MemosTest.Talk talk = new MemosTest.Talk();
        final MusicTest.Quiet quiet = new MusicTest.Quiet();
        private final Deque<Runnable> way = new ArrayDeque<>();
        One other;
        /** Whether they're on the same server, and whether it's a phone from before anybody could say anything. */
        boolean here = true, old;
        int sent;

        private One(Phone phone, String name, CallsTest.World world) throws Exception {
            this.phone = phone;
            this.name = name;
            phone.chats.hands(this);
            phone.voices.recorder.microphone = phone.memos.recorder.microphone = talk;
            phone.music.speaker = quiet;
            phone.carrier = new Talking.Carrier() {
                @Override
                public boolean reaches(String player) {
                    return false;
                }

                @Override
                public void carry(String player, byte[] what) {
                }
            };
            // The other one isn't in the game's list of players, as the player of this test is somebody else.
            phone.lines.post = new Lines.Post() {
                @Override
                public boolean reaches(String player) {
                    return One.this.reaches(player);
                }

                @Override
                public boolean straight(String player) {
                    return true;
                }

                @Override
                public void straight(String player, String text) {
                    phone.chats.handoff.tell(player, text, new byte[0]);
                }

                @Override
                public void whisper(String player, List<String> texts) {
                    throw new AssertionError("nothing goes into the chat");
                }
            };
            var field = Calls.class.getDeclaredField("line");
            field.setAccessible(true);
            Object real = field.get(phone.calls);
            CallsTest.Side wires = new CallsTest.Side(world, name);
            TestWorld.putAny(Calls.class, phone.calls, "line", Proxy.newProxyInstance(Pair.class.getClassLoader(), new Class[]{Calls.Line.class}, (proxy, method, all) -> {
                if (method.getName().equals("open")) return wires.open((Calls.Ear) all[0]);
                if (method.getName().equals("trouble")) return null;
                method.setAccessible(true);
                return method.invoke(real, all);
            }));
        }

        @Override
        public boolean reaches(String player) {
            return here && player.equals(other.name);
        }

        @Override
        public void send(String player, byte[] what) {
            assertTrue(what.length <= Relay.Pass.LARGEST);
            sent += what.length;
            way.add(() -> {
                // It doesn't know that start.
                if (other.old && what[0] == 5) return;
                other.phone.chats.handoff.hear(name, what);
            });
        }

        Chats.Talk talk() {
            return phone.chats.talk(other.name);
        }

        Chats.Line last() {
            return talk().lines.getLast();
        }

        private void step() {
            for (int i = way.size(); i > 0; i--) way.poll().run();
            phone.chats.handoff.tick();
            phone.calls.tick();
            phone.voices.tick(true, phone.calls.busy(), 1);
            phone.beep.tick(true);
            phone.voicemail.tick(MinecraftClient.getInstance());
            if (phone.memos.player.tape() != null) phone.memos.tick(true, false, 1);
        }
    }

    final Shots shots;
    final Finger finger;
    final Phone phone;
    final One me, kai;
    private long stepped;

    Pair(String name) throws Exception {
        shots = new Shots(name);
        finger = shots.finger;
        phone = shots.phone;
        Path folder = shots.folder.resolve("second"), photos = folder.resolve("photos");
        Files.createDirectories(photos);
        Settings settings = new Settings(folder.resolve("ophone.json"));
        CallsTest.World world = new CallsTest.World();
        me = new One(phone, "Alex", world);
        kai = new One(new Phone(settings, new com.studiobing.ophone.web.Web(folder, settings, List.of()), new Photos(photos), new PictureTest.CallsPictures()), "Kai", world);
        me.other = kai;
        kai.other = me;
        phone.contacts.add(UUID.nameUUIDFromBytes("Kai".getBytes()), "Kai");
        kai.phone.contacts.add(UUID.nameUUIDFromBytes("Alex".getBytes()), "Alex");
        phone.look().calls = kai.phone.look().calls = true;
        phone.look().invited = true;
        phone.chats.phones.knows("Kai", true);
        kai.phone.chats.phones.knows("Alex", true);
    }

    /** A tick of the game for both, if it's time for one. */
    private void step() {
        long now = System.nanoTime();
        if (now - stepped < 50_000_000) return;
        stepped = now;
        me.step();
        kai.step();
    }

    /** That many ticks right now. */
    void ticks(int count) {
        for (int i = 0; i < count; i++) {
            me.step();
            kai.step();
        }
    }

    void until(String what, BooleanSupplier done) throws Exception {
        finger.until(what, 25, () -> {
            step();
            return done.getAsBoolean();
        });
    }

    void pause(int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        until("time passes", () -> System.nanoTime() > end);
    }

    /** Lets time pass while this player says something. */
    void talks(double seconds) throws Exception {
        for (int i = 0; i < Math.round(seconds * 25); i++) {
            me.talk.say(0.04);
            pause(40);
        }
    }

    @Override
    public void close() throws Exception {
        kai.phone.web.close();
        shots.close();
    }
}
