package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calls for help, in both directions. This player's own one starts with the key on the phone's side or with few hearts, always counts down first so it can
 * still be stopped, and then tells the chosen contacts where the player is for as long as it's on. It only goes to players in the same world, as nobody
 * else could come. The one from somebody else is heard and seen whatever this phone is set to, except for the switch that's made for it, so there are
 * limits to how often one player can do that.
 */
final class Sos {
    static final String TOPIC = "Sos";

    enum State {
        NONE,
        /** The key is held, and there's something to slide. */
        SLIDES, COUNTS, ON,
        /** There was nobody to call. */
        NOBODY
    }

    /** What's known about a contact who's been called. */
    enum How {
        SENT, SEEN, COMING, TEXTED, GONE
    }

    static final class Helper {
        final UUID uuid;
        String name;
        How how = How.GONE;
        private long told;

        private Helper(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }
    }

    enum End {
        SAFE, DIED, OVER, LOST
    }

    /** Somebody else who needs help. */
    static final class Alarm {
        final String from, id;
        int x, y, z;
        String world = "";
        float health, most;
        /** Who or what is attacking them, if they know. */
        @Nullable String by;
        final long since = System.currentTimeMillis();
        long heard = since;
        /** Whether this player has looked at it, and whether they're on their way. */
        boolean seen, comes, loud;
        @Nullable End end;
        long ended;

        private Alarm(String from, String id) {
            this.from = from;
            this.id = id;
        }

        String title() {
            return Contacts.name(from);
        }

        Places.Place place() {
            return new Places.Place(title(), world, x, z, y);
        }

        /** Null while they're in another dimension. */
        @Nullable Toward way() {
            if (!world.equals(MapsPage.world())) return null;
            var game = MinecraftClient.getInstance().world;
            // Right where they can be seen, as numbers come only now and then.
            for (PlayerEntity one : game.getPlayers()) if (one.getGameProfile().name().equals(from)) return Toward.of(one.getX(), one.getY(), one.getZ());
            return Toward.of(x + 0.5, y, z + 0.5);
        }

        String hearts() {
            return Sos.hearts(health);
        }

        @Nullable String attacker() {
            return by == null ? null : by.startsWith("p:") ? Contacts.name(by.substring(2)) : Thing.word("entity", by.substring(2));
        }
    }

    /** What an alarm sounds like. A test doesn't want to hear it. */
    interface Siren {
        /** Goes on for another moment. */
        void sounds();
    }

    private static final Pattern PLACE = Pattern.compile("(help|at) ([0-9a-f]{4}) (-?\\d{1,8}) (-?\\d{1,5}) (-?\\d{1,8}) ([a-z0-9_.-]{1,40}:[a-z0-9_./-]{1,80}) (\\d{1,4}(?:\\.\\d)?) (\\d{1,4}(?:\\.\\d)?)(?: (p:[.*]?\\w{1,16}|e:[a-z0-9_.-]{1,40}:[a-z0-9_./-]{1,80}))?"),
        WORD = Pattern.compile("(got|coming|safe|died|over) ([0-9a-f]{4})");
    /** How long the key has to be held until something happens, and until it counts down. */
    static final long SHOWS = 600, HOLDS = 3000;
    static final long COUNT = 3000, COUNT_AUTO = 5000;
    private static final long LONGEST = 10 * 60_000, AGAIN = 60_000, TOLD = 5000, STRAIGHT = 1000, SILENCE = 45_000;
    /** How long an alarm is heard, how long its end can be read, and how often one player can call within a while. */
    private static final long LOUD = 10_000, READ = 6000, WHILE = 10 * 60_000;
    private static final int OFTEN = 3, MOST = 5;
    private final Phone phone;
    final SosScreen screen;
    final SosBanner banner;
    Siren siren;
    /** How a player without a phone gets it, which in a test is never the game's own chat. */
    BiConsumer<String, String> texts;

    private State state = State.NONE;
    private long since, held, calmed;
    private boolean auto, took, armed, opened;
    private String id = "";
    private int beeped;
    private final List<Helper> helpers = new ArrayList<>();
    private final List<Alarm> alarms = new ArrayList<>();
    private final Map<String, Deque<Long>> calls = new HashMap<>();

    Sos(Phone phone) {
        this.phone = phone;
        screen = new SosScreen(phone, this);
        banner = new SosBanner(phone, this);
        siren = () -> phone.tones.ring(SIREN, 400, true);
        texts = (to, text) -> phone.chats.send(to, text);
        phone.lines.listen(TOPIC, this::hear);
        phone.island.add(new Going());
    }

