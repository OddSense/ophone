package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Arm;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** The phone: whether it's out, which app is open, and everything that apps ask of it. */
public final class Phone {
    enum Where {
        AWAY,
        /** In the hand at the side, while playing. */
        HAND,
        /** In front of the face, with the mouse as the finger. */
        CLOSE,
        /** In front of the face to take a photo, with the mouse to look around. */
        AIM
    }

    /** Chrome takes a lot of memory, so it's closed when nobody has looked at the phone for this long. */
    private static final int REST_AFTER = 20 * 60 * 10;
    private static final int VOLUME_SHOWN = 1400, OPENING = 230;
    /** The middle of the hand that takes a selfie, from the middle of the phone and in its own pixels. */

    final Settings settings;
    final Web web;
    final Photos photos;
    final Stickers stickers;
    final Notices notices;
    final Tones tones;
    /** Whether a call was still waiting for somebody a moment ago. */
    private boolean rang;
    final Contacts contacts;
    final Chats chats;
    /** What apps tell other phones. */
    final Lines lines = new Lines(this);
    final Roster roster = new Roster(this);
    final Feed feed;
    final Profiles profiles;
    final Backdrops backdrops;
    final Facades facades = new Facades(this);
    final Reports reports;
    final Calls calls;
    /** This player's own live, and the one of somebody else that's being watched. */
    final OnAir air = new OnAir(this);
    private final OnAir.Pill onAir = new OnAir.Pill(this);
    private @Nullable Watching watching;
    final Atlas atlas = new Atlas();
    final Grounds grounds = new Grounds(atlas);
    final Places places;
    final Home home;
    final Shade shade;
    private final Banner banner = new Banner(this);
    final Weather weather = new Weather();
    final Notes notes;
    final Boards boards;
    final Music music;
    private final SitePlayer site;
    /** Whether the last one to play something was a music site. */
    private boolean theirs, sang;
    final Films films = new Films(this);
    final Fitness fitness;
    final Memos memos;
    private final MemoLive memo = new MemoLive(this);
    /** What's said to others and what they've said, what they've left here, and what this player leaves for somebody. */
    final Voices voices;
    final Voicemail voicemail;
    final Beep beep = new Beep(this);
    private final Lives.Call call = new Lives.Call(this);
    final Turner turner = new Turner(this);
    final Siri siri = new Siri(this);
    final SoftwareUpdate update = new SoftwareUpdate(this);
    AirDrop airdrop = new AirDrop(this);
    final DropSheet drops = new DropSheet(this);
    final Battery battery;
    final Clock clock;
    final Calendar calendar;
    final Reminders reminders;
    final ScreenTime screen;
    final FindMy findmy;
    final Sos sos;
    final Trades trades;
    final Shazam shazam;
    final Goings goings;
    final Island island = new Island(this);
    private final Torch torch = new Torch(this);
    /** Pictures of what's on it. */
    final Snaps snaps = new Snaps(this);
    final LockScreen front = new LockScreen(this);
    final Ringing ringing = new Ringing(this);
    /** The wallpaper and whatever's open, as they look through frosted glass. */
    final Frost wall = new Frost(), below = new Frost();
    /** The open page without its bars and buttons, for the glass that those are made of. */
    private final Frost under = new Frost();
    /** Whether the open website and the songs made a sound a moment ago. */
    private boolean loud, tunes;
    final Cameras cameras = new Cameras(this);
    /** The website that wants the microphone or the camera, and the way to tell it. */
    private @Nullable Question question;

    record Question(@Nullable App app, String who, Web.Wish wish, Consumer<Boolean> answer) {
    }

    /** What websites in the browser may use, until the game closes. */
    private final Set<String> allowed = new HashSet<>();

    private Where where = Where.AWAY;
    private final Map<App, Page> pages = new EnumMap<>(App.class);
    /** What's open, or null for the home screen. */
    private @Nullable Page page;
    /** Just closed, and still on its way back into its icon. */
    private @Nullable Page leaving;
    private long changed = -OPENING;
    /** Straight to another app, without the home screen in between. */
    private boolean jumped;
    private final List<App> recents = new ArrayList<>();
    final Stills stills = new Stills();
    final Hinge hinge = new Hinge(this);
    final Split split = new Split(this);
    /** What comes before everything else on a new one. */
    final Setup setup;
    /** The lock screen is down, as it is whenever the phone comes out. */
    private boolean locked = true;
    /** The lock screen was only pulled down over what's open, so there's nothing to unlock. */
    private boolean pulled;
    /** How far the lock screen has gone up, and whether the finger has it. */
    float lift;
    boolean holdsLock;

    private int ticks, unused;
    private boolean resting = true;

    /** How far out it is, how far it shows itself, how close to the face, and how far turned, on the way to where it should be. */
    private float out, close, turn;
    private long lastDrawn;
    /** How long the last picture was there, in seconds. */
    private float passed;
    private float lagYaw, lagPitch;
    private long volumeShown = -VOLUME_SHOWN;
    private Pose pose = new Pose(0, 0, 1, 0, 0, 0);
    List<Canvas.Spot> spots = List.of();
    /** The finger is on the line at the bottom, or somewhere on a page. */
    boolean holdsLine, pressing;
    /** What the open app looks like on its way to the home screen or to the other ones, and whether the finger rests there. */
    final Card card = new Card();
    /** The way from one open app to the next along the bottom. */
    final Glide glide = new Glide(this);
    final Signals signals = new Signals();
    public final Beam beam = new Beam(this);
    final Mirror mirror = new Mirror(this);
    public final Spare spare = new Spare(this);
    Pocket pocket;
    public final Beside beside = new Beside(this);
    /** What the server knows. */
    private Relay.@Nullable Show shown;
    boolean stopped;

    Phone(Settings settings, Web web, Photos photos, Voice voice) {
        this.settings = settings;
        this.web = web;
        this.photos = photos;
        photos.onAdded = count -> PhotosPage.added(this, count);
        photos.turner = turner::take;
        stickers = new Stickers(settings.folder().resolve("stickers"), settings.folder().resolve("messages").resolve("photos"));
        music = new Music(settings.folder().resolve("music.json"));
        pocket = new Pocket(this, settings.folder().resolve("minecraft"), web.folder().resolve("minecraft"));
        tones = new Tones(settings, () -> music.speaker);
        tones.prepare();
        notices = new Notices(settings, tones);
        contacts = new Contacts(settings.folder().resolve("contacts.json"));
        contacts.faces.online = this::online;
        chats = new Chats(this);
        feed = new Feed(this);
        profiles = new Profiles(this);
        backdrops = new Backdrops(this);
        reports = new Reports(this, settings.folder().resolve("reports.json"));
        calls = new Calls(voice, new Ringer());
        places = new Places(this);
        home = new Home(this);
        notes = new Notes(settings.folder().resolve("notes.json"));
        boards = new Boards(settings.folder().resolve("boards"));
        site = new SitePlayer(web);
        fitness = new Fitness(settings.folder().resolve("fitness.json"), new FitnessNews(this));
        memos = new Memos(this, settings.folder().resolve("memos.json"), photos.named("memos").getParent().resolveSibling("memos"));
        voices = new Voices(this, settings.folder().resolve("messages").resolve("unsent"));
        voicemail = new Voicemail(this, settings.folder().resolve("voicemail.json"), settings.folder().resolve("voicemail"));
        shade = new Shade(this);
        battery = new Battery(this);
        clock = new Clock(this, settings.folder().resolve("clock.json"));
        calendar = new Calendar(this, settings.folder().resolve("calendar.json"));
        reminders = new Reminders(this, settings.folder().resolve("reminders.json"));
        screen = new ScreenTime(this, settings.folder().resolve("screentime.json"));
        notices.heard = screen::heard;
        findmy = new FindMy(this, settings.folder().resolve("findmy.json"));
        sos = new Sos(this);
        trades = new Trades(this);
        shazam = new Shazam(this, settings.folder().resolve("shazam.json"));
        goings = new Goings(this, settings.folder());
        island.add(ringing);
        island.add(call);
        island.add(new Beep.Live(this));
        island.add(onAir);
        island.add(new Lives.Recording(this));
        island.add(new Lives.Drop(this));
        island.add(torch);
        island.add(memo);
        island.add(new ClockLives.Timers(this));
        island.add(new ClockLives.Snooze(this));
        island.add(new ClockLives.Watch(this));
        island.add(new Shazam.Pill(this));
        goings.all().forEach(island::add);
        island.add(new Lives.Songs(this));
        setup = new Setup(this);
        notices.hushed = setup::on;
        photos.refresh();
        web.listener = new Web.Listener() {
            @Override
            public void note(Site site, String title, String text, Runnable open) {
                MinecraftClient.getInstance().execute(() -> {
                    App app = App.of(site);
                    if (!has(app) || !settings.alerts(site) || used() && !locked && page != null && page.app == app) return;
                    notices.post(app, title, title, text, () -> {
                        open(app);
                        open.run();
                    });
                });
            }

            @Override
            public void wish(Site site, String website, Web.Wish wish, Consumer<Boolean> answer) {
                MinecraftClient.getInstance().execute(() -> ask(App.of(site), website, wish, answer));
            }

            @Override
            public void picture(Site site, Web.Wants what) {
                MinecraftClient.getInstance().execute(() -> {
                    if (page == null || page.app.site != site) return;
                    open(App.PHOTOS);
                    if (page instanceof PhotosPage in) in.pick(site, what);
                });
            }
        };
    }

