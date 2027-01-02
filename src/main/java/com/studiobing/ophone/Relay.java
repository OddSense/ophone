package com.studiobing.ophone;

import io.netty.buffer.ByteBuf;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Uuids;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * What a server that has oPhone does for the phones on it: it passes on photos, calls and whose phone is out, and tells them who else has one. The host of
 * an opened world is a server too. Without it the phones find each other on their own, see {@link com.studiobing.ophone.Phones}.
 * <p>
 * This is all that's ever used on a server, so nothing in here may need the game's window.
 */
public final class Relay implements ModInitializer {
    static final int LONGEST = 256;

    /** What older phones wrote to all the others at once. Nothing's done with it anymore, but a server takes it, and a phone knows by it that the server has the mod. */
    record Say(String text) implements CustomPayload {
        static final Id<Say> ID = new Id<>(Identifier.of("ophone", "say"));
        static final PacketCodec<ByteBuf, Say> CODEC = PacketCodecs.string(LONGEST).xmap(Say::new, Say::text);

        @Override
        public Id<Say> getId() {
            return ID;
        }
    }

    /** And what an older server made of it. That a phone takes it still tells the server that it's one. */
    record Said(String from, String text) implements CustomPayload {
        static final Id<Said> ID = new Id<>(Identifier.of("ophone", "said"));
        static final PacketCodec<ByteBuf, Said> CODEC = PacketCodec.tuple(PacketCodecs.STRING, Said::from, PacketCodecs.string(LONGEST), Said::text, Said::new);

        @Override
        public Id<Said> getId() {
            return ID;
        }
    }

    /** Everybody with a phone. */
    record Phones(List<String> names) implements CustomPayload {
        static final Id<Phones> ID = new Id<>(Identifier.of("ophone", "phones"));
        static final PacketCodec<ByteBuf, Phones> CODEC = PacketCodecs.STRING.collect(PacketCodecs.toList()).xmap(Phones::new, Phones::names);

        @Override
        public Id<Phones> getId() {
            return ID;
        }
    }

    /** Whether a phone is out, and which of its colors it has. */
    record Show(boolean out, int body) implements CustomPayload {
        static final Id<Show> ID = new Id<>(Identifier.of("ophone", "show"));
        static final PacketCodec<ByteBuf, Show> CODEC = PacketCodec.tuple(PacketCodecs.BOOLEAN, Show::out, PacketCodecs.VAR_INT, Show::body, Show::new);

        @Override
        public Id<Show> getId() {
            return ID;
        }
    }

    record Shown(UUID who, boolean out, int body) implements CustomPayload {
        static final Id<Shown> ID = new Id<>(Identifier.of("ophone", "shown"));
        static final PacketCodec<ByteBuf, Shown> CODEC = PacketCodec.tuple(Uuids.PACKET_CODEC, Shown::who, PacketCodecs.BOOLEAN, Shown::out, PacketCodecs.VAR_INT, Shown::body, Shown::new);

        @Override
        public Id<Shown> getId() {
            return ID;
        }
    }

    /** What's behind everything on a phone, so others see the same on the one in somebody's hand. What's in there is up to {@link Backdrops}. */
    record Back(byte[] what) implements CustomPayload {
        static final int LARGEST = 16_000;
        static final Id<Back> ID = new Id<>(Identifier.of("ophone", "back"));
        static final PacketCodec<ByteBuf, Back> CODEC = PacketCodecs.byteArray(LARGEST).xmap(Back::new, Back::what);

        @Override
        public Id<Back> getId() {
            return ID;
        }
    }

    record Backed(UUID who, byte[] what) implements CustomPayload {
        static final Id<Backed> ID = new Id<>(Identifier.of("ophone", "backed"));
        static final PacketCodec<ByteBuf, Backed> CODEC = PacketCodec.tuple(Uuids.PACKET_CODEC, Backed::who, PacketCodecs.byteArray(Back.LARGEST), Backed::what, Backed::new);

        @Override
        public Id<Backed> getId() {
            return ID;
        }
    }

