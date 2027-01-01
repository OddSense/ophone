package com.studiobing.ophone.web;

import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Everything the phone wants from the internet. The game only ever leaves wishes here and looks at how things are, so it never waits for Chrome:
 * one thread starts and stops things, another one does what the player's finger does.
 */
public final class Web {
    static final Logger LOG = LoggerFactory.getLogger("oPhone");
    private static final String SYSTEM = System.getProperty("os.name").toLowerCase(Locale.ROOT);
    static final boolean MAC = SYSTEM.contains("mac"), WINDOWS = SYSTEM.contains("win");
    /**
     * How large a site is in its own measure, where text is made for a phone this wide, and how large something that fills the whole phone is.
     * How much of the first the address bar of the browser takes comes last. Another iPhone has other ones: {@link #measure}.
     */
    public static volatile int WIDTH = Tab.WIDTH, HEIGHT = Tab.HEIGHT, LONG = Tab.LONG, TALL = Tab.WIDTH, BAR = 69;
    /** How many pixels of a picture there are for each one of a site. */
    static volatile float sharpness = Chrome.SHARPNESS;

    public enum State {
        /** Nothing has gone wrong. */
        FINE,
        SIGNING_IN,
        DOWNLOADING,
        /** The download, or starting Chrome, didn't work. */
        FAILED
    }

    /** What has to be remembered until the next time. */
    public interface Memory {
        boolean linked(Site site);

        void linked(Site site, boolean linked);

        /** Whether the player has answered the site in the window. That only counts for the browser it was done in, so the phone has to be the same one from then on. */
        default boolean answered(Site site) {
            return false;
        }

        default void answered(Site site, boolean answered) {
        }
    }

    /** What a website has to ask for. The camera is never the computer's own, but the one in the game. */
    public enum Wish { MICROPHONE, CAMERA }

    /**
     * What a site takes when it asks for a file.
     *
     * @param kinds   such as image/*, video/mp4 or .png, in small letters. Without any it takes everything.
     * @param several whether it can be more than one
     */
    public record Wants(List<String> kinds, boolean several) {
        static List<String> kinds(String accept) {
            return java.util.Arrays.stream(accept.toLowerCase(Locale.ROOT).split(",")).map(String::strip).filter(kind -> !kind.isEmpty()).toList();
        }

        /** @param type and ending of a file, such as video/mp4 and .mp4 */
        public boolean takes(String type, String ending) {
            if (kinds.isEmpty()) return true;
            for (String kind : kinds) if (kind.equals("*/*") || kind.equals(type) || kind.equals(ending) || kind.endsWith("/*") && type.startsWith(kind.substring(0, kind.length() - 1))) return true;
            return false;
        }

        public boolean pictures() {
            return takes("image/png", ".png") || takes("image/jpeg", ".jpg");
        }

        public boolean videos() {
            return takes("video/mp4", ".mp4");
        }
    }

    /** What sites want from the phone. Comes from any thread. */
    public interface Listener {
        /** @param open shows on the site what it's about */
        void note(Site site, String title, String text, Runnable open);

        /** A website wants to use something. It gets nothing until the answer is yes. */
        void wish(Site site, String website, Wish wish, Consumer<Boolean> answer);

        /** The site wants pictures or videos, which go to {@link #file}. */
        void picture(Site site, Wants what);
    }

    /**
     * What a music site is playing.
     *
     * @param cover  the address of its picture, or nothing
     * @param length in seconds, or 0 if nobody knows
     * @param at     how far it was in it when it said so
     * @param since  when that was
     */
    public record Song(Site site, String title, String artist, String cover, double length, double at, boolean playing, boolean skips, boolean rewinds, long since) {
        public double position() {
            double now = playing ? at + (System.nanoTime() - since) / 1e9 : at;
            return length > 0 ? Math.min(now, length) : now;
        }

        /** The same one, going on or not. */
        Song now(boolean playing) {
            return playing == this.playing ? this : new Song(site, title, artist, cover, length, position(), playing, skips, rewinds, System.nanoTime());
        }
    }

    /** What can be done about a song, with the names that browsers have for it. */
    public enum Sing {
        PLAY("play"), PAUSE("pause"), SKIP("nexttrack"), REWIND("previoustrack");

        final String action;

        Sing(String action) {
            this.action = action;
        }
    }

    public volatile Listener listener;

    private final Path folder;
    private final Memory memory;
    /** Extra settings for Chrome, for tests. */
    private final List<String> more;
    public final Frames frames = new Frames();
    private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor(task -> daemon("oPhone work", task));
    private final ScheduledExecutorService finger = Executors.newSingleThreadScheduledExecutor(task -> daemon("oPhone finger", task));