    /** Tests bring their own. */
    Talking.Carrier carrier = Talking.SERVER;

    /** What calls do outside of themselves. */
    private final class Ringer implements Calls.Line {
        @Override
        public @Nullable String trouble() {
            if (!online()) return "no_connection";
            if (web.ready()) return null;
            return Web.downloads() ? "needs_download" : "no_chrome";
        }

        @Override
        public @Nullable List<String> members(String name) {
            return Groups.is(name) ? chats.groups.callable(name) : null;
        }

        @Override
        public Calls.@Nullable Way way(String player) {
            return chats.line(player);
        }

        @Override
        public void send(Calls.Way way, String player, byte[] signal) {
            chats.call(way, player, signal);
        }

        @Override
        public Calls.Wire open(Calls.Ear ear) {
            return new Talking(web, ear, carrier);
        }

        @Override
        public boolean hides(String player) {
            return chats.contacts.of(player) == null && carrier.reaches(player);
        }

        @Override
        public boolean hushes(String player) {
            return !look().unknownCalls && chats.unknown(player);
        }

        @Override
        public void missed(String player) {
            notices.post(App.CALLS, player, Contacts.name(player), Canvas.say("missed_call"), () -> Phone.this.open(App.CALLS));
        }

        @Override
        public void unanswered(String player) {
            beep.begin(player);
        }

        @Override
        public void ring(boolean incoming) {
            if (battery.dead() || setup.on()) return;
            if (incoming && where != Where.AWAY && (locked || page == null || page.app != App.CALLS)) Phone.this.open(App.CALLS);
            if (!incoming) {
                tones.ringback();
                return;
            }
            if (!settings.quiet() && !settings.muted()) tones.ring(tones.ringtone(), Tones.CALL, false);
        }

        @Override
        public void over() {
            if (page != null && page.app == App.CALLS && calls.past().isEmpty()) return;
            notices.remove(App.CALLS, calls.name());
        }
    }

    /** Everything that listens uses the microphone from the settings, a call right away and everything else from the next time on. */
    void microphone() {
        String name = look().microphone;
        Microphones.chosen = name;
        Web.microphone = name == null ? "" : name;
        if (calls.listens() && calls.wire() instanceof Talking talking) talking.listen();
    }

    // ---------------------------------------------------------------- where it is

    /** The key: takes it out, or back to it, and puts it away from there. */
    void press(MinecraftClient client) {
        if (sos.key()) return;
        if (where == Where.CLOSE) {
            away(client);
            return;
        }
        where = Where.CLOSE;
        resting = false;
        unused = 0;
        holdsLock = false;
        if (locked) front.rest();
        notices.hide();
        if (battery.dead()) {
            client.setScreen(new PhoneScreen(this));
            return;
        }
        if (calls.state() == Calls.State.RINGING) open(App.CALLS);
        else if (setup.on()) setup.view.rest();
        // It wasn't all the way down yet.
        else if (!locked && page != null) page.opened();
        // Opening the camera puts the mouse back on the world, but the first press always gives it to the phone.
        where = Where.CLOSE;
        client.setScreen(new PhoneScreen(this));
    }

    boolean locked() {
        return locked;
    }

    /** Whether there's a lock on it, and not just the lock screen over what's open. */
    boolean shut() {
        return locked && !pulled;
    }

    /** An alarm or a timer went off. The locked phone shows that on all of it, and one that's in use where the camera is. */
    void rang() {
        if (!locked && !setup.on()) island.show();
    }

    /** Goes on where it was left. */
    void unlock() {
        if (!locked) return;
        boolean shut = !pulled;
        locked = holdsLock = pulled = false;
        front.rest();
        if (!shut) return;
        island.unlock();
        if (page != null) page.opened();
    }

    /** All of the phone as it is before anything's done with it: on the home screen, or with its lock screen down. */
    void begin(boolean open) {
        island.shut();
        siri.stop();
        refuse();
        shade.deck.leave();
        shade.over = Shade.Over.NONE;
        split.end();
        home.rest();
        if (page != null) page.closed();
        page = leaving = null;
        card.whole();
        changed = -OPENING;
        pulled = holdsLock = false;
        locked = !open;
        lift = open ? 1 : 0;
        front.rest();
    }

    /** The lock screen follows the finger down from the top. */
    void pull(float down) {
        if (!locked) {
            locked = pulled = true;
            front.rest();
        }
        holdsLock = true;
        lift = Math.clamp(1 - down / Canvas.HEIGHT, 0, 1);
    }

    /** @param speed of the finger, down */
    void letPulled(float speed) {
        holdsLock = false;
        if (locked && pulled && (speed < -Pull.FLICK || speed < Pull.FLICK && lift > 0.65F)) unlock();
    }

    /** Nothing goes on with an empty battery. */
    void die() {
        if (calls.busy()) calls.hangUp();
        films.record(false);
        siri.stop();
        flashlight(false);
        still();
        memos.rest();
        beep.hangUp();
        voices.rest();
        clock.hush();
        home();
        locked = true;
        pulled = false;
        lift = 0;
    }

    Look look() {
        return settings.look();
    }

    void dark(boolean dark) {
        look().dark = dark;
        look().automatic = false;
        settings.changed();
        web.dark(dark);
    }

    void flashlight(boolean on) {
        Look look = look();
        if (look.flashlight == on && !look.lamp) return;
        look.flashlight = on;
        look.lamp = false;
        torch.turned(on);
    }

    /** The same light for the camera, always as the camera needs it. */
    void lamp(boolean on) {
        Look look = look();
        look.flashlight = look.lamp = on;
    }

    void siri() {
        if (setup.on()) return;
        shade.over = Shade.Over.NONE;
        siri.ask();
    }

    /** What Google has about something, in the browser. */
    void browse(String question) {
        open(App.GOOGLE);
        web.go(question);
    }

    /** Whether somebody's listening to the microphone other than a website. */
    boolean hears() {
        return siri.hears() || siri.writes() || calls.listens() && !calls.muted() || films.hears() || air.hears() || voices.recorder.records();
    }

    /** Whether websites and messages from far away can be reached. */
    boolean online() {
        Look look = look();
        return !look.airplane && (look.wifi || look.cellular);
    }

    /** Whether what's at the top is on something light, so the clock has to be black. */
    boolean pale() {
        if (setup.on()) return setup.view.pale();
        if (locked || shade.over == Shade.Over.APPS) return false;
        if (page == null) return home.light();
        Page top = split.last(page);
        return top == null ? !Canvas.isDark() : top.pale();
    }