    /**
     * A piece of a photo, or that somebody's typing, from one phone to another one. The server only passes it on and doesn't know what it is, see
     * {@link Handoff}.
     *
     * @param who it's to, and once the server has passed it on, who it's from
     */
    record Pass(String who, byte[] what) implements CustomPayload {
        /** The game takes no more than 32 kilobytes from a player at once. */
        static final int LARGEST = 24_000;
        static final Id<Pass> ID = new Id<>(Identifier.of("ophone", "pass"));
        static final PacketCodec<ByteBuf, Pass> CODEC = PacketCodec.tuple(PacketCodecs.string(40), Pass::who, PacketCodecs.byteArray(LARGEST), Pass::what, Pass::new);

        @Override
        public Id<Pass> getId() {
            return ID;
        }
    }

    /**
     * What two phones say to each other in a call, when there's no straight way between them. It's closed from one phone to the other, so all the server
     * knows is that they're talking.
     *
     * @param who like in {@link Pass}
     */
    record Talk(String who, byte[] what) implements CustomPayload {
        /** Nothing that's sent over the internet at once is longer. */
        static final int LARGEST = 1500;
        static final Id<Talk> ID = new Id<>(Identifier.of("ophone", "talk"));
        static final PacketCodec<ByteBuf, Talk> CODEC = PacketCodec.tuple(PacketCodecs.string(40), Talk::who, PacketCodecs.byteArray(LARGEST), Talk::what, Talk::new);

        @Override
        public Id<Talk> getId() {
            return ID;
        }
    }

    /** How many bytes somebody's call may take, which is a voice and pictures that aren't too sharp. What's too much is left out, and phones notice that and send less. */
    static final class Flow {
        private static final int BURST = 100_000, EACH = 6000;
        private long left = BURST;
        private int before;

        boolean allows(int tick, int bytes) {
            left = Math.min(BURST, left + (long) (tick - before) * EACH);
            before = tick;
            if (left < bytes) return false;
            left -= bytes;
            return true;
        }
    }

    /** How much somebody may write: a few at once, and then one a second. */
    static final class Limit {
        private final int burst, each;
        private float left;
        private int before;

        Limit() {
            this(8, 20);
        }

        /** @param each after how many ticks there's one more */
        Limit(int burst, int each) {
            this.burst = burst;
            this.each = each;
            left = burst;
        }

        boolean allows(int tick) {
            left = Math.min(burst, left + (tick - before) / (float) each);
            before = tick;
            if (left < 1) return false;
            left--;
            return true;
        }
    }

