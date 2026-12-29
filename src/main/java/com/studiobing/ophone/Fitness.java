package com.studiobing.ophone;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * How much the player moves in the game, on each real day. Everything's counted here from where the player is in every tick, so it works on every server,
 * and what isn't moving, like being teleported, doesn't count.
 */
final class Fitness {
    enum Ring {
        /** Energy, as on a watch. */
        MOVE(0xFFE8003A, 0xFFFF3C8C, 400, 10, 50, 5000),
        /** Minutes with some effort in them. */
        EXERCISE(0xFF3BDD00, 0xFFB8FF00, 30, 5, 5, 600),
        /** Chunks that the player has been to on that day. */
        EXPLORE(0xFF00B4E8, 0xFF00FAD0, 100, 10, 10, 5000);

        /** Where its color starts and ends. */
        final int from, to;
        final int goal, step, least, most;

        Ring(int from, int to, int goal, int step, int least, int most) {
            this.from = from;
            this.to = to;
            this.goal = goal;
            this.step = step;
            this.least = least;
            this.most = most;
        }

        /** For words and bars. */
        int color() {
            return this == MOVE ? 0xFFFA2A5B : this == EXERCISE ? 0xFF9DFA00 : 0xFF00E5E5;
        }

        String id() {
            return "fitness." + name().toLowerCase(java.util.Locale.ROOT);
        }

        String title() {
            return Canvas.say(id());
        }

        String unit() {
            return Canvas.say(id() + ".unit");
        }
    }

    /** The ways to get around, each with how much energy a block of it takes. */
    enum Kind {
        WALK(0.05F), SPRINT(0.075F), SWIM(0.15F), GLIDE(0.012F), CLIMB(0.3F), RIDE(0.02F), BOAT(0.04F), FALL(0);

        final float energy;

        Kind(float energy) {
            this.energy = energy;
        }