    /** The same for the line at the bottom. */
    boolean paleBelow() {
        if (setup.on()) return setup.view.paleBelow();
        return pale() || page != null && !locked && shade.over != Shade.Over.APPS && page.paleBelow();
    }

    /** The lock screen, ready to be changed. */
    void editLock() {
        if (!locked) {
            locked = pulled = true;
            front.rest();
        }
        front.edit();
    }

    void wallpapers() {
        open(App.SETTINGS, "wallpaper");
    }

    /** The key on its side. Held for longer, it calls for help. */
    final Runnable side = this::side;

    /** The Action button. */
    final ActKey act = new ActKey(this);
    final Runnable action = act::let;

    private void side() {
        if (!sos.took()) lock();
    }

    void lock() {
        away(MinecraftClient.getInstance());
    }

    /** Back to the game with the phone still out. */
    void lower() {
        if (where == Where.CLOSE) where = Where.HAND;
    }

    private void away(MinecraftClient client) {
        where = Where.AWAY;
        if (question != null && question.app == null) refuse();
        shade.over = Shade.Over.NONE;
        front.rest();
        island.shut();
        snaps.close();
        siri.stop();
        settings.keep();
        home.rest();
        if (client.currentScreen instanceof PhoneScreen) client.setScreen(null);
    }

    /** Uses the mouse to look around again, with the phone still up. */
    void aim() {
        if (where != Where.CLOSE) return;
        where = Where.AIM;
        if (MinecraftClient.getInstance().currentScreen instanceof PhoneScreen) screens.accept(null);
    }

    /** What takes the mouse out of the game, or gives it back. A test has no window for that. */
    Consumer<@Nullable Screen> screens = screen -> MinecraftClient.getInstance().setScreen(screen);

    /** The other way around: the mouse is a finger on the phone again. */
    void finger() {
        if (where != Where.AIM) return;
        where = Where.CLOSE;
        screens.accept(new PhoneScreen(this));
    }

    Where where() {
        return where;
    }

    /** Whether the player is looking right at it. */
    boolean up() {
        return where == Where.CLOSE || where == Where.AIM;
    }

    /** Whether there's a finger for it: in front of the face, or at the side in front of the chat. */
    boolean used() {
        return up() || beside.front();
    }

    /** Whether clicks take photos right now, and don't hit anything. */
    public boolean aiming() {
        return where == Where.AIM && !locked && page instanceof Through;
    }