    void enter(@Nullable Path world) {
        here = world == null ? null : world.getFileName().toString();
        String name = here == null ? null : Facts.home();
        if (name != null && !name.equals(phone.look().placeNames.put(here, name))) phone.settings.changed();
        state = State.NONE;
        helpers.clear();
        alarms.clear();
        armed = false;
        held = 0;
    }

    // ---------------------------------------------------------------- who's called

    /** The folder of the server or world that the player's in, and all others with one, the latest first. */
    private @Nullable String here;
    private List<String> places = List.of();

    @Nullable String here() {
        return here;
    }

    List<String> places() {
        return places;
    }

    /** Which servers and worlds the phone has been in. */
    void look() {
        try (var all = Files.list(phone.settings.folder())) {
            places = all.filter(one -> one.getFileName().toString().matches("(world|server)_.+") && Files.isDirectory(one)).sorted(Comparator.comparingLong(Sos::changed).reversed())
                .map(one -> one.getFileName().toString()).filter(one -> !one.equals(here)).toList();
        } catch (IOException e) {
            places = List.of();
        }
    }

    private static long changed(Path folder) {
        try {
            return Files.getLastModifiedTime(folder).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    /** What it's called in the game's own lists. One from before the phone knew that has only its folder. */
    String title(String place) {
        String name = phone.look().placeNames.get(place);
        return name != null ? name : place.replaceFirst("^(world|server)_", "").replaceFirst("_(\\d{2,5})$", ":$1");
    }

    /** Whether contacts were chosen only for that one. */
    boolean own(@Nullable String place) {
        return place != null && phone.look().sosPlaces.containsKey(place);
    }

    /** Whose they are there, or with null everywhere that has none of its own. */
    List<Contacts.Contact> chosen(@Nullable String place) {
        List<String> who = own(place) ? phone.look().sosPlaces.get(place) : phone.look().sosTo;
        return phone.contacts.all().stream().filter(one -> one.uuid != null && !one.blocked && who.contains(one.uuid.toString())).toList();
    }

    /** The chosen contacts for where the player is, as far as they're still in the address book. */
    List<Contacts.Contact> chosen() {
        return chosen(here);
    }

    /** Whether there's anybody to call anywhere. */
    boolean anybody() {
        return !chosen(null).isEmpty() || phone.look().sosPlaces.keySet().stream().anyMatch(place -> !chosen(place).isEmpty());
    }

    void choose(Contacts.Contact one) {
        choose(null, one);
    }

    /** Whoever changes something for one place starts with the usual ones there. */
    void choose(@Nullable String place, Contacts.Contact one) {
        if (one.uuid == null) return;
        Look look = phone.look();
        List<String> who = place == null ? look.sosTo : look.sosPlaces.computeIfAbsent(place, name -> new ArrayList<>(look.sosTo));
        String key = one.uuid.toString();
        if (!who.remove(key)) who.add(key);
        phone.settings.changed();
    }

    /** That place has the usual ones again. */
    void usual(String place) {
        phone.look().sosPlaces.remove(place);
        phone.settings.changed();
    }

    boolean ready() {
        return !phone.battery.dead() && !chosen().isEmpty();
    }

    private static @Nullable String here(UUID uuid) {
        var server = MinecraftClient.getInstance().getNetworkHandler();
        PlayerListEntry one = server == null ? null : server.getPlayerListEntry(uuid);
        return one == null ? null : one.getProfile().name();
    }

    /** Whether there's a way to somebody in this world. */
    private boolean reaches(UUID uuid) {
        String name = here(uuid);
        return name != null && (phone.lines.reaches(name) || phone.look().sosTexts);
    }

    // ---------------------------------------------------------------- starting and stopping it

    State state() {
        return state;
    }

    /** Whether all of the glass is about it, and not only the island. */
    boolean opened() {
        return state != State.NONE && (state != State.ON || opened);
    }

    void opened(boolean open) {
        opened = open;
    }

    long since() {
        return since;
    }

    List<Helper> helpers() {
        return helpers;
    }

    /** What's left of the countdown, from 1 to 0. */
    float left() {
        return Math.clamp(1 - (System.currentTimeMillis() - since) / (float) (auto ? COUNT_AUTO : COUNT), 0, 1);
    }

    int count() {
        return (int) Math.ceil(left() * (auto ? COUNT_AUTO : COUNT) / 1000F);
    }

    /** How long the key has been held, up to when it counts, from 0 to 1. */
    float holds() {
        return held == 0 ? 0 : Math.clamp((System.currentTimeMillis() - held - SHOWS) / (float) (HOLDS - SHOWS), 0, 1);
    }

    /** Before every picture. @param down whether the key on the side is held right now */
    void holding(boolean down) {
        long now = System.currentTimeMillis();
        if (!down) {
            held = 0;
            return;
        }
        if (held == 0) {
            held = now;
            took = false;
        }
        if (!phone.look().sosHold || !ready() || now - held < SHOWS) return;
        if (!took && (state == State.NONE || state == State.ON)) {
            if (state == State.NONE) to(State.SLIDES);
            opened = true;
        }
        took = true;
        if (state == State.SLIDES && now - held >= HOLDS) count(false);
    }

    /** Whether the key was held for this, and doesn't lock the phone when it's let go. */
    boolean took() {
        return took;
    }

    private void to(State next) {
        state = next;
        since = System.currentTimeMillis();
        beeped = 0;
    }

    void count(boolean auto) {
        this.auto = auto;
        opened = true;
        to(State.COUNTS);
    }

    /** The key for the phone stops a countdown first. */
    boolean key() {
        if (state != State.COUNTS || phone.up()) return false;
        cancel();
        return true;
    }

    /** Before anybody was called. */
    void cancel() {
        if (state == State.ON) return;
        if (state == State.COUNTS) calmed = System.currentTimeMillis();
        state = State.NONE;
    }

    void call() {
        id = com.studiobing.ophone.far.Letter.newId().substring(0, 4);
        helpers.clear();
        for (Contacts.Contact one : chosen()) helpers.add(new Helper(one.uuid, one.name));
        boolean any = false;
        for (Helper one : helpers) any |= help(one);
        to(any ? State.ON : State.NOBODY);
        opened = true;
        calmed = System.currentTimeMillis();
        if (!any) helpers.clear();
    }

    private boolean help(Helper one) {
        String name = here(one.uuid), text = place("help");
        if (name == null || text == null) return false;
        one.name = name;
        one.told = System.currentTimeMillis();
        if (phone.lines.tell(name, TOPIC, text)) one.how = How.SENT;
        else if (phone.look().sosTexts) {
            Pin pin = Pin.here();
            if (pin == null) return false;
            texts.accept(name, Canvas.say("sos.text", pin.text()));
            one.how = How.TEXTED;
        } else return false;
        return true;
    }

    /** It's over, and everybody hears about that. */
    void safe() {
        if (state != State.ON) return;
        for (Helper one : helpers) if (one.how == How.TEXTED && here(one.uuid) != null) texts.accept(here(one.uuid), Canvas.say("sos.text_safe"));
        over("safe");
    }

    private void over(String how) {
        for (Helper one : helpers) {
            String name = here(one.uuid);
            if (name != null && one.how != How.TEXTED && one.how != How.GONE) phone.lines.tell(name, TOPIC, how + " " + id);
        }
        state = State.NONE;
        helpers.clear();
        calmed = System.currentTimeMillis();
    }

    /** Where the player is and how they are, in one short line. */
    private @Nullable String place(String start) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null) return null;
        String by = attacker(player);
        return start + " " + id + " " + player.getBlockX() + " " + player.getBlockY() + " " + player.getBlockZ() + " " + Atlas.name(client.world) + " " + half(player.getHealth()) + " " + half(player.getMaxHealth())
            + (by == null ? "" : " " + by);
    }