        String title() {
            return Canvas.say("fitness.kind." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** Where in {@link FitnessDay#deeds} they are. */
    static final int MINED = 0, PLACED = 1, HITS = 2;

    /** What to do when something's been reached. */
    interface News {
        /** @param all whether it was the last one that was open */
        void closed(Ring ring, boolean all);

        void earned(Award award);
    }

    /** What the player's body does right now. There's only one of it, which is filled in again for every tick. */
    static final class Body {
        /** Someone else after dying or joining, and somewhere else after going through a portal. */
        @Nullable Object self, world;
        double x, y, z;
        /** How fast the game thinks the player is, in blocks a tick. */
        double speed;
        boolean ground, sprints, swims, wet, glides, climbs, flies, rides, boats, breaks, ghost;
        long chunk;

        void read(MinecraftClient client, ClientPlayerEntity player) {
            Vec3d velocity = player.getVelocity();
            Entity on = player.getVehicle();
            self = player;
            world = client.world;
            x = player.getX();
            y = player.getY();
            z = player.getZ();
            speed = velocity.length();
            ground = player.isOnGround();
            sprints = player.isSprinting();
            swims = player.isSwimming();
            wet = player.isTouchingWater();
            glides = player.isGliding();
            climbs = !ground && player.isClimbing();
            flies = player.getAbilities().flying;
            ghost = player.isSpectator();
            boats = on instanceof AbstractBoatEntity;
            rides = on != null && !boats;
            breaks = client.interactionManager != null && client.interactionManager.isBreakingBlock();
            chunk = player.getChunkPos().toLong();
        }
    }

    private static final class Saved {
        int[] goals;
        /** By date. */
        TreeMap<String, String> days = new TreeMap<>();
        /** Everything there's ever been, as days are forgotten after a while. */
        double[] kinds, deeds;
        double chunks;
        /** Names of awards, and the day of each. */
        Map<String, String> awards = new TreeMap<>();
        /** The chunks of the last day, so they don't count again after a break. */
        String been;
    }

    private static final int MOST = 400, SECOND = 20, MINUTE = 60 * SECOND, KEEP = 3 * MINUTE, CHUNKS = 20_000;
    private static final float STEP = 0.75F, JUMP = 0.15F, BREAK = 0.012F, PLACE = 0.1F, HIT = 0.5F, EFFORT = 10;
    /** The farthest anything takes somebody in a tick. Everything else is a teleport. */
    private static final double FAST = 5;

    private final Path file;
    private final News news;
    /** What time it is. */
    Supplier<LocalDateTime> clock = LocalDateTime::now;
    private final Saved saved;
    private final Map<LocalDate, FitnessDay> read = new HashMap<>();
    private FitnessDay today;
    private int hour;
    private final LongOpenHashSet been = new LongOpenHashSet();
    /** So the same place in another world isn't the same place. */
    private long salt;
    private final Body body = new Body();

    private @Nullable Object lastSelf, lastWorld;
    private double lastX, lastY, lastZ;
    private long lastChunk;
    private boolean wasGround;
    private int air, ticks;
    private double fallen;
    /** The energy of this minute, and whether there's been enough. */
    private float effort;
    private boolean counted, changed;
    /** All rings have just been closed, which should be seen the next time the app is open. */
    boolean party;

    Fitness(Path file, News news) {
        this.file = file;
        this.news = news;
        Saved in = Kept.read(file, Saved.class);
        saved = in == null ? new Saved() : in;
        int count = Ring.values().length;
        saved.goals = saved.goals == null ? new int[count] : Arrays.copyOf(saved.goals, count);
        for (Ring ring : Ring.values()) if (saved.goals[ring.ordinal()] < ring.least) saved.goals[ring.ordinal()] = ring.goal;
        saved.kinds = saved.kinds == null ? new double[Kind.values().length] : Arrays.copyOf(saved.kinds, Kind.values().length);
        saved.deeds = saved.deeds == null ? new double[3] : Arrays.copyOf(saved.deeds, 3);
        if (saved.days == null) saved.days = new TreeMap<>();
        if (saved.awards == null) saved.awards = new TreeMap<>();
        saved.days.values().removeIf(java.util.Objects::isNull);
        remember();
        begin(clock.get());
    }

    // ---------------------------------------------------------------- what's asked by others

    int steps() {
        return (int) FitnessDay.sum(today.steps);
    }

    /** How much of each ring is closed today. */
    float[] rings() {
        return today.parts();
    }

    FitnessDay today() {
        return today;
    }

    /** What was done on that day, or null if there was nothing. */
    @Nullable FitnessDay day(LocalDate date) {
        if (date.equals(today.date)) return today;
        if (read.containsKey(date)) return read.get(date);
        String text = saved.days.get(date.toString());
        FitnessDay day = text == null ? null : FitnessDay.read(date, text, saved.goals);
        read.put(date, day);
        return day;
    }

    /** The first day there is, which can be today. */
    LocalDate first() {
        for (String one : saved.days.keySet()) {
            LocalDate date = date(one);
            if (date != null) return date;
        }
        return today.date;
    }

    private static @Nullable LocalDate date(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeException e) {
            return null;
        }
    }

    int goal(Ring ring) {
        return saved.goals[ring.ordinal()];
    }

    /** From today on. */
    void goal(Ring ring, int goal) {
        saved.goals[ring.ordinal()] = today.goals[ring.ordinal()] = Math.clamp(goal, ring.least, ring.most);
        changed = true;
    }

    /** Since the phone's first day. */
    double total(Kind kind) {
        return saved.kinds[kind.ordinal()];
    }

    double total(int deed) {
        return saved.deeds[deed];
    }

    double chunks() {
        return saved.chunks;
    }

    /** How many days in a row until today all rings were closed, or the one. Today only counts once it's done. */
    int streak(@Nullable Ring ring) {
        int days = 0;
        LocalDate date = today.date;
        if (!done(today, ring)) date = date.minusDays(1);
        for (FitnessDay day = day(date); day != null && done(day, ring) && days < MOST; day = day(date)) {
            days++;
            date = date.minusDays(1);
        }
        return days;
    }

    private static boolean done(FitnessDay day, @Nullable Ring ring) {
        return ring == null ? day.closed() : day.closed(ring);
    }

    /** When it was earned, or null. */
    @Nullable LocalDate earned(Award award) {
        String day = saved.awards.get(award.name());
        return day == null ? null : date(day);
    }

    /** The ones that have been earned, the newest first. */
    List<Award> earned() {
        return Arrays.stream(Award.values()).filter(one -> earned(one) != null).sorted(java.util.Comparator.comparing((Award one) -> earned(one)).reversed()).toList();
    }

    // ---------------------------------------------------------------- counting

    /** @param world a name for the world or server that's been joined */
    void enter(String world) {
        salt = world.hashCode() * 0x9E3779B97F4A7C15L;
        lastSelf = null;
        save();
    }

    void tick(MinecraftClient client) {
        if (ticks % SECOND == 0) {
            if (client.world.getRegistryKey() == World.NETHER) earn(Award.NETHER);
            else if (client.world.getRegistryKey() == World.END) earn(Award.END);
            if (ticks % KEEP == KEEP - SECOND) save();
        }
        body.read(client, client.player);
        count(body);
    }

    /** One tick of it. */
    void count(Body b) {
        if (ticks++ % SECOND == 0) {
            LocalDateTime now = clock.get();
            if (!now.toLocalDate().equals(today.date)) begin(now);
            hour = now.getHour();
            tell();
        }
        if (ticks % MINUTE == 0) {
            effort = 0;
            counted = false;
            awards();
        }
        boolean same = b.self == lastSelf && b.world == lastWorld;
        double dx = b.x - lastX, dy = b.y - lastY, dz = b.z - lastZ, flat = Math.sqrt(dx * dx + dz * dz), far = Math.sqrt(flat * flat + dy * dy);
        boolean carried = b.rides || b.boats || b.glides;
        lastSelf = b.self;
        lastWorld = b.world;
        lastX = b.x;
        lastY = b.y;
        lastZ = b.z;
        if (!same || b.ghost || far > (carried ? FAST : Math.min(FAST, 1.5 + 2.2 * b.speed))) {
            wasGround = b.ground;
            fallen = 0;
            lastChunk = Long.MIN_VALUE;
            return;
        }
        if (b.chunk != lastChunk) {
            lastChunk = b.chunk;
            chunk(b);
        }
        air = b.ground ? 0 : air + 1;
        if (far > 0.0005) move(b, dy, flat, far);
        if (b.ground && fallen > 0) {
            // A jump isn't a fall.
            if (fallen > 2) go(Kind.FALL, fallen);
            fallen = 0;
        }
        if (b.breaks) spend(BREAK);
        if (wasGround && !b.ground && dy > 0.3 && !b.climbs && !b.wet && !carried) spend(JUMP);
        wasGround = b.ground;
    }

    private void move(Body b, double dy, double flat, double far) {
        boolean falls = !b.ground && !b.climbs && !b.wet && !b.flies && !b.glides && !b.rides && !b.boats;
        if (falls && dy < 0) fallen -= dy;
        if (!falls && !b.ground) fallen = 0;
        if (b.boats) go(Kind.BOAT, flat);
        else if (b.rides) go(Kind.RIDE, flat);
        else if (b.glides) go(Kind.GLIDE, far);
        else if (b.flies) return;
        else if (b.climbs) {
            if (dy > 0) go(Kind.CLIMB, dy);
        } else if (b.swims || b.wet && !b.ground) go(Kind.SWIM, b.swims ? far : flat);
        else if (air < SECOND) {
            go(b.sprints ? Kind.SPRINT : Kind.WALK, flat);
            today.steps[hour] += (float) flat / STEP;
        }
    }

    private void go(Kind kind, double far) {
        today.kinds[kind.ordinal()] += (float) far;
        saved.kinds[kind.ordinal()] += far;
        if (kind != Kind.FALL) today.blocks[hour] += (float) far;
        spend((float) far * kind.energy);
        changed = true;
    }

    private void spend(float energy) {
        today.rings[Ring.MOVE.ordinal()][hour] += energy;
        effort += energy;
        if (!counted && effort >= EFFORT) {
            counted = true;
            today.rings[Ring.EXERCISE.ordinal()][hour]++;
        }
        changed = true;
    }

    private void chunk(Body b) {
        long key = b.chunk * 0xD6E8FEB86659FD93L ^ salt ^ (b.world instanceof World world ? world.getRegistryKey().getValue().hashCode() * 0x632BE59BD9B4E019L : 0);
        // As many as will ever be needed, and half as long in the file.
        key = (key ^ key >>> 32) & 0xFFFFFFFFL;
        if (been.contains(key)) return;
        if (been.size() < CHUNKS) been.add(key);
        today.rings[Ring.EXPLORE.ordinal()][hour]++;
        saved.chunks++;
        changed = true;
    }

    void mined() {
        deed(MINED, 0);
    }

    void placed() {
        deed(PLACED, PLACE);
    }

    void hit() {
        deed(HITS, HIT);
    }

    private void deed(int what, float energy) {
        today.deeds[what]++;
        saved.deeds[what]++;
        spend(energy);
    }

    // ---------------------------------------------------------------- news

    private void tell() {
        for (Ring ring : Ring.values()) {
            int bit = 1 << ring.ordinal();
            if ((today.told & bit) != 0 || !today.closed(ring)) continue;
            today.told |= bit;
            boolean all = today.closed();
            party |= all;
            changed = true;
            news.closed(ring, all);
            if (!all) continue;
            earn(Award.RINGS);
            int days = streak(null);
            if (days >= 7) earn(Award.WEEK);
            if (days >= 30) earn(Award.MONTH);
        }
    }

    private void awards() {
        for (Award award : Award.values()) if (!saved.awards.containsKey(award.name()) && award.part(this) >= 1) earn(award);
    }

    private void earn(Award award) {
        if (saved.awards.putIfAbsent(award.name(), today.date.toString()) != null) return;
        changed = true;
        news.earned(award);
    }

    // ---------------------------------------------------------------- days and the file

    /** A day starts, which is one from before if the game was closed in between. */
    private void begin(LocalDateTime now) {
        LocalDate date = now.toLocalDate();
        if (today != null) saved.days.put(today.date.toString(), today.write());
        read.clear();
        String text = saved.days.get(date.toString());
        if (text == null) been.clear();
        today = text == null ? new FitnessDay(date, saved.goals) : FitnessDay.read(date, text, saved.goals);
        hour = now.getHour();
        effort = 0;
        counted = false;
        lastChunk = Long.MIN_VALUE;
        while (saved.days.size() > MOST) saved.days.pollFirstEntry();
    }

    private void remember() {
        if (saved.been == null) return;
        try {
            var chunks = ByteBuffer.wrap(Base64.getDecoder().decode(saved.been)).asIntBuffer();
            while (chunks.hasRemaining()) been.add(chunks.get() & 0xFFFFFFFFL);
        } catch (IllegalArgumentException e) {
            OPhone.LOG.warn("oPhone couldn't read where the player has been today", e);
        }
    }

    void save() {
        if (!changed) return;
        changed = false;
        Saved copy = new Saved();
        copy.goals = saved.goals.clone();
        saved.days.put(today.date.toString(), today.write());
        copy.days = new TreeMap<>(saved.days);
        copy.kinds = saved.kinds.clone();
        copy.deeds = saved.deeds.clone();
        copy.chunks = saved.chunks;
        copy.awards = new TreeMap<>(saved.awards);
        ByteBuffer chunks = ByteBuffer.allocate(been.size() * 4);
        been.forEach((long key) -> chunks.putInt((int) key));
        Chores.later(() -> {
            copy.been = Base64.getEncoder().encodeToString(chunks.array());
            Kept.write(file, copy);
        });
    }
}
