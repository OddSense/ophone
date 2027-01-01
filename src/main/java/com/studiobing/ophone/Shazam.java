package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundInstanceListener;
import net.minecraft.client.sound.WeightedSoundSet;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Knows what that sound was. It hears everything the game plays, like the subtitles do, and remembers the last minute of it, so whoever wonders about
 * something they've just heard still gets an answer. Songs of the game are recognized too.
 * <p>
 * It only names sounds and never looks for anybody: what a player does is done by "A Player", unless they're in plain sight, and the arrow points to where
 * a sound was, and not to whoever has made it since.
 */
final class Shazam implements SoundInstanceListener {
    static final int BLUE = 0xFF0A84FF;
    /** For how long after a sound somebody can still ask what it was, how much of that counts for the button, and for how long it waits for the next one. */
    static final int REMEMBERS = 60_000, JUST = 6000, WAITS = 12_000;
    /** It listens at least that long, as nobody believes an answer that's faster, and that long until something boring is good enough. */
    static final int LEAST = 1500, BORING = 2800;
    private static final int MOST = 120, KEPT = 300, AGAIN = 60_000;
    /** What's worth an answer at once, and what's worth being written down by itself. */
    private static final float GOOD = 6, SOME = 4.5F;

    /** Something it has recognized, which stays in the list until it's deleted. */
    static final class Found {
        long time, day;
        String name = "", doing = "", world = "";
        @Nullable String mob, item;
        Noise.Danger danger = Noise.Danger.HARMLESS;
        @Nullable Integer x, y, z;
        /** The file of a song, and who it's by. A song from somewhere else than the game only has its title and that. */
        @Nullable String song, artist;

        boolean music() {
            return artist != null;
        }

        boolean placed() {
            return x != null && y != null && z != null;
        }
    }

    /** @param close from 0 at the edge of where it can be heard to 1 right here */
    private record Heard(Noise noise, @Nullable Vec3d at, long time, float close) {
        /** The best answer now: something that matters, is close, and wasn't long ago. */
        float worth(long now) {
            return noise.weight() == 0 ? -100 : noise.weight() + close * 1.5F - (now - time) / 1000F * 0.8F;
        }
    }

    private static final class Saved {
        Map<String, List<Found>> worlds = new HashMap<>();
    }

    enum State { RESTS, LISTENS, AUTO }

    private final Phone phone;
    private final Path file;
    private @Nullable Saved saved;
    private @Nullable String world;
    private final Deque<Heard> heard = new ArrayDeque<>();
    /** The song that the game plays right now, or the disc in a jukebox. */
    private @Nullable SoundInstance tune;
    private long tuned;
    private boolean registered;
    private int ticks;
    private State state = State.RESTS;
    private long since, written;
    /** Asked from somewhere else than the app, so the answer has to go to where the player looks. */
    private boolean aside;
    /** What the last question found, until the next one, and whether that was nothing. */
    private @Nullable Found result;
    private boolean missed;
    LongSupplier clock = Util::getMeasuringTimeMs;
    Predicate<SoundInstance> plays = sound -> MinecraftClient.getInstance().getSoundManager().isPlaying(sound);

    Shazam(Phone phone, Path file) {
        this.phone = phone;
        this.file = file;
    }

    private Saved saved() {
        if (saved == null) {
            saved = Kept.read(file, Saved.class);
            if (saved == null) saved = new Saved();
            if (saved.worlds == null) saved.worlds = new HashMap<>();
            saved.worlds.values().removeIf(list -> list == null);
            for (List<Found> list : saved.worlds.values()) list.removeIf(one -> one == null || one.name == null || one.doing == null || one.world == null || one.danger == null);
        }
        return saved;
    }

    void enter(@Nullable Path world) {
        this.world = world == null ? null : world.getFileName().toString();
        heard.clear();
        tune = null;
        result = null;
        missed = false;
        state = State.RESTS;
    }

    // ---------------------------------------------------------------- what there is to hear