    /** Whether a container has to be left alone, as a trade was interrupted there. Says why. */
    public boolean locks(net.minecraft.util.math.BlockPos pos) {
        String with = trades.lock(pos);
        if (with == null) return false;
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player != null) player.sendMessage(net.minecraft.text.Text.literal(Canvas.say("trade_locked", Contacts.name(with))), true);
        return true;
    }

    /** Whether a menu of the game has no place while two phones trade. */
    public boolean catches(@Nullable Screen screen) {
        return trades.catches(screen);
    }

    /** What others see in that player's hand, and the player themself from behind. */
    @Nullable Held held(AbstractClientPlayerEntity player) {
        Arm arm = player.getMainArm().getOpposite();
        if (player == MinecraftClient.getInstance().player) return where == Where.AWAY || selfie() ? null : new Held(arm, Wear.of(look()), open(), up(), true, turn, look().flashlight, player.getUuid());
        Signals.State state = signals.of(player.getUuid());
        if (state == null || !state.out()) return null;
        Wear wear = Wear.of(state.body());
        return new Held(arm, wear, signals.open(player.getUuid(), wear.open()), false, false, 0, false, player.getUuid());
    }

    /** Tells the others, in the way this server allows. */
    private void show(MinecraftClient client) {
        boolean out = where != Where.AWAY && look().shown;
        int body = Wear.number(look());
        if (ClientPlayNetworking.canSend(Relay.Show.ID)) {
            Relay.Show show = new Relay.Show(out, body);
            if (show.equals(shown)) return;
            shown = show;
            ClientPlayNetworking.send(show);
            if (!signals.marked()) signals.tick(false, body);
        } else if (signals.tick(out, body)) client.options.sendClientSettings();
    }

    /** Whether nothing should be in the way of the camera. */
    public boolean filming() {
        return up() && !locked && page instanceof Through;
    }

    /** Whether it isn't put away. */
    boolean out() {
        return where != Where.AWAY;
    }

    /** The game has drawn the world, but nothing in front of it yet. */
    public void world() {
        if (page instanceof CameraPage camera && out() && !locked) safely(camera::world);
    }

    /** How much closer the game should look at the world, for the camera. */
    float optic() {
        return page instanceof Through camera ? camera.finder().optic(filming()) : 1;
    }

    /** How much the game shows from top to bottom, in degrees, with the camera's zoom. A selfie's lens is always the same, whatever the game is set to. */
    public float lens(float usual) {
        float zoom = optic();
        return !selfie() && zoom == 1 ? usual : (float) Math.toDegrees(2 * Math.atan((selfie() ? Reach.WIDE : Math.tan(Math.toRadians(usual) / 2)) / zoom));
    }

    /** How much less the mouse should turn the player's head than usual. */
    public float steady() {
        return aiming() && page instanceof Through camera ? Math.max(1, camera.finder().shown()) : 1;
    }

    /** Whether the player holds the phone out to be in the picture. */
    public boolean selfie() {
        return page instanceof CameraPage camera && camera.selfie();
    }

    /** Where the hand has to be in a selfie to hold the phone at its lower corner: to the side and down, for each block that the camera looks ahead. */
    public Vector2f corner() {
        var window = MinecraftClient.getInstance().getWindow();
        float width = window.getFramebufferWidth(), height = window.getFramebufferHeight();
        Pose phone = Pose.close(width, height);
        return new Vector2f(phone.scale() * (Pose.WIDTH / 2F - 3), phone.y() - height / 2 + phone.scale() * (Pose.HEIGHT / 2F + 2)).mul((float) Reach.WIDE * 2 / height);
    }

    public void shoot() {
        if (page instanceof Through camera) camera.shoot();
    }

    public void flip() {
        if (page instanceof Through camera) camera.flip();
    }

    /** The world folder, or null after leaving it. */
    void enter(@Nullable Path world) {
        notes.save();
        boards.save();
        memos.rest();
        beep.hangUp();
        voices.rest();
        chats.enter(world);
        calls.enter(world);
        if (world == null) {
            air.end(null);
            tune(null);
        }
        fitness.enter(world == null ? "" : world.getFileName().toString());
        contacts.enter(chats.written());
        contacts.enter(calls.past().stream().filter(Calls.Past::mine).map(Calls.Past::name).toList());
        places.enter(world);
        atlas.enter(world);
        grounds.enter(world);
        lines.clear();
        reminders.enter(world);
        screen.enter(world);
        findmy.enter(world);
        sos.enter(world);
        trades.enter(world);
        shazam.enter(world);
        goings.enter(world);
        beam.leave();
        notices.clear();
        signals.clear();
        Awake.clear();
        backdrops.enter();
        shown = null;
    }

    void tick(MinecraftClient client) {
        stills.tick();
        setup.view.tick();
        hinge.tick();
        lives();
        while (OPhone.key.wasPressed()) if (client.player != null && client.currentScreen == null) press(client);
        while (OPhone.fold != null && OPhone.fold.wasPressed()) if (client.currentScreen == null && where != Where.AWAY) fold();
        music(client);
        tones.tick();
        if (client.player == null || client.world == null) {
            if (where != Where.AWAY && page instanceof Through) page.closed();
            where = Where.AWAY;
            out = close = 0;
            // The microphone closes with it.
            siri.stop();
            siri.tick();
            if (client.player == null) {
                calls.outside();
                return;
            }
        }
        // Another menu took over, like the one after dying.
        if (where == Where.CLOSE && !(client.currentScreen instanceof PhoneScreen) || where == Where.AIM && client.currentScreen != null) where = Where.HAND;
        if (where == Where.AWAY && out == 0) {
            locked = true;
            pulled = false;
            lift = 0;
        }
        battery.tick(where != Where.AWAY, client.isPaused());
        if (look().automatic) {
            int hour = java.time.LocalTime.now().getHour();
            look().dark = hour < 7 || hour >= 19;
        }
        web.dark(look().dark);

        beam.tick();
        mirror.tick();
        facades.tick();
        spare.tick();
        pocket.tick();
        siri.tick();
        calls.tick();
        boolean waits = calls.state() == Calls.State.RINGING || calls.state() == Calls.State.CALLING;
        if (rang && !waits) tones.quiet();
        rang = waits;
        show(client);
        if (!battery.dead()) {
            clock.tick(client);
            front.posters.tick();
            calendar.tick();
        }
        chats.tick(client);
        feed.tick();
        profiles.tick();
        backdrops.tick(client);
        airdrop.tick();
        voicemail.tick(client);
        update.tick();
        contacts.tick();
        if (client.world != null) fitness.tick(client);
        atlas.tick(client);
        grounds.tick(client);
        places.tick(client);
        cameras.tick();
        Awake.tick();
        films.tick();
        reminders.tick(client);
        screen.tick(client);
        findmy.tick(client);
        sos.tick(client);
        trades.tick(client);
        shazam.tick(client);
        goings.tick(client);
        if (ticks++ % 100 == 99) {
            chats.save();
            notes.save();
            boards.tick();
            settings.keep();
            // Their messages only come while they're running.
            if (online() && web.ready()) for (App app : TELLING) if (listens(app)) web.background(app.site);
        }
        if (page != null && where != Where.AWAY && !locked || page instanceof CameraPage) safely(() -> pane(page).in(page::tick));
        if (split.other() != null && where != Where.AWAY && !locked) safely(() -> pane(split.other()).in(split.other()::tick));

        float loudness = settings.loudness() * client.options.getSoundVolume(SoundCategory.MASTER);
        boolean talks = calls.state() == Calls.State.TALKING;
        web.volume(talks || siri.talks() ? loudness * 0.2F : loudness);
        // Being silent is about ringing, and whoever has picked up wants to hear something.
        if (talks && calls.wire() instanceof Talking talking) talking.loud(settings.volume() * settings.volume());
        web.awake(where != Where.AWAY && (!locked || pulled) && !client.isPaused());
        if (web.sings()) unused = 0;
        if (where == Where.AWAY && !resting && !listens() && web.state() == Web.State.FINE && unused++ > REST_AFTER) {
            resting = true;
            web.rest();
        }
    }

    /** Only one thing at a time: a video stops the songs, a song stops the video and every other song, and a call stops all of them. */
    private void music(MinecraftClient client) {
        boolean there = client.player != null && client.world != null, video = web.loud(), sings = web.sings();
        if (video && !loud) {
            still();
            memos.player.pause();
            voices.player.pause();
        } else if (video && (music.playing() && !tunes || sings && !sang)) web.hush();
        if (sings && !sang) {
            music.pause();
            memos.player.pause();
            voices.player.pause();
            theirs = true;
        } else if (music.playing() && !tunes) {
            web.still();
            theirs = false;
        }
        loud = video;
        music.tick(there, calls.busy() || beep.on(), settings.loudness() * (siri.talks() ? 0.25F : 1));
        tunes = music.playing();
        if (!there) {
            web.still();
            web.awake(false);
        }
        web.hold(calls.busy() || beep.on());
        sang = web.sings();
        site.tick();
        memos.tick(client.player != null && client.world != null, calls.busy(), settings.loudness());
        voices.tick(there, calls.busy(), settings.loudness());
        beep.tick(there);
    }

    /** Another block of the player's own. */
    public void placed() {
        fitness.placed();
    }

    /** Where that was, for whoever looks after a field. */
    public void planted(net.minecraft.util.math.BlockPos pos) {
        if (MinecraftClient.getInstance().world != null) goings.fields.planted(MinecraftClient.getInstance().world, pos);
    }

    /** Whether the game's own music should wait. */
    public boolean plays() {
        return player().playing();
    }

    /** Whatever plays songs right now, or did last. */
    Player player() {
        return theirs && site.title() != null ? site : music;
    }

    /** Stops the songs, because something else wants to be heard. */
    void still() {
        music.pause();
        web.still();
    }

    // ---------------------------------------------------------------- lives

    @Nullable Watching watching() {
        return watching;
    }

    /** Twenty times a second, wherever the phone is. */
    void lives() {
        air.tick();
        if (watching != null && !watching.tick()) tune(null);
    }

    /** Watches somebody's live, or none anymore. */
    @Nullable Watching tune(com.studiobing.ophone.far.@Nullable Bit live) {
        if (watching != null) watching.close();
        watching = live == null || air.on() ? null : new Watching(this, live);
        if (watching != null) still();
        return watching;
    }

    /** What has come from the relays about both of them. */
    void airs(List<com.studiobing.ophone.far.Air> airs) {
        for (com.studiobing.ophone.far.Air one : airs) {
            air.take(one);
            if (watching != null) watching.take(one);
        }
    }

    /** The game closes. */
    void cut() {
        air.cut();
        if (watching != null) watching.cut();
    }

    // ---------------------------------------------------------------- what's on it

    @Nullable Page page() {
        return page;
    }

    /** Whether the last app is still on its way to its icon. */
    boolean leaves() {
        return leaving != null;
    }

    List<App> recents() {
        return recents;
    }

    /** The app next to it was touched. */
    void trade(Page other) {
        page = other;
    }

    /** One that's going to be next to the one that's open. */
    @Nullable Page beside(App app) {
        if (battery.dead() || !has(app)) return null;
        recents.remove(app);
        recents.addFirst(app);
        Page one = make(app);
        one.opened();
        return one;
    }

    /** A limit of Screen Time was reached, or somebody goes on anyway, so the app trades places with the page that says so. */
    void judge() {
        if (page != null && (screen.why(page.app) != null) != page instanceof TimeUp) {
            Page was = page;
            // The camera leaves the mouse to the game, and this has something to press.
            finger();
            was.closed();
            page = make(was.app);
            page.opened();
            if (was instanceof TimeUp up && up.how != null) page.start(up.how);
        }
        split.judge();
    }

    /** What an app shows: its own page, or the one that says that its time is up. */
    Page make(App app) {
        ScreenTime.Why why = screen.why(app);
        if (why != null) return new TimeUp(this, app, why);
        return pages.computeIfAbsent(app, one -> switch (one) {
            case MAPS -> new MapsPage(this);
            case PHOTOS -> new PhotosPage(this);
            case SETTINGS -> new SettingsPage(this);
            case CALLS -> new CallsPage(this);
            case MESSAGES -> new MessagesPage(this);
            case CAMERA -> new CameraPage(this);
            case WEATHER -> new WeatherPage(this);
            case NOTES -> new NotesPage(this);
            case STORE -> new StorePage(this);
            case CALCULATOR -> new CalculatorPage(this);
            case JUKEBOX -> new MusicPage(this);
            case DEBUGGER -> new DebuggerPage(this);
            case CONTACTS -> new ContactsPage(this);
            case FITNESS -> new FitnessPage(this);
            case MEMOS -> new MemosPage(this);
            case CLOCK -> new ClockPage(this);
            case CALENDAR -> new CalendarPage(this);
            case COMPASS -> new CompassPage(this);
            case BLOCKS -> new BlocksPage(this);
            case MINECRAFT -> new PocketPage(this);
            case CLIPS -> new ClipsPage(this);
            case CUBIT -> new CubitPage(this);
            case FINDMY -> new FindMyPage(this);
            case REMINDERS -> new RemindersPage(this);
            case WALLET -> new WalletPage(this);
            case SHAZAM -> new ShazamPage(this);
            case FREEFORM -> new FreeformPage(this);
            case MEASURE -> new MeasurePage(this);
            default -> new SitePage(this, one);
        });
    }

    /** @param how what to do in there, like starting a timer */
    void open(App app, String how) {
        open(app);
        if (page != null && page.app == app) page.start(how);
    }

    /** Shows a place on the map. */
    void place(Places.Place place) {
        open(App.MAPS);
        if (page instanceof MapsPage maps) maps.look(place);
    }

    /** Puts a place into a message. @param to who gets it, or null if that has to be chosen first */
    void share(Pin pin, @Nullable String to) {
        open(App.MESSAGES);
        if (!(page instanceof MessagesPage in)) return;
        NewMessage.Along along = new NewMessage.Along(null, pin);
        if (to == null) in.fresh(along);
        else in.choose(chats.talk(to), along);
    }

    /** Sends a sticker to somebody, who has to be chosen first. */
    void stick(Path sticker) {
        open(App.MESSAGES);
        if (page instanceof MessagesPage in) in.fresh(new NewMessage.Along(sticker, null));
    }

    void open(App app) {
        if (battery.dead() || setup.on()) return;
        if (!has(app)) {
            open(App.STORE);
            if (page instanceof StorePage store) store.show(app);
            return;
        }
        // Still on its way from the App Store.
        if (home.arrived(app) < 1) return;
        shade.deck.leave();
        shade.over = Shade.Over.NONE;
        recents.remove(app);
        recents.addFirst(app);
        home.leave();
        boolean shut = locked;
        if (shut()) island.unlock();
        island.shut();
        pulled = false;
        if (page == null || page.app != app) card.whole();
        locked = holdsLock = false;
        if (split.other() != null && split.other().app == app) split.touch(split.pane(split.other()).center());
        if (page != null && page.app == app) {
            if (shut) page.opened();
            return;
        }
        refuse();
        // Only one of them can be a website, and some need all of the phone.
        if (split.on() && (split.other() == null || !Split.fits(app) || app.site != null && split.other().app.site != null)) split.end();
        jumped = page != null && !shut;
        if (page != null) {
            stills.take(page.app, this::scene);
            page.closed();
        }
        page = make(app);
        leaving = null;
        changed = Util.getMeasuringTimeMs();
        page.opened();
    }

    /** Opens one from the list of them, out of its card. */
    void enlarge(App app, float x, float y, float size) {
        open(app);
        if (page == null || page.app != app) return;
        card.set(x, y, size);
        // Not from its icon.
        jumped = true;
    }

    /** Opens the one that's coming in from the side. */
    void slideTo(App app) {
        open(app);
        // Not from its icon.
        jumped = true;
    }

    /** Back to the home screen. */
    void home() {
        shade.deck.leave();
        shade.over = Shade.Over.NONE;
        if (page == null) return;
        refuse();
        stills.take(page.app, this::scene);
        split.end();
        page.closed();
        home.arrive();
        leaving = page;
        page = null;
        changed = Util.getMeasuringTimeMs();
    }

    void back() {
        if (sos.screen.back()) return;
        if (setup.on()) {
            setup.view.back();
            return;
        }
        if (!siri.covers() && drops.back()) return;
        if (locked && front.back()) return;
        if (locked && pulled) unlock();
        else if (shade.over == Shade.Over.CONTROLS && shade.controls.back()) return;
        else if (siri.on()) siri.stop();
        else if (shade.over != Shade.Over.NONE) shade.over = Shade.Over.NONE;
        else if (question != null) refuse();
        else if (split.back()) return;
        else if (page == null) home.back();
        else if (!page.back()) home();
    }

    /** Closes an app for good. */
    void end(App app) {
        recents.remove(app);
        stills.drop(stills.release(app));
        split.ended(app);
        if (page != null && page.app == app) {
            page.closed();
            page = null;
            card.whole();
        }
        pages.remove(app);
        if (app.site != null) web.end(app.site);
        if (app == App.MINECRAFT) pocket.close();
    }

    /** Whether it's on this phone, or only in the App Store. */
    boolean has(App app) {
        return home.layout().has(app);
    }

    /** Off the phone, with its account. */
    void delete(App app) {
        if (!has(app) || !app.extra()) return;
        // Some share an account, like everything from Google, and that stays for the others.
        boolean shared = false;
        if (app.site != null) for (App other : App.values()) shared |= other != app && other.site != null && has(other) && other.site.account() == app.site.account();
        if (app.site != null && !shared && settings.linked(app.site)) web.unlink(app.site);
        end(app);
        if (app == App.MINECRAFT) pocket.remove();
        notices.remove(app);
        home.uninstall(app);
    }

    /** What gets messages from outside of the game, and has to run for that. */
    static final List<App> TELLING = java.util.Arrays.stream(App.values()).filter(app -> app.site != null && app.site.tells()).toList();

    private boolean listens(App app) {
        return has(app) && settings.alerts(app.site) && settings.linked(app.site);
    }

    private boolean listens() {
        for (App app : TELLING) if (listens(app)) return true;
        return false;
    }

    /** The page about a site's account. */
    void account(App app) {
        open(app);
        if (page instanceof SitePage site) site.account();
    }

    void alerts(App app, boolean on) {
        settings.alerts(app.site, on);
        if (!on && (page == null || page.app != app)) web.end(app.site);
    }

    // ---------------------------------------------------------------- the microphone and the camera

    private void ask(App app, String website, Web.Wish wish, Consumer<Boolean> answer) {
        Boolean before = app == App.GOOGLE ? allowed.contains(wish + website) ? true : null : settings.allowed(app.site, wish);
        if (before != null) answer.accept(before);
        // Nobody could see the question.
        else if (page == null || page.app != app || where == Where.AWAY) answer.accept(false);
        else {
            refuse();
            question = new Question(app, app == App.GOOGLE ? website.replaceFirst("^www\\.", "") : app.title(), wish, yes -> {
                // The browser can be on any website, so it asks for each one.
                if (app != App.GOOGLE) settings.allow(app.site, wish, yes);
                else if (yes) allowed.add(wish + website);
                answer.accept(yes);
            });
        }
    }

    @Nullable Question question() {
        return question;
    }

    /** Whether something has to be answered or closed before anything else on the screen can be used. */
    boolean asked() {
        return wishes() || drops.covers();
    }

    /** Whether there's a question from an app on the screen right now. */
    private boolean wishes() {
        return question != null && !locked && (question.app == null || page != null && page.app == question.app);
    }

    void answer(boolean yes) {
        Question asked = question;
        question = null;
        if (asked != null) asked.answer.accept(yes);
    }

    /** Leaving without an answer isn't one that counts for the next time. */
    private void refuse() {
        Question asked = question;
        question = null;
        if (asked == null) return;
        // The phone itself just doesn't do it.
        if (asked.app != null && asked.app.site != null && settings.allowed(asked.app.site, asked.wish) == null) web.refuse(asked.app.site, asked.wish);
    }

    /**
     * Asks whether the player's voice should be in videos, before the first one.
     *
     * @param screen whether it's about recordings of the screen, or about the camera
     * @param then   goes on, whatever the answer is
     */
    void voice(boolean screen, Runnable then) {
        if ((screen ? look().voiceOnScreen : look().voiceInVideos) != null || locked || where == Where.AWAY) {
            then.run();
            return;
        }
        refuse();
        boolean aimed = where == Where.AIM;
        // It needs the finger for that.
        if (aimed || where == Where.HAND && !beside.front()) {
            where = Where.CLOSE;
            MinecraftClient.getInstance().setScreen(new PhoneScreen(this));
        }
        question = new Question(screen ? null : App.CAMERA, screen ? Control.RECORD.title() : App.CAMERA.title(), Web.Wish.MICROPHONE, yes -> {
            if (screen) look().voiceOnScreen = yes;
            else look().voiceInVideos = yes;
            settings.changed();
            if (aimed) aim();
            then.run();
        });
    }

    /**
     * Asks whether Messages or the Phone app may use the microphone for something that's said to somebody, until the answer is yes.
     *
     * @param no also when nobody could see the question
     */
    void speaks(App app, Runnable yes, Runnable no) {
        if (app == App.MESSAGES ? look().speaksMessages : look().speaksCalls) {
            yes.run();
            return;
        }
        if (locked || where == Where.AWAY || page == null || page.app != app) {
            no.run();
            return;
        }
        refuse();
        // It needs the finger for that.
        if (where == Where.HAND && !beside.front()) {
            where = Where.CLOSE;
            screens.accept(new PhoneScreen(this));
        }
        question = new Question(app, app.title(), Web.Wish.MICROPHONE, may -> {
            if (!may) {
                no.run();
                return;
            }
            if (app == App.MESSAGES) look().speaksMessages = true;
            else look().speaksCalls = true;
            settings.changed();
            yes.run();
        });
    }

    /** From the settings. */
    void allow(Site site, Web.Wish wish, boolean may) {
        settings.allow(site, wish, may);
        if (!may) web.refuse(site, wish);
    }

    /** As in the weather. */
    String degrees(double celsius) {
        return Math.round(settings.fahrenheit() ? celsius * 1.8 + 32 : celsius) + "°";
    }

    void photo(Path photo) {
        open(App.PHOTOS);
        if (page instanceof PhotosPage in) in.show(photo);
    }

    void talk(String name) {
        open(App.MESSAGES);
        if (page instanceof MessagesPage in) in.show(name);
    }

    /** The same for somebody whose account is known, and who may have written already without being a contact. */
    void talk(Contacts.Contact who) {
        talk(chats.talk(who).name);
    }

    void call(String name) {
        call(name, true);
    }

    /** @param video whether the camera is on from the start */
    void call(String name, boolean video) {
        open(App.CALLS);
        if (page instanceof CallsPage in) in.call(name, video);
        if (Chats.player(name) != null) contacts.met(name);
    }

    /** Picks up. */
    void answer() {
        CallsPage in = (CallsPage) make(App.CALLS);
        if (in.asks(calls.name())) open(App.CALLS);
        in.accept();
    }

    /** Somebody to show, with their account if anything on the phone knows it. */
    Contacts.Contact somebody(String name) {
        Contacts.Contact who = contacts.anybody(name);
        if (who.uuid == null) who.uuid = chats.number(name);
        return who;
    }

    /** Somebody's card. */
    void contact(String name) {
        open(App.CONTACTS, ContactsPage.SHOW + name);
    }

    /** Whether somebody's looking at that conversation, so nobody has to tell them. */
    boolean reading(String name) {
        return used() && !locked && page instanceof MessagesPage in && in.reading(name);
    }

    /** Whether somebody's looking at the page about newer versions, so nobody has to tell them. */
    boolean updating() {
        return used() && !locked && page instanceof SettingsPage in && in.updating();
    }

    int unread(App app) {
        return switch (app) {
            case MESSAGES -> chats.unread();
            case CALLS -> calls.missed() + voicemail.unheard();
            case SETTINGS -> update.waiting();
            case REMINDERS -> reminders.unread();
            case CUBIT -> look().cubit ? feed.unread() : 0;
            case DEBUGGER -> reports.unread();
            case DISCORD, VOICE -> Math.max(web.unread(app.site), notices.count(app));
            default -> 0;
        };
    }

    /** Whether the mouse wheel is for the phone while playing. */
    public boolean scrolls() {
        return where == Where.HAND && !locked && page instanceof SitePage site && site.feed() || aiming();
    }

    public void scroll(double up) {
        if (page instanceof Through camera) camera.zoom(up);
        else web.wheel(Web.WIDTH * 0.5, Web.HEIGHT * 0.62, -up);
    }

    /** Both keys on the left. They go on for as long as they're held. */
    final Runnable up = () -> louder(Settings.STEP), down = () -> louder(-Settings.STEP);
    private float holds;
    private long held;

    void louder(float by) {
        settings.volume(settings.volume() + by);
        volumeShown = Util.getMeasuringTimeMs();
    }

    /** @param way up or down, or 0 once it's let go */
    void holds(int way) {
        holds = way;
        held = Util.getMeasuringTimeMs();
    }

    void mute() {
        settings.muted(!settings.muted());
        boolean muted = settings.muted();
        island.tell(muted ? Canvas.Mark.BELL_OFF : Canvas.Mark.BELL, muted ? 0xFFFF453A : Canvas.WHITE, Canvas.say(muted ? "silent_short" : "ring"));
    }

    /** Whether something to watch or to play has the whole phone, in front of the player. */
    boolean films() {
        return up() && lift >= 1 && !battery.dead() && full() && page.film();
    }

    /** Whether a site has all of the glass, with nothing of the phone on top of it. */
    private boolean full() {
        return sideways() || !locked && look().opened && !split.on() && page != null && page.full() && shade.over != Shade.Over.APPS;
    }

    boolean sideways() {
        // The list of open apps is upright.
        return !locked && page != null && page.sideways() && (!look().upright || page instanceof PocketPage) && shade.over != Shade.Over.APPS;
    }

    // ---------------------------------------------------------------- drawing

    /** @param mouseX where the mouse is in real pixels, or -1 while playing */
    void draw(DrawContext context, double mouseX, double mouseY) {
        move();
        safely(() -> draw(context, mouseX, mouseY, true));
    }

    /** Only the hand, for a picture where something else is between it and the phone. */
    void hand(DrawContext context) {
        move();
        Shell.Holder holder = holder();
        if (holder == null || !holds(holder)) return;
        Paint paint = new Paint(context, pose);
        Shell.arm(paint, holder, close, turn, below());
        paint.finish();
    }

    /** The phone that belongs to that hand. */
    void front(DrawContext context, double mouseX, double mouseY) {
        safely(() -> draw(context, mouseX, mouseY, false));
    }

    private static Shell.@Nullable Holder holder() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client.player == null ? null : Shell.Holder.of(client.player, client);
    }

    /** Seen from behind, the player's own arm holds it. */
    private static boolean holds(Shell.Holder holder) {
        return holder.visible() && MinecraftClient.getInstance().options.getPerspective().isFirstPerson();
    }

    private Handset.@Nullable Size worn;

    /** Takes the shape of whichever iPhone it is now. */
    void fit() {
        Handset.Size size = look().size();
        hinge.rest(look().opened);
        if (size == worn && Canvas.WIDTH == size.glass() && Pose.WIDTH == size.wide() && Pose.HEIGHT == size.high()) return;
        // A video can't change its shape in the middle.
        if (worn != null && films.records()) films.record(false);
        worn = size;
        Pose.body(size);
        Canvas.size(size.glass(), size.round(), size.near());
        Home.measure(look().large);
        home.fitted();
    }

    /** It's another iPhone from now on, in the same color. */
    void become(Handset what) {
        Look look = look();
        look.handset = what;
        look.opened = false;
        settings.changed();
    }

    /** Opens one that opens, or closes it. */
    void fold() {
        hinge.turn();
    }

    /** How far it's open, from 0 to 1. */
    float open() {
        return hinge.open();
    }

    float scale() {
        return pose == null ? Stills.SHARP : pose.scale();
    }

    /** The key below the picture: home, or to the open apps when it's pressed twice. */
    void press() {
        long now = Util.getMeasuringTimeMs();
        boolean twice = now - pressed < 420;
        pressed = twice ? 0 : now;
        if (battery.dead()) return;
        if (setup.on()) setup.view.home(twice);
        else if (siri.covers()) siri.stop();
        else if (locked) unlock();
        else if (twice) shade.open(Shade.Over.APPS);
        else if (shade.over != Shade.Over.NONE) shade.over = Shade.Over.NONE;
        else home();
    }

    private long pressed;

    /** Once for every picture: where it is by now. */
    private void move() {
        fit();
        hinge.move();
        long now = System.nanoTime();
        passed = Math.min((now - lastDrawn) / 1e9F, 0.1F);
        lastDrawn = now;
        MinecraftClient client = MinecraftClient.getInstance();
        out = toward(out, where == Where.AWAY ? 0 : 1, passed * 11);
        close = toward(close, up() ? 1 : 0, passed * 13);
        turn = toward(turn, sideways() ? 1 : 0, passed * 11);
        split.check();
        if (page != null) page.before(part(page));
        if (split.other() != null) split.other().before(part(split.other()));
        if (client.player != null) {
            float yaw = client.player.getYaw(), pitch = client.player.getPitch();
            if (Math.abs(yaw - lagYaw) > 90) lagYaw = yaw;
            lagYaw = toward(lagYaw, yaw, passed * 14);
            lagPitch = toward(lagPitch, pitch, passed * 14);
        }
        pose = pose(client);
    }

    /** How many of the window's pixels the long side of a film has. */
    private float fine(float width, float height) {
        if (!up()) return 0;
        // That many are too much for most computers already.
        if (look().opened) return Math.min(Pose.close(width, height).scale() * part(page).width(), Web.LONG * 2.5F);
        return Pose.wide(width, height).scale() * Pose.GLASS_HEIGHT;
    }

    private void draw(DrawContext context, double mouseX, double mouseY, boolean hand) {
        float seconds = passed;
        MinecraftClient client = MinecraftClient.getInstance();
        if (holds != 0 && Util.getMeasuringTimeMs() - held > 330) louder(holds * seconds * 0.6F);
        cameras.feed(where == Where.AWAY || locked || page == null ? null : page.app.site);
        cameras.call(where != Where.AWAY);
        cameras.live(air);
        if (up()) sos.banner.hide();
        else sos.banner.draw(context, seconds);
        if (where == Where.AWAY) banner.draw(context, seconds);
        else banner.hide();
        if (where == Where.AWAY && out == 0) {
            sign(context, client);
            return;
        }

        // As sharp as the window is.
        if (page instanceof SitePage) web.fine(fine(client.getWindow().getFramebufferWidth(), client.getWindow().getFramebufferHeight()));
        Canvas.dress(look().dark);
        Canvas.look = look();
        if (!battery.dead()) wall.take(Wallpaper.now(this), Wallpaper.now(this).startsWith(Wallpaper.WEATHER) ? 500 : -1, home::wallpaper);
        Canvas.wall = Canvas.behind = battery.dead() ? null : wall.soft();
        Canvas.shine = battery.dead() ? null : wall.shine();
        Shell.look(look().handset, look().finish(), look().opened, lagYaw, lagPitch);
        Shell.Holder holder = holder();
        Canvas canvas = new Canvas(new Paint(context, pose), mouseX < 0 ? null : pose.under(mouseX, mouseY));
        if (hand && holder != null && holds(holder)) Shell.arm(canvas.paint, holder, close, turn, below());
        if (hinge.moves()) hinge.draw(canvas, holder == null ? 1 : holder.light());
        else draw(canvas, holder, seconds);
        canvas.paint.finish();
        spots = canvas.spots;
        mirror.look();
        facades.look();
        sign(context, client);
        films.drawn();
        snaps.drawn();
    }

    // ---------------------------------------------------------------- when something goes wrong

    /** For tests, which want to see it. */
    static boolean strict;
    private long fell;

    /** What goes wrong in an app only closes the app, like on a real phone, and never the whole game. @return whether it worked */
    boolean safely(Runnable what) {
        try {
            what.run();
            return true;
        } catch (RuntimeException e) {
            if (strict) throw e;
            fall(e);
            return false;
        }
    }

    private void fall(RuntimeException why) {
        App app = page == null ? null : page.app;
        // Once is enough for something that goes wrong in every picture.
        long now = Util.getMeasuringTimeMs();
        if (fell == 0 || now - fell > 1000) OPhone.LOG.error("oPhone had to close {}", app == null ? "itself" : app, why);
        fell = now;
        reports.fell(app, why);
        again = Canvas.bare = false;
        spots = List.of();
        leaving = null;
        try {
            // Nobody may be kept from using their phone by this.
            if (setup.on()) setup.done();
            shade.deck.leave();
            shade.over = Shade.Over.NONE;
            if (app == null) away(MinecraftClient.getInstance());
            else end(app);
        } catch (RuntimeException e) {
            OPhone.LOG.error("oPhone couldn't close it either", e);
            page = null;
            if (app != null) pages.remove(app);
            where = Where.AWAY;
        }
    }

    /** Whatever the phone shows, or if it's away: nobody listens without a sign somewhere. */
    private void sign(DrawContext context, MinecraftClient client) {
        int side = client.options.getMainArm().getValue() == Arm.RIGHT ? -1 : 1;
        if (memos.recorder.hidden()) {
            Island.alone(context, side, memo);
            memos.recorder.alone();
        } else if (where == Where.AWAY && out == 0 && calls.listens()) Island.alone(context, side, call);
        else if (where == Where.AWAY && out == 0 && air.live()) Island.alone(context, side, onAir);
    }

    /** Only what's on the glass, for a recording of it. */
    void glass(Canvas c) {
        again = true;
        draw(c, null, 0);
        again = false;
    }

    /** Whether it's being drawn once more for something else, like a recording, so nothing may happen twice. */
    boolean again;

    private void draw(Canvas c, Shell.@Nullable Holder holder, float seconds) {
        float light = holder == null ? 1 : holder.light();
        Shell.body(c, this, light);
        List<Canvas.Spot> keys = new ArrayList<>(c.spots);

        if (!holdsLock) lift = toward(lift, locked ? 0 : 1, seconds * 14);
        if (battery.dead()) battery.draw(c);
        else if (setup.on()) setup.view.draw(c, seconds);
        else {
            if (lift > 0) {
                content(c, seconds);
                shade.draw(c, seconds);
                if (shade.asks.go(wishes())) shade.over(() -> shade.question(c, question));
            }
            if (lift < 1) {
                // On its way up it's not in the way of a finger anymore.
                List<Canvas.Spot> below = locked ? List.of() : new ArrayList<>(c.spots);
                // It goes up as a whole, and what's below comes out under it.
                c.cover();
                float up = lift * Canvas.HEIGHT;
                c.paint.shift(new Paint.Shift(0, -up, 1));
                c.window(Canvas.Y + up, Canvas.BOTTOM, Canvas.ROUND);
                front.draw(c, seconds, locked && !holdsLock);
                c.whole();
                c.paint.shift(Paint.Shift.NONE);
                if (!locked) {
                    c.cover();
                    c.spots.addAll(below);
                }
            }
        }
        boolean wide = turn > 0.5F, lock = lift < 0.5F;
        if (!wide && !battery.dead() && setup.on()) setup.view.above(c, seconds);
        else if (!wide && !battery.dead() && !full()) {
            boolean controls = shade.over == Shade.Over.CONTROLS || shade.pull.part > 0.03F && shade.over != Shade.Over.APPS;
            shade.over(() -> drops.draw(c, seconds));
            siri.draw(c, seconds);
            // Its two buttons are in the same place.
            if (!controls && (lock ? !front.editing() : page != null || !home.editing() || shade.over != Shade.Over.NONE)) shade.status(c, lock);
            if (!lock && page != null && shade.over == Shade.Over.NONE && !asked()) split.dots(c, seconds);
            if (!lock) shade.banner(c);
            island.draw(c, seconds, lock && shut() && !front.editing(), lock ? null : page);
            if ((page != null || lock && !front.editing()) && shade.over == Shade.Over.NONE) shade.line(c, holdsLine || holdsLock);
        }
        if (!wide && !battery.dead()) sos.screen.draw(c, seconds);
        if (!wide) act.draw(c, seconds);
        snaps.draw(c, wide);
        if (Shade.recentlyShown(volumeShown, VOLUME_SHOWN)) shade.over(() -> shade.volume(c, seconds));
        float dim = (1 - look().brightness) * 0.72F;
        if (dim > 0.01F) c.box(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.ROUND, Math.round(255 * dim) << 24);
        // Whatever covered the screen can't have covered these.
        c.spots.removeAll(keys);
        c.spots.addAll(keys);
        c.paint.shift(Paint.Shift.NONE);
        Shell.frame(c.paint, light);
    }

    // ---------------------------------------------------------------- how much of the glass an app has

    /** The color of the strip next to an app on the outer screen. */
    int rail = Canvas.BLACK;
    /** What a page has at its top instead of one color, from above to below, how high that is, and how much of it is there. It says so in every picture. */
    int @Nullable [] stripe;
    float stripeHigh, stripeShown;

    Pane pane(Page page) {
        return page.whole() ? Pane.whole() : part(page);
    }

    private Pane part(Page page) {
        if (split.on() && (page == this.page || page == split.other())) return split.pane(page);
        return look().front() == Handset.Front.HOLE ? Pane.outer() : Canvas.WIDTH > 200 && page.narrow() ? Pane.middle() : Pane.whole();
    }

    /** An app where it belongs, with everything that's next to it. */
    void show(Canvas c, Page page) {
        if (split.on() && page == this.page) {
            fitted(page);
            if (split.other() != null) fitted(split.other());
            split.draw(c, page);
            return;
        }
        fitted(page);
        Pane pane = pane(page);
        stripe = null;
        page.backed = !pane.isWhole() && look().front() == Handset.Front.HOLE && page.back(c);
        int ground = pane.draw(c, page);
        if (pane.isWhole()) return;
        // It goes on there, in the color it has behind everything.
        rail = page.night() ? Canvas.BLACK : page.pale() == Shade.pale(ground) ? ground : page.pale() ? Canvas.WHITE : Canvas.BLACK;
        if (page.backed) return;
        // A little of it is on the page, or a thin line would be between their smooth edges.
        float end = pane.x() + pane.width() - 0.3F, start = pane.x() + 0.3F;
        if (stripe != null) {
            // The same colors go on there, until the page with them is gone.
            int[] colors = new int[stripe.length];
            for (int i = 0; i < colors.length; i++) colors[i] = Canvas.mix(rail, stripe[i], stripeShown);
            int below = colors[colors.length - 1];
            for (float[] side : new float[][]{{0, start}, {end, Canvas.WIDTH - end}}) {
                if (side[1] <= 0.3F) continue;
                c.rect(Canvas.X + side[0], Canvas.Y + stripeHigh - 0.5F, side[1], Canvas.HEIGHT - stripeHigh + 0.5F, below);
                c.fade(Canvas.X + side[0], Canvas.Y, side[1], stripeHigh, 0, colors);
            }
            rail = colors[0];
            return;
        }
        if (start > 0.3F) c.rect(Canvas.X, Canvas.Y, start, Canvas.HEIGHT, rail);
        if (end < Canvas.WIDTH - 0.3F) c.rect(Canvas.X + end, Canvas.Y, Canvas.WIDTH - end, Canvas.HEIGHT, rail);
    }

    /** Tells it if its part is another width than the last time. */
    private void fitted(Page page) {
        Pane pane = pane(page);
        if (page.had == pane.width()) return;
        if (page.had != 0) pane.in(page::fitted);
        page.had = pane.width();
    }

    /** The part of the glass that a finger there has to do with, or null if it isn't an app's. */
    @Nullable Pane pane(Vector2f at) {
        if (page == null || locked || asked() || siri.covers() || drops.covers() || shade.over != Shade.Over.NONE || island.isOpen() || split.asks() || split.divides(at) || snaps.has(at.x, at.y) || at.y < Canvas.TOP || at.y >= Canvas.END) return null;
        Pane pane = pane(page);
        return !pane.isWhole() && pane.has(at) ? pane : null;
    }

    /** Whatever is open, for frosted glass on top of it. */
    Object scene() {
        return page == null ? home : page;
    }

    void scene(Canvas c) {
        boolean was = again;
        again = true;
        if (page == null) home.draw(c);
        else show(c, page);
        again = was;
    }

    /** What's behind the glass on a page. At the side of the window nobody sees whether that's a moment old. */
    com.mojang.blaze3d.textures.GpuTextureView under(Page page) {
        Frost under = page == split.other() ? split.under : this.under;
        under.take(page, !used() ? 250 : moves() ? 30 : 60, c -> {
            boolean was = again;
            again = Canvas.bare = true;
            try {
                page.show(c);
            } finally {
                Canvas.bare = false;
                again = was;
            }
        });
        return under.soft();
    }

    /** Whether it's on its way in or out. */
    boolean moves() {
        return Util.getMeasuringTimeMs() - changed < OPENING;
    }

    /** What's open, or the way there from its icon and back. */
    private void content(Canvas c, float seconds) {
        if (shade.cards()) {
            shade.deck.draw(c, seconds);
            return;
        }
        if (glide.shows()) {
            glide.draw(c, seconds);
            return;
        }
        float part = Math.min(1, (Util.getMeasuringTimeMs() - changed) / (float) OPENING);
        part = 1 - (1 - part) * (1 - part) * (1 - part);
        Page moving = page == null ? leaving : jumped ? null : page;
        if (part >= 1 || moving == null) {
            if (leaving != null) card.whole();
            leaving = null;
            if (page == null) home.draw(c);
            else show(c, page);
            return;
        }
        home.draw(c);
        c.cover();
        if (page == null) shade.deck.fade(c, seconds, moving.app);
        if (page == null) part = 1 - part;
        Home.Place icon = home.place(moving.app);
        float size = icon.wide() / Canvas.WIDTH, high = Canvas.WIDTH * icon.high() / icon.wide();
        size += (card.size - size) * part;
        // On its way home it starts where the finger has left it.
        float x = icon.x() + (card.x - icon.x()) * part, y = icon.y() + (card.y - icon.y()) * part;
        // At first it has the shape of the icon or the widget.
        float shown = high + (Canvas.HEIGHT - high) * part, round = icon.round() + (card.round() - icon.round()) * part;
        c.still(stills.live(on -> show(on, moving), c.paint.scale()), x, y, Canvas.WIDTH * size, Canvas.HEIGHT * size, shown * size, round, Canvas.WHITE);
    }

    /** How far it is from the middle of the phone to the lower edge of the window, in the phone's own pixels. */
    private float below() {
        return (MinecraftClient.getInstance().getWindow().getFramebufferHeight() - pose.y()) / pose.scale();
    }

    private Pose held(MinecraftClient client) {
        float width = client.getWindow().getFramebufferWidth(), height = client.getWindow().getFramebufferHeight();
        int side = client.options.getMainArm().getValue() == Arm.RIGHT ? -1 : 1;
        Pose up = Pose.hand(width, height, side, look(), false), hand = up.below(height, side).to(up.to(Pose.hand(width, height, side, look(), true), turn), out);
        if (close < 1 && client.player != null) {
            // A little late when the player looks around, like everything the game puts into a hand. Walking never moves it.
            float much = (1 - close) * height / 1000 * 1.1F;
            hand = hand.moved(-Math.clamp(client.player.getYaw() - lagYaw, -30, 30) * much, -Math.clamp(client.player.getPitch() - lagPitch, -30, 30) * much);
        }
        return hand.to(Pose.close(width, height).to(Pose.wide(width, height), turn), close);
    }

    private Pose pose(MinecraftClient client) {
        if (!hinge.moves()) return held(client);
        Handset what = look().handset;
        Pose.body(what.size);
        Pose closed = held(client);
        Pose.body(what.open);
        return hinge.pose(closed, held(client));
    }

    static float toward(float from, float to, float speed) {
        float next = to + (from - to) * (float) Math.exp(-speed);
        return Math.abs(next - to) < 0.002F ? to : next;
    }

    /** Where on the phone something in the window is. */
    Vector2f under(double windowX, double windowY) {
        return pose.under(windowX, windowY);
    }

    /** What would be pressed there. */
    Canvas.@Nullable Spot spot(Vector2f at) {
        for (int i = spots.size() - 1; i >= 0; i--) if (spots.get(i).has(at)) return spots.get(i);
        return null;
    }
}