    private volatile Chrome chrome;
    private final Map<Site, Tab> tabs = new ConcurrentHashMap<>();
    private volatile Tab open;
    private volatile Site wanted;
    private volatile State state = State.FINE;
    private volatile double progress;
    private volatile float volume = 0.5F;
    private volatile Process window;
    private volatile boolean verifying;
    private volatile boolean stuck, lasting;
    private volatile boolean awake = true, dark = true;
    private volatile Site walled;
    /** The music site that has been playing last. */
    private volatile Tab singer;

    public Web(Path folder, Memory memory, List<String> more) {
        this.folder = folder;
        this.memory = memory;
        this.more = more;
    }

    /** Where whatever all the games on this computer share is. */
    public Path folder() {
        return folder;
    }

    /** Outside of the game's own folder, so every game on this computer shares the sign-ins. */
    public static Path defaultFolder() {
        Path folder = place("oPhone", "ophone"), before = place("Doomphone", "doomphone");
        // What it was called at first.
        if (Files.isDirectory(before) && !Files.exists(folder)) {
            try {
                Files.move(before, folder);
            } catch (IOException e) {
                LOG.warn("oPhone couldn't take over the sign-ins from before", e);
            }
        }
        return folder;
    }

    private static Path place(String name, String small) {
        String home = System.getProperty("user.home"), local = System.getenv("LOCALAPPDATA"), data = System.getenv("XDG_DATA_HOME");
        if (MAC) return Path.of(home, "Library", "Application Support", name);
        if (WINDOWS) return local == null ? Path.of(home, "AppData", "Local", name) : Path.of(local, name);
        return data == null || data.isBlank() ? Path.of(home, ".local", "share", small) : Path.of(data, small);
    }

    // ---------------------------------------------------------------- how things are

    public State state() {
        return state;
    }

    /** Whether there's a Chrome to use. */
    public boolean ready() {
        return Download.find(folder) != null;
    }

    /** Whether it can get one by itself. */
    public static boolean downloads() {
        return MAC;
    }

    /** How much of the download is done, from 0 to 1. */
    public double progress() {
        return progress;
    }

    /** Whether the player is writing something on the site. */
    public boolean typing() {
        Tab tab = open;
        return tab != null && tab.typing;
    }

    /** Whether a video on the site can be heard right now. Songs are on their own: {@link #song}. */
    public boolean loud() {
        Tab tab = open;
        return awake && tab != null && tab.loud && !tab.site.music();
    }

    /** The song on a music site, also with its app closed. Null before the first one, and once the app is gone for good. */
    public @Nullable Song song() {
        Tab tab = singer;
        return tab == null || tab.over || tabs.get(tab.site) != tab ? null : tab.song;
    }

    public boolean sings() {
        Song song = song();
        return song != null && song.playing;
    }

    /** Whether it only waits for the end of a call. */
    public boolean holds() {
        Tab tab = singer;
        return tab != null && tab.held && song() != null;
    }

    public void sing(Sing what) {
        Tab tab = singer;
        if (tab != null && song() != null) tab.sing(what);
    }

    /** Stops the song because something else wants to be heard. */
    public void still() {
        Tab tab = singer;
        if (tab == null) return;
        tab.held = false;
        if (sings()) tab.sing(Sing.PAUSE);
    }

    /** Whether the song has to wait for the end of a call. */
    public void hold(boolean hold) {
        Tab tab = singer;
        if (tab != null && song() != null) tab.hold(hold);
    }

    /** Stops whatever plays on the site. */
    public void hush() {
        run(() -> {
            if (open != null) open.helper("hush()");
        });
    }

    /** Whether the site shows one video after the other right now. */
    public boolean feed() {
        Tab tab = open;
        return tab != null && tab.feed;
    }

    /**
     * For another iPhone, or another part of its glass. Everything's in the phone's own pixels.
     *
     * @param wide  how much of the glass a site has from side to side, high: from the clock to the line at the bottom, bar: the address bar's part of that
     * @param long_ something that fills the phone, by its longer side if the phone is turned for it
     * @param per   how many of a site's there are for each of the phone's
     * @param sharp how many of a picture's there are for each of the phone's
     */
    public void measure(float wide, float high, float bar, float long_, float tall, float per, float sharp) {
        int width = Math.round(wide * per), height = Math.round(high * per), across = Math.round(long_ * per), down = Math.round(tall * per);
        float dense = wide * sharp / width;
        if (width == WIDTH && height == HEIGHT && across == LONG && down == TALL && dense == sharpness) return;
        WIDTH = width;
        HEIGHT = height;
        LONG = across;
        TALL = down;
        BAR = Math.round(bar * per);
        sharpness = dense;
        if (!tabs.isEmpty()) run(() -> tabs.values().forEach(Tab::fit));
    }