    private static String half(float health) {
        return String.valueOf(Math.round(Math.max(0, health)));
    }

    static String hearts(float health) {
        return (Math.round(health) / 2F + "").replaceFirst("\\.0$", "");
    }

    /** Whoever has just hurt the player. Somebody who can't be seen stays a secret. */
    private static @Nullable String attacker(ClientPlayerEntity player) {
        var source = player.getRecentDamageSource();
        var one = source == null ? null : source.getAttacker();
        if (!(one instanceof LivingEntity) || one == player || one.isInvisible()) return null;
        return one instanceof PlayerEntity other ? "p:" + other.getGameProfile().name() : "e:" + Registries.ENTITY_TYPE.getId(one.getType());
    }

    // ---------------------------------------------------------------- what others say

    private void hear(String from, String text, boolean here) {
        if (!here) return;
        Matcher word = WORD.matcher(text), place = PLACE.matcher(text);
        if (place.matches()) placed(from, place);
        if (!word.matches()) return;
        String what = word.group(1), which = word.group(2);
        if (what.equals("got") || what.equals("coming")) {
            if (state == State.ON && which.equals(id)) for (Helper one : helpers) {
                if (!one.name.equals(from) || one.how == How.TEXTED) continue;
                if (what.equals("coming") && one.how != How.COMING) phone.island.tell(Canvas.Mark.WALK, 0xFF30D158, Contacts.name(from));
                one.how = what.equals("coming") || one.how == How.COMING ? How.COMING : How.SEEN;
            }
            return;
        }
        for (Alarm one : alarms) if (one.from.equals(from) && one.id.equals(which) && one.end == null) end(one, what.equals("safe") ? End.SAFE : what.equals("died") ? End.DIED : End.OVER);
    }

