package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two players with a phone each, on the same server or far apart, who hear what the other one's phone says. There's only one game in a test, so it belongs
 * to whoever's turn it is: that one is where their player is, and has their own address book.
 */
final class Couple {
    interface Turn {
        void run() throws Exception;
    }

    final class Side implements Lines.Post {
        final Phone phone;
        final String name;
        final UUID uuid;
        /** Everything it has told somebody on this server, and somebody who's far away. */
        final List<String> said = new ArrayList<>(), wrote = new ArrayList<>();
        private final Deque<Turn> way = new ArrayDeque<>();
        Side other;
        /** Where its player is and looks. */
        double x, y, z;
        float yaw;
        /** Whether the other one's phone can be reached here, and whether the server passes things on. */
        boolean reaches = true, straight = true;
        String server;

        private Side(Phone phone, String name) {
            this.phone = phone;
            this.name = name;
            uuid = UUID.nameUUIDFromBytes(name.getBytes());
            phone.lines.post = this;
            phone.findmy.server = () -> server;
            phone.findmy.copies = text -> copied.add(text);
            phone.findmy.mail = this::mail;
            phone.findmy.pets.caller = heard::add;
            phone.sos.siren = () -> sirens.add(name);
            phone.sos.texts = (to, text) -> texts.add(to + ": " + text);
        }

        private boolean mail(UUID to, String text) {
            wrote.add(text);
            assertTrue(text.length() <= Lines.PART, text);
            if (to.equals(other.uuid)) way.add(() -> other.phone.lines.letter(name, new com.studiobing.ophone.far.Letter("1", System.currentTimeMillis(), uuid, to, com.studiobing.ophone.far.Letter.Kind.SIGN,
                FindMy.TOPIC + " " + text, null, null, List.of())));
            return true;
        }

        @Override
        public boolean reaches(String player) {
            return !apart && reaches && player.equals(other.name);
        }

        @Override
        public boolean straight(String player) {
            return straight;
        }

        @Override
        public void straight(String player, String text) {
            assertTrue(straight);
            tell(text);
        }

        @Override
        public void whisper(String player, List<String> texts) {
            assertTrue(!straight);
            for (String one : texts) tell(one);
        }

        private void tell(String text) {
            assertTrue(text.length() <= Chats.LONGEST, text);
            said.add(text);
            way.add(() -> other.phone.lines.signal(false, name, text));
        }

        void at(double x, double z, float yaw) {
            this.x = x;
            this.z = z;
            y = Stage.ground((int) Math.floor(x), (int) Math.floor(z)) + 1;
            this.yaw = yaw;
        }

        /** A few ticks of the game, in which nothing arrives yet. */
        void ticks(int count) throws Exception {
            turn(() -> {
                for (int i = 0; i < count; i++) {
                    phone.findmy.tick(MinecraftClient.getInstance());
                    phone.sos.tick(MinecraftClient.getInstance());
                }
            });
        }

        void turn(Turn what) throws Exception {
            Map<UUID, PlayerListEntry> listed = listed();
            PlayerListEntry gone = apart ? listed.remove(other.uuid) : null;
            stage.move(x, y, z, yaw);
            // There's only one player in the world, who isn't both of them.
            if (this != me) stage.world.everybody().remove(stage.player);
            PictureTest.set(null, Contacts.class, "book", phone.contacts);
            try {
                what.run();
            } finally {
                if (this != me) stage.world.everybody().addFirst(stage.player);
                if (gone != null) listed.put(other.uuid, gone);
                stage.move(me.x, me.y, me.z, me.yaw);
                PictureTest.set(null, Contacts.class, "book", me.phone.contacts);
            }
        }
    }

    final Shots shots;
    final Stage stage;
    final Side me, kai;
    final List<String> copied = new ArrayList<>(), sirens = new ArrayList<>(), texts = new ArrayList<>();
    final List<net.minecraft.entity.Entity> heard = new ArrayList<>();
    /** Whether they're on two servers. */
    boolean apart;

    Couple(String name) throws Exception {
        shots = new Shots(name);
        stage = shots.stage;
        stage.player.setHealth(20);
        Path folder = shots.folder.resolve("second"), photos = folder.resolve("photos");
        Files.createDirectories(photos);
        Settings settings = new Settings(folder.resolve("ophone.json"));
        Phone second = new Phone(settings, new Web(folder, settings, List.of()), new Photos(photos), new PictureTest.CallsPictures());
        second.enter(folder.resolve("world"));
        me = new Side(shots.phone, "OddSense_");
        kai = new Side(second, "Kai");
        me.other = kai;
        kai.other = me;
        me.at(0.5, 6.5, 0);
        kai.at(30.5, 26.5, 90);
        me.phone.contacts.add(kai.uuid, "Kai");
        kai.phone.contacts.add(me.uuid, "OddSense_");
        me.turn(() -> {
        });
    }

    @SuppressWarnings("unchecked")
    private Map<UUID, PlayerListEntry> listed() throws Exception {
        var field = net.minecraft.client.network.ClientPlayNetworkHandler.class.getDeclaredField("playerListEntries");
        field.setAccessible(true);
        return (Map<UUID, PlayerListEntry>) field.get(stage.server);
    }

    /** Everything that's on its way arrives, and so does what's said because of it. */
    void arrives() throws Exception {
        for (int i = 0; i < 20 && !(me.way.isEmpty() && kai.way.isEmpty()); i++) {
            for (Side one : new Side[]{me, kai}) for (int many = one.way.size(); many > 0; many--) {
                Turn next = one.way.poll();
                one.other.turn(next);
            }
        }
    }

    void ticks(int count) throws Exception {
        for (int i = 0; i < count; i += 5) {
            me.ticks(5);
            kai.ticks(5);
            arrives();
        }
    }

    void close() throws Exception {
        kai.phone.web.close();
        PictureTest.set(null, Contacts.class, "book", null);
        shots.close();
    }
}