    /** Whether a picture of that size is of something that fills the phone, and not of a page. */
    public static boolean fills(int width, int height) {
        float is = (float) width / height;
        return Math.abs(is - (float) LONG / TALL) < Math.abs(is - (float) WIDTH / HEIGHT);
    }

    /** Whether the site is something to play right now, so all keys are for it. */
    public boolean plays() {
        Tab tab = open;
        return tab != null && tab.site.game() && !tab.typing;
    }

    /** Whether a wide video or a wide site fills the screen, so the phone should be turned. */
    public boolean sideways() {
        Tab tab = open;
        return tab != null && tab.sideways;
    }

    /** Whether it's something to watch or to play that has the whole phone. */
    public boolean film() {
        Tab tab = open;
        return tab != null && tab.sideways && (tab.film() || tab.site.game());
    }

    /** How many of the window's pixels the long side of the glass has, so a film is as sharp as that. */
    public void fine(float pixels) {
        Tab tab = open;
        if (tab != null) tab.fine(pixels);
    }

    /** Whether the right mouse button is for looking around in there. */
    public boolean looks() {
        Tab tab = open;
        return tab != null && tab.site == Site.ROBLOX && tab.sideways;
    }

    /** The right mouse button, held to look around. */
    public void look(Touch what, double x, double y) {
        finger(tab -> tab.send("Input.dispatchMouseEvent", "type", what.mouse, "x", x, "y", y, "button", "right", "buttons", what == Touch.UP ? 0 : 2, "clickCount", 1));
    }

    /** The address of what's open. */
    public String url() {
        Tab tab = open;
        return tab == null ? "" : tab.url;
    }

    /** How much is new on a site, as far as it's open. */
    public int unread(Site site) {
        Tab tab = tabs.get(site);
        return tab == null ? 0 : tab.unread;
    }

    /** Whether any site is using the microphone right now. */
    public boolean listening() {
        for (Tab tab : tabs.values()) if (tab.listening) return true;
        return false;
    }

    /** Whether any site is using the camera, and whether that one is. */
    public boolean filming() {
        for (Tab tab : tabs.values()) if (tab.filming) return true;
        return false;
    }

    public boolean filming(Site site) {
        Tab tab = tabs.get(site);
        return tab != null && tab.filming && tab == open;
    }

    /** The next picture from the camera, or an empty one when it's covered. */
    public void film(String picture) {
        for (Tab tab : tabs.values()) if (tab.filming && (tab == open || picture.isEmpty())) tab.film(picture);
    }

    /** Whether a site gets the camera on the back of the phone instead of the one next to the glass. */
    public boolean back(Site site) {
        Tab tab = tabs.get(site);
        return tab != null && tab.back;
    }

    /** Turns to its other camera. */
    public void turn(Site site) {
        Tab tab = tabs.get(site);
        if (tab != null) tab.turn(!tab.back);
    }

    /** Takes something away from a site. */
    public void refuse(Site site, Wish wish) {
        run(() -> {
            Tab tab = tabs.get(site);
            if (tab == null) return;
            tab.stop(wish);
            tab.answer(wish, false);
        });
    }

    public boolean running(Site site) {
        return tabs.containsKey(site);
    }

    /** Whether the site won't go on without an account. TikTok shows guests a few videos, and then every swipe, like and comment only leads to its app. */
    public boolean walled(Site site) {
        return walled == site && site != null;
    }

    // ---------------------------------------------------------------- opening and closing

    /** Shows a site where it was left. */
    public void open(Site site) {
        wanted = site;
        boolean again = walled(site);
        walled = null;
        run(() -> {
            Tab stuck = again ? tabs.remove(site) : null;
            if (stuck != null) {
                if (open == stuck) hideOpen();
                stuck.close();
            }
            show(site);
        });
    }

    /** Has a site running without showing it, so it can tell about messages. */
    public void background(Site site) {
        if (tabs.containsKey(site) || state != State.FINE) return;
        run(() -> {
            if (tabs.containsKey(site) || state != State.FINE || !memory.linked(site)) return;
            make(chrome(), site);
            if (open != null && awake) open.front();
        });
    }