    private @Nullable Alarm of(String from, String id) {
        for (Alarm one : alarms) if (one.from.equals(from) && one.id.equals(id)) return one;
        return null;
    }

    private void placed(String from, Matcher said) {
        Alarm one = of(from, said.group(2));
        boolean help = said.group(1).equals("help");
        if (one == null) {
            if (!help || !takes(from)) return;
            one = start(from, said.group(2));
        } else if (one.end != null && one.end != End.LOST) return;
        one.x = Integer.parseInt(said.group(3));
        one.y = Integer.parseInt(said.group(4));
        one.z = Integer.parseInt(said.group(5));
        one.world = said.group(6);
        one.health = Float.parseFloat(said.group(7));
        one.most = Float.parseFloat(said.group(8));
        if (said.group(9) != null) one.by = said.group(9);
        one.heard = System.currentTimeMillis();
        one.end = null;
        if (help) phone.lines.tell(from, TOPIC, (one.comes ? "coming " : "got ") + one.id);
    }

    /** Not from somebody who has called too often, and not at all while it's turned off. */
    private boolean takes(String from) {
        if (!phone.look().sosAlerts || phone.battery.dead() || !phone.look().unknownMessages && phone.chats.unknown(from)) return false;
        long now = System.currentTimeMillis();
        Deque<Long> before = calls.computeIfAbsent(from, key -> new ArrayDeque<>());
        while (!before.isEmpty() && now - before.peekFirst() > WHILE) before.pollFirst();
        return before.size() < OFTEN && alarms.size() < MOST;
    }

    private Alarm start(String from, String id) {
        long now = System.currentTimeMillis();
        Deque<Long> before = calls.get(from);
        Alarm one = new Alarm(from, id);
        // Loud only for people this player knows, and not again right after the last time.
        one.loud = !phone.chats.unknown(from) && (before.isEmpty() || now - before.peekLast() > AGAIN);
        before.addLast(now);
        alarms.removeIf(old -> old.from.equals(from));
        alarms.add(one);
        phone.notices.remove(App.FINDMY, "sos " + from);
        phone.notices.post(App.FINDMY, "sos " + from, one.title(), Canvas.say("sos.needs"), () -> one.seen = one.loud = false);
        // It has a banner of its own, which is there for longer.
        phone.notices.hide();
        return one;
    }

    private void end(Alarm one, End how) {
        one.end = how;
        one.ended = System.currentTimeMillis();
        one.loud = false;
        phone.notices.remove(App.FINDMY, "sos " + one.from);
    }

    /** The one that matters the most: somebody nobody has looked at yet. */
    @Nullable Alarm alarm() {
        Alarm best = null;
        for (Alarm one : alarms) if (best == null || rank(one) < rank(best)) best = one;
        return best;
    }

    private static int rank(Alarm one) {
        return one.end != null ? 2 : one.seen ? 1 : 0;
    }

    void dismiss(Alarm one) {
        one.seen = true;
        one.loud = false;
        if (one.end != null) alarms.remove(one);
    }

    /** The way there, and they hear that somebody's coming. */
    void goes(Alarm one) {
        dismiss(one);
        if (!one.comes) phone.lines.tell(one.from, TOPIC, "coming " + one.id);
        one.comes = true;
        phone.findmy.guide(one::place);
    }

    // ---------------------------------------------------------------- what goes on by itself

    void tick(MinecraftClient client) {
        long now = System.currentTimeMillis();
        ClientPlayerEntity player = client.player;
        if (player != null) mine(client, player, now);
        boolean loud = false;
        for (Alarm one : alarms) {
            if (one.end == null && now - one.heard > SILENCE) end(one, End.LOST);
            // Taking the phone out is enough to have heard it.
            if (phone.up() || now - one.since > LOUD) one.loud = false;
            loud |= one.loud;
        }
        alarms.removeIf(one -> one.end != null && now - one.ended > READ && !(phone.up() && !one.seen));
        if (loud) siren.sounds();
    }