    @Override
    public void onSoundPlayed(SoundInstance sound, WeightedSoundSet set, float range) {
        SoundCategory kind = sound.getCategory();
        // Clicks in menus and the phone's own sounds aren't in the world, and whoever turned a kind of sound off can't have heard it.
        if (world == null || kind == SoundCategory.UI || kind == SoundCategory.MASTER || kind == SoundCategory.VOICE || sound.getSound() == null) return;
        if (MinecraftClient.getInstance().options.getSoundVolume(kind) <= 0) return;
        String id = sound.getId().toString();
        if (song(sound)) {
            tune = sound;
            tuned = clock.getAsLong();
            return;
        }
        Text says = set == null ? null : set.getSubtitle();
        Vec3d at = sound.isRelative() ? null : new Vec3d(sound.getX(), sound.getY(), sound.getZ());
        float close = 0.5F;
        if (at != null && MinecraftClient.getInstance().player != null) {
            double far = MinecraftClient.getInstance().player.getEyePos().distanceTo(at);
            if (!Float.isInfinite(range) && far > range) return;
            close = Float.isInfinite(range) ? 0.5F : (float) (1 - far / Math.max(1, range));
        }
        hear(Noise.of(id, says == null ? null : says.getString(), near(at, id, kind)), at, close);
    }

    private static boolean song(SoundInstance sound) {
        String path = sound.getId().getPath(), file = sound.getSound().getIdentifier().getPath();
        return sound.getCategory() == SoundCategory.MUSIC || path.startsWith("music.") || path.startsWith("music_disc.") || file.startsWith("records/") || file.startsWith("music/");
    }

    void hear(Noise noise, @Nullable Vec3d at, float close) {
        heard.addLast(new Heard(noise, at, clock.getAsLong(), close));
        while (heard.size() > MOST) heard.removeFirst();
    }