    /** The site on the glass is in front again, after something else was opened for a moment. */
    void front() {
        run(() -> {
            if (open != null && awake) open.front();
        });
    }

    /** Ends a site, for good and not just out of sight. */
    public void end(Site site) {
        run(() -> {
            Tab tab = tabs.remove(site);
            if (tab == null) return;
            if (open == tab) hideOpen();
            tab.close();
        });
    }

    /** Back to the home screen. */
    public void leave() {
        wanted = null;
        run(() -> {
            if (wanted == null) hideOpen();
        });
    }

    /** Videos stop while nobody's looking. */
    public void awake(boolean on) {
        if (awake == on) return;
        awake = on;
        if (on) tired = false;
        run(() -> {
            Tab tab = open;
            if (tab == null) return;
            if (awake) tab.show();
            else {
                release();
                tab.hide();
            }
        });
    }

    /** From 0 to 1. */
    public void volume(float to) {
        if (volume == to) return;
        volume = to;
        run(() -> tabs.values().forEach(tab -> tab.volume(volume)));
    }

    /** Whether the phone has its dark look. Sites that have one of their own change with it. */
    public void dark(boolean to) {
        if (dark == to) return;
        dark = to;
        run(() -> tabs.values().forEach(tab -> tab.dark(dark)));
    }

    public void download() {
        if (state == State.DOWNLOADING) return;
        state = State.DOWNLOADING;
        progress = 0;
        run(() -> {
            try {
                Download.get(folder, done -> progress = done);
                state = State.FINE;
            } catch (IOException e) {
                LOG.warn("oPhone couldn't download Chrome", e);
                state = State.FAILED;
            }
        });
    }

    /** Forgets that something went wrong, to try again. */
    public void retry() {
        if (state == State.FAILED) state = State.FINE;
    }

    /** Whether the site asks for something that only a person can answer. */
    public boolean checks(Site site) {
        Tab tab = open;
        return tab != null && tab.site == site && tab.checks();
    }

    /** Whether the site has asked again although it was answered in the window, so there's no point in coming back from there. */
    public boolean stuck() {
        return stuck;
    }

    /** Whether the window is open for that, and not to sign in. */
    public boolean verifying() {
        return verifying;
    }

    /** Opens the same page in a window, where the player can answer the site and finish what they were doing. */
    public void verify(Site site) {
        Tab tab = open;
        if (tab == null || tab.site != site || !tab.url.startsWith("https://")) return;
        stuck = tab.asks && memory.answered(site);
        // Other questions are only about what's being done right then, and most sites look better on a phone.
        lasting = tab.shut || site == Site.UBEREATS;
        window(site, tab.url, true);
    }

    /** Opens a window to sign in with. */
    public void signIn(Site site) {
        window(site, site.signIn, false);
    }

    /** The hidden Chrome has to be closed for a window, as only one can use the same folder. */
    private void window(Site site, String url, boolean verify) {
        if (state == State.SIGNING_IN) return;
        verifying = verify;
        state = State.SIGNING_IN;
        wanted = null;
        walled = null;
        run(() -> {
            stopChrome();
            Path program = Download.find(folder);
            if (program == null) throw new IOException("There's no Chrome");
            if (MAC) {
                // Only programs opened this way come to the front.
                Path bundle = program.getParent().getParent().getParent();
                window = Chrome.window(Path.of("/usr/bin/open"), profile(), url, List.of("-W", "-n", "-a", bundle.toString(), "--args"));
            } else window = Chrome.window(program, profile(), url, List.of());
            LOG.info("oPhone opened {} {} {}", program.getFileName(), verify ? "for a check of" : "to sign in with", site.title);
            watch(window, site);
        });
    }

    /** Waits until the window is closed, whichever program it belongs to by then. */
    void watch(Process opened, Site site) {
        window = opened;
        state = State.SIGNING_IN;
        thread("oPhone window", () -> {
            long started = System.nanoTime(), left = 0;
            boolean seen = false, lived = false;
            while (window == opened) {
                long now = System.nanoTime();
                boolean alive = opened.isAlive(), used = Lock.used(profile());
                seen |= used;
                lived |= alive && now - started > TimeUnit.SECONDS.toNanos(3);
                if (alive || used) left = 0;
                else if (left == 0) left = now;
                else if (now - left > (seen || lived ? 500_000_000L : TimeUnit.SECONDS.toNanos(Chrome.RESTART))) break;
                Chrome.pause(150);
            }
            boolean was = seen || lived;
            run(() -> {
                if (window != opened) return;
                LOG.info("oPhone's window for {} is closed after {} seconds{}", site.title, (System.nanoTime() - started) / 1_000_000_000, was ? "" : ", it never opened");
                if (was) signedIn(site);
                else throw new IOException("The window didn't open, it ended with " + opened.exitValue());
            });
        });
    }