    private void mine(MinecraftClient client, ClientPlayerEntity player, long now) {
        boolean dead = player.isDead() || player.getHealth() <= 0;
        if (state == State.COUNTS) {
            if (dead || phone.battery.dead()) cancel();
            else if (now - since >= (auto ? COUNT_AUTO : COUNT)) call();
            else if (count() != beeped) {
                beeped = count();
                if (!phone.settings.muted()) Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.5F, 0.4F);
            }
        }
        if (state == State.NOBODY && now - since > READ) state = State.NONE;
        if (state == State.ON) {
            if (dead) over("died");
            else if (now - since > LONGEST || phone.battery.dead()) over("over");
            else for (Helper one : helpers) tell(one, now);
        }
        low(client, player, dead, now);
    }

    /** Where the player is by now. Somebody who comes later hears of it too, and whoever hasn't answered hears it again. */
    private void tell(Helper one, long now) {
        String name = here(one.uuid);
        if (name == null || one.how == How.TEXTED) return;
        if (now - one.told < (one.how != How.GONE && phone.lines.straight(name) ? STRAIGHT : TOLD)) return;
        if (one.how == How.GONE || one.how == How.SENT) {
            one.told = now;
            help(one);
            return;
        }
        String text = place("at");
        one.told = now;
        if (text != null) phone.lines.tell(name, TOPIC, text);
    }

    /** Only once each time it gets that bad, and only if there's somebody who can come. */
    private void low(MinecraftClient client, ClientPlayerEntity player, boolean dead, long now) {
        int least = phone.look().sosHearts * 2;
        if (player.getHealth() >= Math.min(player.getMaxHealth(), least + 4)) armed = true;
        if (!armed || dead || !phone.look().sosLow || state != State.NONE || player.getHealth() > least || now - calmed < AGAIN || !ready()) return;
        if (client.interactionManager != null && !client.interactionManager.getCurrentGameMode().isSurvivalLike()) return;
        armed = false;
        if (chosen().stream().anyMatch(one -> reaches(one.uuid))) count(true);
    }

    /** In the island as long as it's on, whoever it's about. */
    private final class Going implements Island.Live {
        private @Nullable Alarm other() {
            for (Alarm one : alarms) if (one.end == null && one.seen) return one;
            return null;
        }

        @Override
        public boolean on() {
            return state == State.ON || other() != null;
        }

        @Override
        public App app() {
            return App.FINDMY;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            c.mark(Canvas.Mark.SOS, x, y, size, 0xFFFF453A);
        }

        private String words() {
            Alarm one = state == State.ON ? null : other();
            if (one == null) return CallsPage.length((int) ((System.currentTimeMillis() - since) / 1000));
            Toward way = one.way();
            return way == null ? "" : String.valueOf(Math.round(way.far()));
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            c.boldRight(words(), right, y + 0.85F, 0.36F, 0xFFFF6961);
        }

        @Override
        public float room(Canvas c) {
            return c.boldWidth(words()) * 0.36F;
        }

        @Override
        public boolean seen(@Nullable Page page) {
            return opened();
        }

        @Override
        public void tap(Phone phone) {
            Alarm one = other();
            if (state == State.ON) opened = true;
            else if (one != null) one.seen = false;
        }
    }

    // ---------------------------------------------------------------- what it sounds like

    /** Three tones that go up, over and over, like nothing else on the phone. */
    static final Tones.Choice SIREN = new Tones.Choice("sos", false, null, Sos::sound);

    private static short[] sound() {
        int length = (int) (Reel.RATE * 1.25);
        short[] all = new short[length * 2];
        double turn = 0;
        for (int i = 0; i < length; i++) {
            double at = i / (double) Reel.RATE, in = at % 0.3;
            if (at >= 0.9 || in > 0.25) continue;
            turn += Math.PI * 2 * (820 + 760 * in / 0.25) / Reel.RATE;
            double edge = Math.min(1, Math.min(in, 0.25 - in) / 0.008), value = (Math.sin(turn) + 0.28 * Math.sin(turn * 3) + 0.12 * Math.sin(turn * 5)) * edge * 0.3;
            all[i * 2] = all[i * 2 + 1] = (short) (value * Short.MAX_VALUE);
        }
        return all;
    }
}