    private final Map<ServerPlayNetworkHandler, Limit> pieces = new WeakHashMap<>();
    private final Map<ServerPlayNetworkHandler, Flow> talks = new WeakHashMap<>();
    private List<ServerPlayNetworkHandler> told = List.of();
    /** Whose phone is out, and whose has a color. */
    private final Map<ServerPlayNetworkHandler, Shown> shown = new WeakHashMap<>();
    private final Map<ServerPlayNetworkHandler, Limit> shows = new WeakHashMap<>();
    private final Map<ServerPlayNetworkHandler, Backed> backs = new WeakHashMap<>();
    private final Map<ServerPlayNetworkHandler, Limit> changes = new WeakHashMap<>();

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(Say.ID, Say.CODEC);
        PayloadTypeRegistry.playS2C().register(Said.ID, Said.CODEC);
        PayloadTypeRegistry.playS2C().register(Phones.ID, Phones.CODEC);
        PayloadTypeRegistry.playC2S().register(Show.ID, Show.CODEC);
        PayloadTypeRegistry.playS2C().register(Shown.ID, Shown.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Show.ID, (show, from) -> {
            if (!shows.computeIfAbsent(from.player().networkHandler, one -> new Limit()).allows(from.server().getTicks())) return;
            Shown now = new Shown(from.player().getUuid(), show.out(), show.body() & Wear.ALL);
            shown.put(from.player().networkHandler, now);
            for (ServerPlayerEntity to : phones(from.server())) if (to != from.player() && ServerPlayNetworking.canSend(to, Shown.ID)) ServerPlayNetworking.send(to, now);
        });
        PayloadTypeRegistry.playC2S().register(Back.ID, Back.CODEC);
        PayloadTypeRegistry.playS2C().register(Backed.ID, Backed.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Back.ID, (back, from) -> {
            // Phones wait for three seconds after the last change, so nobody notices this one.
            if (!changes.computeIfAbsent(from.player().networkHandler, one -> new Limit(4, 50)).allows(from.server().getTicks())) return;
            Backed now = new Backed(from.player().getUuid(), back.what());
            backs.put(from.player().networkHandler, now);
            for (ServerPlayerEntity to : phones(from.server())) if (to != from.player() && ServerPlayNetworking.canSend(to, Backed.ID)) ServerPlayNetworking.send(to, now);
        });
        PayloadTypeRegistry.playC2S().register(Pass.ID, Pass.CODEC);
        PayloadTypeRegistry.playS2C().register(Pass.ID, Pass.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Pass.ID, (pass, from) -> hand(from.server(), from.player(), pass));
        PayloadTypeRegistry.playC2S().register(Talk.ID, Talk.CODEC);
        PayloadTypeRegistry.playS2C().register(Talk.ID, Talk.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Talk.ID, (talk, from) -> talk(from.server(), from.player(), talk));
        ServerPlayNetworking.registerGlobalReceiver(Say.ID, (say, from) -> {
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 20 == 0) tell(server);
        });
    }

    private static List<ServerPlayerEntity> phones(MinecraftServer server) {
        return server.getPlayerManager().getPlayerList().stream().filter(player -> ServerPlayNetworking.canSend(player, Said.ID)).toList();
    }

    /** Twice as fast as a phone hands them over is still fine, as they can come in late and all at once. */
    private void hand(MinecraftServer server, ServerPlayerEntity from, Pass pass) {
        if (!pieces.computeIfAbsent(from.networkHandler, one -> new Limit(60, 2)).allows(server.getTicks())) return;
        ServerPlayerEntity to = server.getPlayerManager().getPlayer(pass.who());
        if (to != null && to != from && ServerPlayNetworking.canSend(to, Pass.ID)) ServerPlayNetworking.send(to, new Pass(from.getGameProfile().name(), pass.what()));
    }

    private void talk(MinecraftServer server, ServerPlayerEntity from, Talk talk) {
        if (!talks.computeIfAbsent(from.networkHandler, one -> new Flow()).allows(server.getTicks(), talk.what().length)) return;
        ServerPlayerEntity to = server.getPlayerManager().getPlayer(talk.who());
        if (to != null && to != from && ServerPlayNetworking.canSend(to, Talk.ID)) ServerPlayNetworking.send(to, new Talk(from.getGameProfile().name(), talk.what()));
    }

    /** Only when somebody has come or gone. */
    private void tell(MinecraftServer server) {
        List<ServerPlayerEntity> phones = phones(server);
        List<ServerPlayNetworkHandler> now = phones.stream().map(player -> player.networkHandler).toList();
        if (now.equals(told)) return;
        List<ServerPlayNetworkHandler> before = told;
        told = now;
        Phones names = new Phones(phones.stream().map(player -> player.getGameProfile().name()).toList());
        for (ServerPlayerEntity to : phones) {
            ServerPlayNetworking.send(to, names);
            if (ServerPlayNetworking.canSend(to, Shown.ID)) for (Shown one : List.copyOf(shown.values())) if (!one.who().equals(to.getUuid())) ServerPlayNetworking.send(to, one);
            // Those can be photos, so only somebody new gets all of them.
            if (before.contains(to.networkHandler) || !ServerPlayNetworking.canSend(to, Backed.ID)) continue;
            for (Backed one : List.copyOf(backs.values())) if (!one.who().equals(to.getUuid())) ServerPlayNetworking.send(to, one);
        }
    }
}