    /** The player says they're done, or closed the window. */
    public void doneSigningIn(Site site) {
        if (state == State.SIGNING_IN) run(() -> signedIn(site));
    }

    private void signedIn(Site site) throws InterruptedException {
        Process process = window;
        window = null;
        if (process == null) return;
        if (process.isAlive() || Lock.used(profile())) {
            ask(process);
            if (!Lock.free(profile(), 6) || !process.waitFor(2, TimeUnit.SECONDS)) {
                LOG.warn("oPhone had to end the window for {}, which may have forgotten the account", site.title);
                ProcessHandle.of(Lock.owner(profile())).ifPresent(ProcessHandle::destroyForcibly);
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                Lock.free(profile(), 3);
            }
        }
        // The site itself says whether that's true as soon as it's open.
        if (!verifying) memory.linked(site, true);
        else if (lasting) memory.answered(site, true);
        verifying = false;
        state = State.FINE;
    }

    /** Closes the window like its owner would, so it saves everything first. */
    private void ask(Process process) {
        try {
            long id = Lock.owner(profile());
            if (WINDOWS) new ProcessBuilder("taskkill", "/PID", String.valueOf(id > 0 ? id : process.pid())).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            else if (id > 0) ProcessHandle.of(id).ifPresent(ProcessHandle::destroy);
            else if (!MAC) process.destroy();
        } catch (IOException e) {
            process.destroy();
        }
    }

    /** Signs out on this phone. */
    public void unlink(Site site) {
        memory.linked(site, false);
        // It forgets the answer as well.
        memory.answered(site, false);
        run(() -> {
            Tab tab = tabs.get(site);
            if (tab == null) tab = new Tab(chrome(), site, false, false, volume, false, dark, frames);
            tab.forget();
            // YouTube and Google are signed out together.
            for (Site other : Site.values()) {
                Tab its = other.account() == site.account() ? tabs.remove(other) : null;
                if (its == null) continue;
                if (open == its) hideOpen();
                its.close();
            }
            if (tabs.get(site) != tab) tab.close();
        });
    }