    /** What's there, and who. */
    private static Noise.Near near(@Nullable Vec3d at, String id, SoundCategory kind) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity me = client.player;
        if (at == null || client.world == null || me == null) return Noise.Near.NOTHING;
        BlockPos pos = BlockPos.ofFloored(at);
        BlockState is = client.world.getBlockState(pos);
        // Feet are above what they walk on.
        if (is.isAir() || id.endsWith(".step") && is.getCollisionShape(client.world, pos).isEmpty()) is = client.world.getBlockState(pos.down());
        String block = is.isAir() || !is.getFluidState().isEmpty() && !id.contains("water") && !id.contains("lava") ? null : Registries.BLOCK.getId(is.getBlock()).toString();
        boolean body = kind == SoundCategory.PLAYERS || kind == SoundCategory.HOSTILE || kind == SoundCategory.NEUTRAL;
        Entity who = null;
        double nearest = 1.6;
        if (body) for (Entity one : client.world.getEntities()) {
            // Whoever's invisible stays that way.
            if (one != me && (one.isInvisible() || one.isSpectator()) || !(one instanceof LivingEntity) || kind == SoundCategory.PLAYERS != one instanceof PlayerEntity) continue;
            double far = Math.hypot(at.x - one.getX(), at.z - one.getZ()) + Math.max(0, Math.max(one.getY() - 0.5 - at.y, at.y - one.getY() - one.getHeight()));
            if (far >= nearest) continue;
            nearest = far;
            who = one;
        }
        if (who == me || body && who == null && me.getEntityPos().distanceTo(at) < 1) return new Noise.Near(block, "player", null, true);
        // What the player's hand does: breaking, placing and opening things.
        boolean hand = me.handSwinging && client.crosshairTarget != null && client.crosshairTarget.getPos().distanceTo(at) < 1.6;
        String name = who instanceof PlayerEntity player && seen(me, player) ? Contacts.name(player.getGameProfile().name()) : null;
        return new Noise.Near(block, who instanceof PlayerEntity || kind == SoundCategory.PLAYERS ? "player" : who == null ? null : Registries.ENTITY_TYPE.getId(who.getType()).getPath(), name, hand);
    }

    /** In front of the player with nothing in between. Then their name is on the screen already. */
    private static boolean seen(ClientPlayerEntity me, PlayerEntity one) {
        Vec3d way = one.getEyePos().subtract(me.getEyePos());
        return way.lengthSquared() > 0.01 && me.getRotationVec(1).dotProduct(way.normalize()) > 0.5 && !one.isSneaking() && me.canSee(one);
    }

    // ---------------------------------------------------------------- songs

    /** What's playing on the phone, or in the game around it. */
    private @Nullable Found song() {
        Player player = phone.player();
        Found found = new Found();
        if (player.playing() && player.title() != null) {
            Music.Song own = player == phone.music ? phone.music.song() : null;
            found.name = player.title();
            found.artist = player.artist();
            found.song = own == null ? null : own.path();
            return found;
        }
        if (tune == null || clock.getAsLong() - tuned > 500 && !plays.test(tune)) return null;
        String path = tune.getSound().getIdentifier().getPath();
        Music.Song own = own(path);
        found.name = own != null ? own.title() : Facts.Fact.words(path.substring(path.lastIndexOf('/') + 1));
        found.artist = own != null ? own.artist() : "";
        found.song = own != null ? own.path() : null;
        if (tune.getCategory() == SoundCategory.RECORDS && !tune.isRelative()) place(found, new Vec3d(tune.getX(), tune.getY(), tune.getZ()));
        return found;
    }

    Music.@Nullable Song own(@Nullable String path) {
        if (path == null) return null;
        for (Music.Song one : phone.music.songs()) if (one.path().equals(path)) return one;
        return null;
    }

    // ---------------------------------------------------------------- asking

    State state() {
        return state;
    }

    /** How long it has been listening, in milliseconds. */
    long listened() {
        return state == State.LISTENS ? clock.getAsLong() - since : 0;
    }

    @Nullable Found result() {
        return result;
    }

    boolean missed() {
        return missed;
    }

    /** Whoever has seen the answer is done with it. */
    void done() {
        result = null;
        missed = false;
    }

    /** @param aside from somewhere else than the app */
    void listen(boolean aside) {
        if (world == null) return;
        done();
        this.aside = aside;
        state = State.LISTENS;
        since = clock.getAsLong();
    }

    /** Writes down everything it hears, until somebody stops it. */
    void auto(boolean on) {
        done();
        state = on && world != null ? State.AUTO : State.RESTS;
        since = written = clock.getAsLong();
    }

    void stop() {
        state = State.RESTS;
        done();
    }

    /** For the button in the controls. */
    void toggle() {
        if (state == State.RESTS) listen(true);
        else stop();
    }

    void tick(MinecraftClient client) {
        var manager = client.getSoundManager();
        if (!registered && manager != null) {
            registered = true;
            manager.registerListener(this);
        }
        long now = clock.getAsLong();
        while (!heard.isEmpty() && now - heard.getFirst().time > REMEMBERS) heard.removeFirst();
        if (world == null || state == State.RESTS) return;
        if (state == State.AUTO) {
            write(now);
            return;
        }
        long listened = now - since;
        if (listened < LEAST) return;
        Heard best = best(now, JUST + listened);
        Found song = listened < BORING ? null : song();
        if (best != null && (best.noise.weight() >= GOOD || listened >= BORING && (song == null || best.noise.weight() > SOME))) found(found(best));
        else if (song != null) found(place(song));
        else if (listened > WAITS) {
            state = State.RESTS;
            missed = true;
            if (aside) phone.notices.post(App.SHAZAM, "found", App.SHAZAM.title(), Canvas.say("shazam.nothing"), () -> phone.open(App.SHAZAM));
        }
    }

    private @Nullable Heard best(long now, long back) {
        Heard best = null;
        for (Heard one : heard) if (one.noise.weight() > 0 && now - one.time <= back && (best == null || one.worth(now) >= best.worth(now))) best = one;
        return best;
    }

    private void found(Found one) {
        state = State.RESTS;
        result = one;
        add(one);
        if (!aside) return;
        String text = line(one);
        phone.island.tell(Canvas.Mark.HEARD, 0xFF4DA6FF, one.name);
        phone.notices.post(App.SHAZAM, "found", one.name, text.isEmpty() ? one.world : text, () -> {
            phone.open(App.SHAZAM);
            if (phone.page() instanceof ShazamPage page) page.show(one);
        });
    }

    /** Everything that's new, but nothing twice within a minute, as most mobs repeat themselves all the time. */
    private void write(long now) {
        Set<String> known = new HashSet<>();
        for (Found one : all()) {
            if (System.currentTimeMillis() - one.time > AGAIN) break;
            known.add(one.name + "/" + one.doing);
        }
        for (Heard one : List.copyOf(heard)) if (one.time > written && one.noise.weight() >= SOME && known.add(one.noise.name() + "/" + one.noise.doing())) add(found(one));
        written = now;
        if (ticks++ % 20 != 0) return;
        Found song = song();
        if (song != null && all().stream().limit(12).noneMatch(one -> one.music() && one.name.equals(song.name))) add(place(song));
    }

    private Found found(Heard of) {
        Found one = new Found();
        Noise noise = of.noise;
        one.name = noise.name();
        one.doing = noise.doing();
        one.mob = noise.mob();
        one.item = noise.item();
        one.danger = noise.danger();
        if (of.at != null) place(one, of.at);
        place(one);
        one.time -= clock.getAsLong() - of.time;
        return one;
    }

    private static void place(Found one, Vec3d at) {
        BlockPos pos = BlockPos.ofFloored(at);
        one.x = pos.getX();
        one.y = pos.getY();
        one.z = pos.getZ();
    }

    private static Found place(Found one) {
        var in = MinecraftClient.getInstance().world;
        one.time = System.currentTimeMillis();
        one.world = in == null ? Pin.OVERWORLD : Atlas.name(in);
        one.day = in == null ? 1 : in.getTimeOfDay() / 24000 + 1;
        return one;
    }

    // ---------------------------------------------------------------- the list

    /** The newest one first. */
    List<Found> all() {
        return world == null ? List.of() : saved().worlds.computeIfAbsent(world, key -> new ArrayList<>());
    }

    private void add(Found one) {
        List<Found> all = all();
        if (world == null) return;
        all.addFirst(one);
        while (all.size() > KEPT) all.removeLast();
        save();
    }

    void delete(Found one) {
        if (all().remove(one)) save();
        if (result == one) result = null;
    }

    private void save() {
        Saved now = saved();
        now.worlds.values().removeIf(List::isEmpty);
        Kept.write(file, now);
    }

    // ---------------------------------------------------------------- words

    /** What it was doing and where, as short as it gets. */
    static String line(Found one) {
        String where = where(one), doing = one.music() ? one.artist : one.doing;
        return doing == null || doing.isEmpty() ? where : where.isEmpty() ? doing : doing + ", " + where.toLowerCase(Locale.ROOT);
    }

    /** All of that if there's room, or else only what matters most: who made the song, or where the sound was. */
    static String fits(Canvas c, Found one, float size, float room) {
        String all = line(one), where = where(one);
        if (c.width(all) * size <= room) return all;
        return one.music() && one.artist != null && !one.artist.isEmpty() ? one.artist : where.isEmpty() ? all : where;
    }

    /** How far away it was, or -1 if nobody knows or it's in another world. */
    static float far(Found one) {
        var me = MinecraftClient.getInstance().player;
        var in = MinecraftClient.getInstance().world;
        if (me == null || in == null || !one.placed() || !Atlas.name(in).equals(one.world)) return -1;
        return (float) me.getEntityPos().distanceTo(new Vec3d(one.x + 0.5, one.y, one.z + 0.5));
    }

    /** Which way it is from where the player looks, clockwise in degrees. */
    static float turn(Found one) {
        var me = MinecraftClient.getInstance().player;
        if (me == null || !one.placed()) return 0;
        double x = one.x + 0.5 - me.getX(), z = one.z + 0.5 - me.getZ();
        return MathHelper.wrapDegrees((float) Math.toDegrees(Math.atan2(-x, z)) - me.getYaw());
    }

    static String where(Found one) {
        float far = far(one);
        if (far < 0) return "";
        int blocks = Math.round(far);
        if (blocks < 2) return Canvas.say("shazam.here");
        var me = MinecraftClient.getInstance().player;
        double up = me == null ? 0 : one.y - me.getY(), flat = me == null ? 0 : Math.hypot(one.x + 0.5 - me.getX(), one.z + 0.5 - me.getZ());
        if (Math.abs(up) > flat * 1.5) return Canvas.say(up > 0 ? "shazam.above" : "shazam.below", blocks);
        float turn = turn(one);
        return Canvas.say(Math.abs(turn) < 45 ? "shazam.ahead" : Math.abs(turn) > 135 ? "shazam.behind" : turn > 0 ? "shazam.right" : "shazam.left", blocks);
    }

    /** Siri's answer to "What was that sound?", from what's still remembered. */
    String told() {
        long now = clock.getAsLong();
        Heard best = best(now, 15_000);
        if (best == null) best = best(now, REMEMBERS);
        if (best == null) return Canvas.say("siri.no_sound");
        Found one = found(best);
        add(one);
        String doing = one.doing, where = where(one);
        if (!doing.isEmpty() && !Character.isUpperCase(doing.charAt(Math.min(1, doing.length() - 1)))) doing = Character.toLowerCase(doing.charAt(0)) + doing.substring(1);
        return one.name + (doing.isEmpty() ? "" : ", " + doing) + "." + (where.isEmpty() ? "" : " " + where + ".");
    }

    /** The answer to "What song is this?", or null if there's none. */
    @Nullable String sung() {
        Found one = song();
        if (one == null) return null;
        add(place(one));
        return one.artist == null || one.artist.isEmpty() ? one.name + "." : Canvas.say("siri.song", one.name, one.artist);
    }

    // ---------------------------------------------------------------- the island

    /** While it listens for somebody who isn't in the app, and as long as it writes everything down. */
    static final class Pill implements Island.Live {
        private final Phone phone;

        Pill(Phone phone) {
            this.phone = phone;
        }

        @Override
        public boolean on() {
            return phone.shazam.state != State.RESTS;
        }

        @Override
        public App app() {
            return App.SHAZAM;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            c.mark(Canvas.Mark.HEARD, x - 0.2F, y - 0.2F, size + 0.4F, 0xFF4DA6FF);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            MusicPage.wave(c, right - 4.4F, y, 4.2F, 0xFF4DA6FF, true);
        }

        @Override
        public float high() {
            return 22;
        }

        @Override
        public void large(Canvas c, float x, float y, float wide, float high) {
            Shazam shazam = phone.shazam;
            Found last = shazam.state == State.AUTO && !shazam.all().isEmpty() ? shazam.all().getFirst() : null;
            float middle = y + high / 2 + 1.5F, left = x + 5, text = left + 14.5F, room = x + wide - 19 - text;
            if (last == null) c.mark(Canvas.Mark.HEARD, left, middle - 6, 12, 0xFF4DA6FF);
            else ShazamPage.picture(c, phone, last, left, middle - 6, 12);
            c.bold(c.boldFit(last == null ? Canvas.say("shazam.listening") : last.name, 0.46F, room), text, middle - 4.4F, 0.46F, Canvas.WHITE);
            c.text(c.fit(last == null ? Canvas.say("shazam.auto") : fits(c, last, 0.36F, room), 0.36F, room), text, middle + 1.4F, 0.36F, 0xB3FFFFFF);
            Island.button(c, Canvas.Mark.STOP, x + wide - 10, middle, 11, 0xFF10395F, 0xFF4DA6FF, shazam::stop);
        }
    }
}
