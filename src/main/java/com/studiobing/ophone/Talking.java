package com.studiobing.ophone;

import com.studiobing.ophone.web.Telephone;
import com.studiobing.ophone.web.Web;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.io.IOException;

/** The line to somebody in a real call: a hidden browser of its own, what the other phone films, and the way over the server. */
final class Talking implements Calls.Wire, Telephone.Ear {
    /** Brings what two phones say to each other from one to the other. */
    interface Carrier {
        /** Whether it can do that. */
        boolean reaches(String player);

        /** From any thread. */
        void carry(String player, byte[] what);
    }

    static final Carrier SERVER = new Carrier() {
        @Override
        public boolean reaches(String player) {
            return Chats.takes(Relay.Talk.ID) && Chats.player(player) != null;
        }

        @Override
        public void carry(String player, byte[] what) {
            ClientPlayNetworking.send(new Relay.Talk(player, what));
        }
    };

    private final Calls.Ear ear;
    private final Telephone phone;
    private final Carrier carrier;
    final Faraway film = new Faraway();
    private volatile @Nullable Detour detour;
    private volatile boolean over;

    Talking(Web web, Calls.Ear ear, Carrier carrier) {
        this.ear = ear;
        this.carrier = carrier;
        phone = web.telephone(this);
    }

    private Talking(Talking near, Calls.Ear ear) {
        this.ear = ear;
        carrier = near.carrier;
        phone = near.phone.beside(this);
    }

    @Override
    public Calls.Wire beside(Calls.Ear ear) {
        return new Talking(this, ear);
    }

    // ---------------------------------------------------------------- what the browser says

    private static void game(Runnable what) {
        MinecraftClient.getInstance().execute(what);
    }

    @Override
    public void ready(byte[] pack) {
        game(() -> ear.ready(pack));
    }

    @Override
    public void state(Telephone.State state) {
        game(() -> ear.state(state));
    }

    @Override
    public void microphone(boolean there) {
        game(() -> ear.microphone(there));
    }

    @Override
    public void said(String text) {
        game(() -> ear.said(text));
    }

    @Override
    public void speaks(boolean on) {
        game(() -> ear.speaks(on));
    }

    @Override
    public void picture(byte[] jpeg) {
        if (!over) film.next(jpeg);
    }

    // ---------------------------------------------------------------- what it's told

    @Override
    public void hide() {
        phone.hide();
    }

    @Override
    public void offer() {
        phone.offer();
    }

    @Override
    public void answer(byte[] theirs) {
        phone.answer(theirs);
    }

    @Override
    public void accept(byte[] theirs) {
        phone.accept(theirs);
    }

    @Override
    public void listen() {
        phone.listen();
    }

    @Override
    public void mute(boolean muted) {
        phone.mute(muted);
    }

    @Override
    public void tell(String text) {
        phone.tell(text);
    }

    @Override
    public void watch(boolean on) {
        phone.watch(on);
    }

    @Override
    public void wants(boolean on) {
        phone.wants(on);
    }

    /** All of them in the call. */
    void loud(float to) {
        phone.loud(to);
    }

    /** What this phone films, for everybody in the call who looks at it. */
    void show(byte[] jpeg) {
        phone.show(jpeg);
    }

    @Override
    public void detour(String player) {
        if (over || detour != null || !carrier.reaches(player)) return;
        phone.own(address -> {
            if (address.isEmpty() || over) return;
            try {
                Detour made = new Detour(address, what -> carrier.carry(player, what));
                detour = made;
                if (over) made.close();
                else phone.detour(address, made.port());
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.info("oPhone can't bring a call over the server: {}", e.getClass().getSimpleName());
            }
        });
    }

    /** From the other phone, over the server. */
    void hear(byte[] what) {
        Detour from = detour;
        if (from != null) from.hear(what);
    }

    @Override
    public void close() {
        over = true;
        phone.close();
        film.close();
        // Its last word may go that way too.
        Detour was = detour;
        if (was != null) Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(600);
            } catch (InterruptedException ignored) {
            }
            was.close();
        });
    }

    /** Right away, for when the game closes. */
    void cut() {
        over = true;
        phone.cut();
        Detour was = detour;
        if (was != null) was.close();
    }
}