    /** Ends everything, for when the game closes. */
    public void close() {
        Process process = window;
        window = null;
        if (process != null) ask(process);
        work.execute(this::stopChrome);
        work.shutdown();
        finger.shutdownNow();
        try {
            work.awaitTermination(8, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Gives the memory back when the phone hasn't been used for a while. */
    public void rest() {
        tired = milling.get() > 0;
        if (!tired) run(this::stopChrome);
    }

    // ---------------------------------------------------------------- only on the work thread

    private Path profile() {
        return folder.resolve("profile");
    }

    /** The one that's running, or a new one, for something that isn't an app. */
    java.util.concurrent.CompletableFuture<Chrome> browser() {
        var browser = new java.util.concurrent.CompletableFuture<Chrome>();
        if (state == State.SIGNING_IN || state == State.DOWNLOADING || work.isShutdown()) browser.completeExceptionally(new IOException("The browser is busy"));
        else work.execute(() -> {
            try {
                browser.complete(chrome());
            } catch (IOException | RuntimeException e) {
                browser.completeExceptionally(e);
            }
        });
        return browser;
    }

    private Chrome chrome() throws IOException {
        if (chrome != null && chrome.running()) return chrome;
        stopChrome();
        Path program = Download.find(folder);
        if (program == null) throw new IOException("There's no Chrome");
        Download.tidy(folder);
        chrome = new Chrome(program, profile(), more);
        chrome.send(null, "Browser.setDownloadBehavior", Tab.json("behavior", "deny"));
        // No website ever gets this computer's real camera, whatever anybody answers.
        com.google.gson.JsonObject never = Tab.json("setting", "denied");
        never.add("permission", Tab.json("name", "camera"));
        chrome.send(null, "Browser.setPermission", never);
        if (Download.old(folder)) {
            thread("oPhone update", () -> {
                try {
                    Download.get(folder, done -> {
                    });
                } catch (IOException | InterruptedException e) {
                    LOG.info("oPhone couldn't update Chrome: {}", e.toString());
                }
            });
        }
        return chrome;
    }

    private void stopChrome() {
        open = null;
        tabs.clear();
        frames.clear();
        if (chrome != null) chrome.close();
        chrome = null;
    }

    private void show(Site site) throws IOException {
        if (wanted != site) return;
        Chrome in = chrome();
        Tab tab = tabs.get(site);
        boolean linked = memory.linked(site);
        if (tab != null && (tab.same != memory.answered(site) || !tab.same && tab.computer != site.computer(linked))) {
            tab.close();
            tabs.remove(site);
            if (open == tab) open = null;
            tab = null;
        }
        if (tab == open && tab != null) return;
        hideOpen();
        if (tab == null) {
            tab = make(in, site);
        }
        open = tab;
        if (awake) tab.show();
    }

    private Tab make(Chrome in, Site site) throws IOException {
        Tab tab = new Tab(in, site, memory.linked(site), memory.answered(site), volume, false, dark, frames);
        tabs.put(site, tab);
        tab.onStore = () -> {
            if (site != Site.TIKTOK || wanted != site || memory.linked(site)) return;
            walled = site;
            run(() -> {
                if (walled(site)) hideOpen();
            });
        };
        tab.onLinked = is -> {
            if (memory.linked(site) == is) return;
            memory.linked(site, is);
            // The other version of the site might be the right one now.
            run(() -> {
                if (wanted == site) show(site);
            });
        };
        tab.onSong = () -> {
            Tab before = singer;
            if (before == tab || !tab.sings()) return;
            singer = tab;
            // Only one of them at a time.
            if (before != null && before.sings()) before.sing(Sing.PAUSE);
        };
        tab.onNote = (title, text, number) -> {
            Listener to = listener;
            if (to != null) to.note(site, title, text, () -> finger.execute(() -> tab.helper("note(" + number + ")")));
        };
        tab.onWish = (website, wish) -> {
            Listener to = listener;
            if (to == null) tab.answer(wish, false);
            else to.wish(site, website, wish, yes -> run(() -> tab.answer(wish, yes)));
        };
        tab.onFiles = what -> {
            Listener to = listener;
            if (to != null) to.picture(site, what);
        };
        return tab;
    }

    private void hideOpen() {
        release();
        Tab tab = open;
        open = null;
        if (tab != null) tab.hide();
        frames.clear();
    }

    private interface Work {
        void run() throws Exception;
    }

    private void run(Work job) {
        if (work.isShutdown()) return;
        work.execute(() -> {
            try {
                job.run();
            } catch (Exception e) {
                LOG.warn("oPhone's browser had a problem", e);
                window = null;
                state = State.FAILED;
                stopChrome();
            }
        });
    }

    /** Chrome can crash too. */
    public boolean lost() {
        Chrome in = chrome;
        return in != null && !in.running();
    }

    // ---------------------------------------------------------------- the finger

    public enum Touch {
        DOWN("touchStart", "mousePressed"), MOVE("touchMove", "mouseMoved"), UP("touchEnd", "mouseReleased"),
        /** Gone without a press, somewhere that nothing is. */
        LOST("touchCancel", "mouseReleased");

        private final String finger, mouse;

        Touch(String finger, String mouse) {
            this.finger = finger;
            this.mouse = mouse;
        }
    }

    private void finger(Consumer<Tab> what) {
        Tab tab = open;
        if (tab == null || finger.isShutdown()) return;
        finger.execute(() -> {
            if (open == tab) what.accept(tab);
        });
    }

    /** At a place on the glass, as large as a phone's website is: {@link #WIDTH} from side to side. */
    public void touch(Touch what, double x, double y) {
        finger(tab -> touch(tab, what, x * tab.zoom(), y * tab.zoom()));
    }

    private static void touch(Tab tab, Touch what, double x, double y) {
        if (tab.computer) {
            tab.send("Input.dispatchMouseEvent", "type", what.mouse, "x", x, "y", y, "button", "left", "buttons", what == Touch.UP || what == Touch.LOST ? 0 : 1, "clickCount", 1);
            return;
        }
        var points = new com.google.gson.JsonArray();
        if (what != Touch.UP && what != Touch.LOST) points.add(Tab.json("x", x, "y", y));
        tab.send("Input.dispatchTouchEvent", "type", what.finger, "touchPoints", points);
    }

    /** Moves the mouse on a site for computers. A phone doesn't know where a finger is before it touches. */
    public void hover(double x, double y) {
        Tab tab = open;
        if (tab != null && tab.computer) finger(on -> on.send("Input.dispatchMouseEvent", "type", "mouseMoved", "x", x * on.zoom(), "y", y * on.zoom()));
    }

    private static final long BETWEEN = TimeUnit.MILLISECONDS.toNanos(320);
    private double turned;
    private long lastFlick = System.nanoTime() - BETWEEN;

    /**
     * The mouse wheel at a place on the glass. Where one video comes after the other it goes to the next or the last one, anywhere else it scrolls.
     *
     * @param amount how far, 1 for a notch down
     */
    public void wheel(double glassX, double glassY, double amount) {
        finger(tab -> {
            double x = glassX * tab.zoom(), y = glassY * tab.zoom();
            if (!tab.feed) {
                scroll(tab, x, y, amount);
                return;
            }
            // Comments on a video are a list of their own.
            tab.helper("list(" + Tab.number((float) x) + "," + Tab.number((float) y) + ")").whenComplete((answer, error) -> {
                boolean list = answer != null && answer.has("result") && answer.getAsJsonObject("result").has("value") && answer.getAsJsonObject("result").get("value").getAsBoolean();
                if (list) scroll(tab, x, y, amount);
                else turn(amount);
            });
        });
    }

    private static void scroll(Tab tab, double x, double y, double amount) {
        tab.send("Input.dispatchMouseEvent", "type", "mouseWheel", "x", x, "y", y, "deltaX", 0, "deltaY", amount * 110);
    }

    /** A trackpad turns the wheel a little at a time and goes on after the fingers have left, which is still one swipe. */
    private synchronized void turn(double amount) {
        long now = System.nanoTime();
        if (now - lastFlick < BETWEEN) return;
        if (turned * amount < 0) turned = 0;
        turned += amount;
        if (Math.abs(turned) < 0.9) return;
        flick(turned > 0);
        turned = 0;
        lastFlick = now;
    }

    /** To the next video or the one before. */
    public void flick(boolean next) {
        finger(tab -> {
            if (tab.computer) {
                key(tab, next ? Key.DOWN : Key.UP, 0);
                return;
            }
            // On the left, away from the buttons, and as fast as a thumb.
            double x = WIDTH * 0.3, from = HEIGHT * (next ? 0.74 : 0.3), to = HEIGHT * (next ? 0.2 : 0.84);
            touch(tab, Touch.DOWN, x, from);
            for (int i = 1; i <= 8; i++) {
                Chrome.pause(11);
                touch(tab, Touch.MOVE, x, from + (to - from) * i / 8);
            }
            touch(tab, Touch.UP, x, to);
        });
    }

    /** @param none happens when there's no page before this one, on some thread */
    public void back(Runnable none) {
        finger(tab -> tab.back(none));
    }

    public void reload() {
        finger(Tab::reload);
    }

    /** What somebody typed into the address bar: an address, or something to look up. */
    public void go(String typed) {
        String url = address(typed);
        // After whatever is still opening, so nothing that was typed early gets lost.
        if (!url.isEmpty()) run(() -> finger(tab -> tab.go(url)));
    }

    static String address(String typed) {
        String text = typed.strip();
        if (text.isEmpty()) return "";
        if (text.matches("(?i)https?://\\S+")) return text;
        // Something like wiki.example.com/page, and not "3.5 hours" or "file:".
        if (text.matches("(?i)([a-z0-9-]+\\.)+[a-z]{2,}(:\\d+)?([/?#]\\S*)?")) return "https://" + text;
        return "https://www.google.com/search?q=" + URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    /** Something that turns videos into other ones. */
    public interface Milling {
        void with(Mill mill) throws Exception;
    }

    /** How many videos are being turned into others right now. */
    private final java.util.concurrent.atomic.AtomicInteger milling = new java.util.concurrent.atomic.AtomicInteger();
    /** Whether Chrome may stop as soon as that's done. */
    private volatile boolean tired;

    /** Does that on a thread of its own, one after the other, so websites go on meanwhile. */
    public void mill(Milling job, Consumer<Exception> failed) {
        milling.incrementAndGet();
        run(() -> {
            Chrome in;
            try {
                in = chrome();
            } catch (IOException e) {
                milling.decrementAndGet();
                failed.accept(e);
                throw e;
            }
            thread("oPhone mill", () -> {
                synchronized (milling) {
                    try (Mill mill = new Mill(in)) {
                        job.with(mill);
                    } catch (Exception e) {
                        failed.accept(e);
                    } finally {
                        if (milling.decrementAndGet() == 0 && tired) run(this::stopChrome);
                    }
                }
            });
        });
    }

    /** The name of the microphone that's used in here from now on, or nothing for the one that's chosen in the computer's own settings. */
    public static volatile String microphone = "";

    /** The same for a script. */
    static String which() {
        return new com.google.gson.JsonPrimitive(microphone).toString();
    }

    /** Something to call with, which has nothing to do with the websites and stays until it's closed. */
    public Telephone telephone(Telephone.Ear ear) {
        return new Telephone(folder, more, servers, ear);
    }

    /** Something for a live, which has nothing to do with the websites either. */
    public Broadcast broadcast(Broadcast.Ear ear) {
        return new Broadcast(folder, more, ear);
    }

    /** Tests stay on this computer. */
    List<String> servers = Telephone.SERVERS;

    /** Gives the site the picture or the video it asked for. */
    public void file(Site site, Path file) {
        files(site, List.of(file));
    }

    /** All of them, if it takes several. */
    public void files(Site site, List<Path> files) {
        run(() -> {
            Tab tab = tabs.get(site);
            if (tab != null) tab.files(files);
        });
    }

    public void type(String text) {
        finger(tab -> tab.send("Input.insertText", "text", text));
    }

    /** The keys that do something on a website other than writing a letter. */
    public enum Key {
        BACKSPACE("Backspace", 8), TAB("Tab", 9), ENTER("Enter", 13), LEFT("ArrowLeft", 37), UP("ArrowUp", 38), RIGHT("ArrowRight", 39), DOWN("ArrowDown", 40),
        DELETE("Delete", 46), HOME("Home", 36), END("End", 35);

        private final String name;
        private final int code;

        Key(String name, int code) {
            this.name = name;
            this.code = code;
        }
    }

    public static final int ALT = 1, CONTROL = 2, COMMAND = 4, SHIFT = 8;

    public void key(Key key, int modifiers) {
        finger(tab -> key(tab, key, modifiers));
    }

    private static void key(Tab tab, Key key, int modifiers) {
        JsonObject down = Tab.json("type", key == Key.ENTER ? "keyDown" : "rawKeyDown", "key", key.name, "code", key.name, "windowsVirtualKeyCode", key.code, "modifiers", modifiers);
        if (key == Key.ENTER) down.addProperty("text", "\r");
        tab.send("Input.dispatchKeyEvent", down);
        tab.send("Input.dispatchKeyEvent", "type", "keyUp", "key", key.name, "code", key.name, "windowsVirtualKeyCode", key.code, "modifiers", modifiers);
    }

    /** What's down right now, by the game's number for it. Only the finger's thread uses it. */
    private final Map<Integer, Keys.Named> held = new java.util.HashMap<>();

    /**
     * A key of something to play, for as long as it's really held.
     *
     * @param key by the number the game has for it, the same way around as the modifiers here
     */
    public void press(int key, boolean down, int modifiers) {
        finger(tab -> {
            Keys.Named named = down ? Keys.of(key, (modifiers & SHIFT) != 0) : held.remove(key);
            if (named == null) return;
            // It was already down, so this is only what keyboards do with a key that's held.
            boolean again = down && held.put(key, named) != null;
            JsonObject event = named.event(!down ? "keyUp" : named.letter().isEmpty() ? "rawKeyDown" : "keyDown", modifiers);
            if (down && !named.letter().isEmpty()) event.addProperty("text", named.letter());
            if (again) event.addProperty("autoRepeat", true);
            tab.send("Input.dispatchKeyEvent", event);
        });
    }

    /** Lets go of every key, for when nobody would hear about it anymore. */
    public void release() {
        Tab tab = open;
        if (tab == null || finger.isShutdown()) return;
        finger.execute(() -> {
            held.values().forEach(named -> tab.send("Input.dispatchKeyEvent", named.event("keyUp", 0)));
            held.clear();
        });
    }

    /** Such as selectAll or undo, by the names that browsers have for them. */
    public void edit(String command) {
        var commands = new com.google.gson.JsonArray();
        commands.add(command);
        finger(tab -> {
            tab.send("Input.dispatchKeyEvent", "type", "rawKeyDown", "key", "F24", "code", "F24", "windowsVirtualKeyCode", 135, "commands", commands);
            tab.send("Input.dispatchKeyEvent", "type", "keyUp", "key", "F24", "code", "F24", "windowsVirtualKeyCode", 135);
        });
    }

    /** What's selected on the site, for copying. */
    public void selected(Consumer<String> then) {
        finger(tab -> tab.helper("selected()").thenAccept(answer -> {
            JsonObject result = answer.getAsJsonObject("result");
            if (result.has("value") && !result.get("value").getAsString().isEmpty()) then.accept(result.get("value").getAsString());
        }));
    }

    // ---------------------------------------------------------------- threads that never keep the game open

    static void thread(String name, Runnable task) {
        daemon(name, task).start();
    }

    private static Thread daemon(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }
}
