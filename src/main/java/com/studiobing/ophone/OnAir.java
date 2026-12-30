package com.studiobing.ophone;

import com.studiobing.ophone.far.Air;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.web.Broadcast;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * This player's own live in Cubit: what the phone's camera sees, the sounds of the game and their voice. It only goes out as long as its page is on the glass,
 * so nobody's ever live without knowing. {@link Broadcast} packs it, and {@link com.studiobing.ophone.far.Cubit} brings it to whoever watches.
 */
final class OnAir {
    enum State { OFF, STARTING, LIVE, OVER }

    /** What there's to say about it afterwards. @param why what has ended it, or null if that was the player */
    record Summary(int seconds, int viewers, long hearts, int followers, @Nullable String why) {
    }

    /** How long it counts down before it starts. */
    static final int COUNT = 3000;
    private static final int LONGEST = 60 * 60_000, WAITS = 5 * 60_000, WEAK = 45_000, SLOW = 30_000;
    /** After how long without a word somebody isn't watching anymore, and how long sounds of the game have to be remembered. */
    private static final int GONE = 40_000, LATE = 250, PART = 1000;
    private static final int BITS = 750_000;
    private static final ExecutorService MIX = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone live sounds");
        thread.setDaemon(true);
        return thread;
    });

    private final Phone phone;
    private State state = State.OFF;
    Calls.Shows shows = Calls.Shows.FRONT;
    private @Nullable Broadcast out;
    private Hearing.@Nullable Take take;
    private String title = "", id = "";
    private long start, drawn = -10_000, paused, resumed, worked, said;
    private boolean rests, muted, listens, deaf, changed;
    private int parts, before;
    private long hearts;
    /** Who's watching, and when they've last said so, and everybody who ever was there. */
    private final Map<UUID, Long> here = new HashMap<>();
    private final Set<UUID> seen = new HashSet<>();
    /** Whoever this player has blocked, and has said something in here anyway. */
    private final Set<UUID> away = new LinkedHashSet<>();
    AirTalk talk;
    private @Nullable Summary summary;

    OnAir(Phone phone) {
        this.phone = phone;
        talk = new AirTalk(phone);
    }

    State state() {
        return state;
    }

    boolean on() {
        return state == State.LIVE || state == State.STARTING;
    }

    boolean live() {
        return state == State.LIVE;
    }

    @Nullable Summary summary() {
        return summary;
    }

    String title() {
        return title;
    }

    /** What it's called on the relays, once it has begun. */
    String id() {
        return id;
    }

    /** Why it can't begin right now, or null. Whether the browser's there is something else. */
    @Nullable String trouble() {
        if (!phone.online() || !phone.feed.cubit.connected()) return "no_internet";
        return !phone.feed.able() || phone.calls.busy() ? "cubit.live_cannot" : null;
    }

    // ---------------------------------------------------------------- what the player does

    void begin(String title) {
        if (on() || trouble() != null || !phone.web.ready()) return;
        phone.tune(null);
        this.title = title;
        state = State.STARTING;
        summary = null;
        start = Util.getMeasuringTimeMs() + COUNT;
        rests = deaf = listens = false;
        parts = 0;
        hearts = 0;
        here.clear();
        seen.clear();
        away.clear();
        talk = new AirTalk(phone);
        out = phone.web.broadcast(new Ear());
        out.begin(Cameras.LIVE_WIDTH, Cameras.LIVE_HEIGHT, 1000 / Cameras.LIVE_PACE, BITS);
    }

    private void go(long now) {
        state = State.LIVE;
        start = worked = resumed = now;
        said = 0;
        before = phone.feed.followers(phone.feed.me()).size();
        String nonce = Letter.newId();
        id = phone.feed.cubit.live(nonce);
        phone.feed.cubit.go(nonce, title);
        take = phone.films.ears.listen(now);
        hear();
        Notices.sound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.6F, 0.5F);
    }

    /** Opens the microphone, but never before it's needed. */
    private void hear() {
        if (out == null) return;
        out.mute(muted);
        if (muted || listens || state != State.LIVE) return;
        listens = true;
        out.listen();
    }

    void mute() {
        muted = !muted;
        hear();
    }

    boolean muted() {
        return muted;
    }

    /** Whether nobody can hear the player although they want to be heard. */
    boolean deaf() {
        return deaf && !muted;
    }

    void flip() {
        shows = shows == Calls.Shows.FRONT ? Calls.Shows.BACK : Calls.Shows.FRONT;
    }

    void say(String text) {
        String clean = Letter.clean(text);
        if (state != State.LIVE || clean.isEmpty()) return;
        if (clean.length() > com.studiobing.ophone.far.Bit.WORDS) clean = clean.substring(0, com.studiobing.ophone.far.Bit.WORDS);
        phone.feed.cubit.air(Air.What.SAY, id, clean, 0);
        talk.say(phone.feed.me(), clean);
    }

    /** @param why what has ended it, or null if that was the player */
    void end(@Nullable String why) {
        if (!on()) return;
        boolean was = state == State.LIVE;
        if (was) phone.feed.cubit.over();
        close();
        int seconds = was ? time() / 1000 : 0;
        summary = new Summary(seconds, seen.size(), hearts, was ? Math.max(0, phone.feed.followers(phone.feed.me()).size() - before) : 0, why);
        // Whoever has changed their mind while it was counting doesn't need to hear about it.
        state = was || why != null ? State.OVER : State.OFF;
    }

    /** The player has seen how it was. */
    void done() {
        if (state == State.OVER) state = State.OFF;
    }

    private void close() {
        if (out != null) out.close();
        if (take != null) take.end();
        out = null;
        take = null;
    }

    /** For when the game closes. */
    void cut() {
        if (out != null) out.cut();
    }

    // ---------------------------------------------------------------- the camera

    /** Its page is on the glass right now. */
    void look() {
        drawn = Util.getMeasuringTimeMs();
    }

    private boolean looks() {
        return Util.getMeasuringTimeMs() - drawn < 600;
    }

    /** Whether the camera's on. */
    boolean films() {
        return state != State.OVER && looks() && !(on() && rests);
    }

    /** Whether what it sees goes out. */
    boolean casts() {
        return state == State.LIVE && !rests;
    }

    /** Whether the microphone's on. */
    boolean hears() {
        return casts() && listens && !muted && !deaf;
    }

    boolean paused() {
        return state == State.LIVE && rests;
    }

    /** Whether nothing gets to anybody right now. */
    boolean weak() {
        return state == State.LIVE && !rests && Util.getMeasuringTimeMs() - worked > 1500;
    }

    /** Since it has begun, in milliseconds. */
    int time() {
        return (int) (Util.getMeasuringTimeMs() - start);
    }

    /** From 1 on while it counts down. */
    float left() {
        return Math.max(0, (start - Util.getMeasuringTimeMs()) / 1000F);
    }

    /** From any thread. */
    void show(byte[] jpeg, int time) {
        Broadcast to = out;
        if (to != null) to.show(jpeg, time);
    }

    // ---------------------------------------------------------------- all the time

    void tick() {
        if (!on()) return;
        long now = Util.getMeasuringTimeMs();
        Broadcast out = this.out;
        if (phone.battery.dead()) {
            end("cubit.live_battery");
            return;
        }
        if (state == State.STARTING) {
            // Somebody who goes away before it has begun doesn't want to be live.
            if (!looks() || trouble() != null) end(looks() ? "cubit.live_lost" : null);
            else if (now >= start && out != null && out.ready()) go(now);
            else if (now - start > SLOW) end("cubit.live_cannot");
            return;
        }
        rest(!looks() || phone.calls.busy() && phone.calls.state() != Calls.State.RINGING, now);
        sounds(now);
        if (rests || phone.online() && phone.feed.cubit.casts() && (phone.feed.live(id) != null || now - start < 15_000)) worked = now;
        if (here.values().removeIf(last -> now - last > GONE)) changed = true;
        for (UUID one : seen) if (phone.feed.blocks(one) && away.add(one)) changed = true;
        if (changed && now - said > 900 || now - said > 5000) tell(now);
        if (phone.feed.taken(id)) end("cubit.live_taken");
        else if (now - worked > WEAK) end("cubit.live_lost");
        else if (rests && now - paused > WAITS) end("cubit.live_away");
        else if (now - start > LONGEST) end("cubit.live_long");
    }

    private void tell(long now) {
        said = now;
        changed = false;
        phone.feed.cubit.set(here.size(), hearts, rests, List.copyOf(away));
    }

    private void rest(boolean now, long time) {
        if (now == rests || out == null) return;
        rests = now;
        out.rest(now);
        if (now) paused = time;
        else resumed = time;
        tell(time);
    }

    /** What the game sounds like, a second at a time. */
    private void sounds(long now) {
        Broadcast to = out;
        if (to == null || take == null) return;
        while (now - start > (parts + 1L) * PART + LATE) {
            int at = parts++ * PART;
            // Nothing of what was there before it went on.
            boolean silent = rests || start + at < resumed;
            Supplier<short[]> part = take.part((long) at * Reel.RATE / 1000, Reel.RATE * PART / 1000);
            MIX.execute(() -> to.sound(at, PART, silent || part == null ? null : part.get()));
        }
    }

    /** Something that somebody has said around it. */
    void take(Air air) {
        if (state != State.LIVE || !air.live().equals(id)) return;
        UUID who = air.player();
        Feed feed = phone.feed;
        if (who.equals(feed.me()) || feed.banned(who)) return;
        if (feed.blocks(who)) {
            // Everybody else doesn't have to read it either.
            if (air.what() == Air.What.SAY && away.add(who)) changed = true;
            here.remove(who);
            return;
        }
        if (air.what() == Air.What.LEFT) {
            if (here.remove(who) != null) changed = true;
            return;
        }
        if (here.put(who, Util.getMeasuringTimeMs()) == null) changed = true;
        if (seen.add(who)) talk.join(who);
        if (air.hearts() > 0) {
            hearts += air.hearts();
            changed = true;
            talk.hearts(air.hearts());
        }
        if (air.what() == Air.What.SAY) talk.say(who, air.text());
    }

    int watching() {
        return here.size();
    }

    long hearts() {
        return hearts;
    }

    /** Only what belongs to the live that's still going on. */
    private final class Ear implements Broadcast.Ear {
        private boolean mine() {
            return out != null && ears == this;
        }

        Ear() {
            ears = this;
        }

        @Override
        public void piece(int number, int milliseconds, byte[] what) {
            if (ears == this) phone.feed.cubit.cast(number, milliseconds, what);
        }

        @Override
        public void microphone(boolean there) {
            MinecraftClient.getInstance().execute(() -> {
                if (mine()) deaf = !there;
            });
        }

        @Override
        public void broken() {
            MinecraftClient.getInstance().execute(() -> {
                if (mine()) end("cubit.live_cannot");
            });
        }
    }

    private volatile @Nullable Ear ears;

    // ---------------------------------------------------------------- where the camera is

    /** A red dot and how long it has been going on, for as long as its page isn't the one that's open. */
    static final class Pill implements Island.Live {
        private final Phone phone;

        Pill(Phone phone) {
            this.phone = phone;
        }

        @Override
        public boolean on() {
            return phone.air.live();
        }

        @Override
        public App app() {
            return App.CUBIT;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            if (phone.air.paused()) c.mark(Canvas.Mark.PAUSE, x, y, size, 0xFFFF5A6E);
            else c.disc(x + size / 2, y + size / 2, size * 0.36F, System.currentTimeMillis() / 700 % 2 == 0 ? LiveScreen.RED : LiveScreen.RED & 0x99FFFFFF);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            c.boldRight(CallsPage.length(phone.air.time() / 1000), right, y + 0.85F, 0.36F, 0xFFFF5A6E);
        }

        @Override
        public float room(Canvas c) {
            return c.boldWidth(CallsPage.length(phone.air.time() / 1000)) * 0.36F;
        }

        @Override
        public boolean seen(@Nullable Page page) {
            return page instanceof CubitPage cubit && cubit.view() instanceof LiveDesk;
        }

        @Override
        public void tap(Phone phone) {
            phone.open(App.CUBIT, "live");
        }
    }
}
