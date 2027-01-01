package com.studiobing.ophone.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** One site, open in Chrome the size of a phone. */
final class Tab implements Chrome.Events {
    /** The usual ones: {@link Web#WIDTH}. */
    static final int WIDTH = 414, HEIGHT = 805, LONG = 897;
    private static final float STEP = 0.25F;
    private static final int STEPS = 2;
    private static final String WORLD = "phone";
    /** Where sites send people to get their app. On this phone that would be the end of scrolling. */
    private static final String[] STORES = {"*://apps.apple.com/*", "*://itunes.apple.com/*", "*://play.google.com/*", "*://*.onelink.me/*", "*://*.app.link/*", "*://*.adjust.com/*"};
    private static final Pattern STORE = Pattern.compile("^https?://(apps\\.apple\\.com|itunes\\.apple\\.com|play\\.google\\.com|[^/]*\\.(onelink\\.me|app\\.link|adjust\\.com))/");

    final Site site;
    /** Pretends to be a computer. */
    final boolean computer;
    /** Whether it says the same about itself as the window does. */
    final boolean same;
    private final Chrome chrome;
    private final Frames frames;
    private final String target, session;
    /** Where the helper runs, or -1 while the site is loading. */
    private volatile int world = -1;
    private volatile boolean shown;
    /** Whether it has been anywhere yet, as every tab starts out empty. */
    private boolean moved;
    volatile boolean typing, loud;
    /** The site asks whether somebody's really there. */
    volatile boolean check;
    /** Whether that's a question the site asks, and not only a page where one may come. */
    volatile boolean asks;
    /** Whether nothing of the site is there before that. */
    volatile boolean shut;
    /** When it did last. */
    private volatile long asked;
    /** Shows one video after the other, so the mouse wheel goes to the next one. */
    volatile boolean feed;
    /** The phone lies on its side, for a wide video or for a site that's too wide otherwise. */
    volatile boolean sideways;
    /** A wide video fills the screen. */
    private volatile boolean video;
    private volatile float fine = 1;
    /** How many steps of sharpness a film has given up, so all of its pictures arrive. */
    private volatile int less;
    /** To notice that: how many pictures there were on the glass when, how many the film had shown by then or -1, and for how long it's been too few. */
    private int late;
    private long since, came;
    private volatile double had = -1;
    /** How much is new, by the number the site puts into its title. */
    volatile int unread;
    volatile String url = "", title = "";
    /** Gets told about a message: its title, its text, and its number to open it. */
    volatile Note onNote;
    /** Gets told when the site wants to use the microphone or the camera, with the name of the website. */
    volatile BiConsumer<String, Web.Wish> onWish;
    /** Whether the site is listening right now, and whether it's watching. */
    volatile boolean listening, filming;
    /** Which camera the site gets: the one next to the glass, or the one on the back. */
    volatile boolean back;
    /** Gets told when the site wants pictures or videos. */
    volatile Consumer<Web.Wants> onFiles;
    private volatile int files;
    private volatile boolean lively, dark;
    private volatile float loudness;

    interface Note {
        void say(String title, String text, int number);
    }

    /** What a music site is playing, or was playing before it stopped. */
    volatile Web.@Nullable Song song;
    /** The site stopped it by itself while nobody was looking, as YouTube does for everybody without Premium, or there's nothing left to play. */
    volatile boolean over;
    /** Stopped by a call, so it goes on after that. */
    volatile boolean held;
    /** Gets told when a song starts or stops. */
    volatile Runnable onSong;

    /** Gets told when the site knows whether someone's signed in. */
    volatile Consumer<Boolean> onLinked;
    /** Gets told when the site wanted to go to an app store instead of doing what it was asked for. */
    volatile Runnable onStore;

    /** @param same whether it has to be the same browser as the window: {@link Web.Memory#answered} */
    Tab(Chrome chrome, Site site, boolean linked, boolean same, float volume, boolean awake, boolean dark, Frames frames) throws IOException {
        this.chrome = chrome;
        this.site = site;
        this.frames = frames;
        this.same = same;
        computer = same || site.computer(linked);
        url = site.start(linked);
        sideways = site.sideways(url);
        target = chrome.page(false, 20);
        session = chrome.ask(null, "Target.attachToTarget", json("targetId", target, "flatten", true), 20).get("sessionId").getAsString();
        lively = awake;
        loudness = volume;
        chrome.listeners.add(this);
        send("Page.enable");
        send("Runtime.enable");
        size();
        dark(dark);
        send("Page.setInterceptFileChooserDialog", "enabled", true);
        JsonObject itself = same ? chrome.itself() : null;
        if (itself == null) pretend(chrome, session, computer);
        else chrome.send(session, "Emulation.setUserAgentOverride", itself);
        // They'd take room away from the page, which nothing on a phone does.
        if (computer) send("Emulation.setScrollbarsHidden", "hidden", true);
        String helper = HELPER.replace("__APP__", site.id).replace("__COMPUTER__", String.valueOf(computer)).replace("__GAME__", String.valueOf(site.game())).replace("__MUSIC__", String.valueOf(site.music())).replace("__VOLUME__", number(volume)).replace("__AWAKE__", String.valueOf(awake)).replace("__DARK__", String.valueOf(dark));
        JsonArray stores = new JsonArray();
        for (String store : STORES) stores.add(json("urlPattern", store, "resourceType", "Document"));
        // On Google that's just another website.
        if (site != Site.GOOGLE) send("Fetch.enable", "patterns", stores);
        send("Page.addScriptToEvaluateOnNewDocument", "source", helper, "worldName", WORLD);
        send("Runtime.addBinding", "name", "phoneSay", "executionContextName", WORLD);
        send("Runtime.addBinding", "name", "phoneMic");
        send("Page.addScriptToEvaluateOnNewDocument", "source", MEDIA);
        if (site.music()) send("Page.addScriptToEvaluateOnNewDocument", "source", SONGS);
        if (site.tells()) {
            send("Runtime.addBinding", "name", "phoneNote");
            send("Page.addScriptToEvaluateOnNewDocument", "source", NOTES);
        }
        send("Page.navigate", "url", site.start(linked));
    }

    /** Also for a moment after it, as some ask again and again. */
    boolean checks() {
        long now = System.nanoTime();
        if (check) asked = now;
        return check || asked != 0 && now - asked < 5_000_000_000L;
    }

    private void size() {
        // As many pixels as the glass has, however much of the site is on it.
        send("Emulation.setDeviceMetricsOverride", "width", Math.round(width() * zoom()), "height", Math.round(height() * zoom()),
            "deviceScaleFactor", Web.sharpness * finer() / zoom(), "mobile", !computer);
    }

    /** How much more of the site fits on the glass. As a computer Uber Eats needs the room. */
    float zoom() {
        return same && site == Site.UBEREATS ? 1.6F : site.zoom();
    }

    /** How many times more pixels than usual there are for something that fills the screen. */
    private float finer() {
        return sideways && film() ? Math.max(1, fine - less * STEP) : 1;
    }

    /** Whether it's something to watch or to play, and not a page that's only wide. */
    boolean film() {
        return video || site == Site.ROBLOX;
    }

    /** @param pixels how many of the window's the long side of the glass has */
    void fine(float pixels) {
        // In steps, so nothing changes while the phone is still moving. More than this, and there'd be fewer pictures each second.
        float now = Math.clamp((float) Math.ceil(pixels / (Web.LONG * Web.sharpness) * 4 - 0.1F) / 4, 1, 1.5F);
        if (now == fine) return;
        fine = now;
        had = -1;
        if (!sideways || !film()) return;
        size();
        if (shown) stream();
        sharp();
    }

    /** Of the glass. The page is larger by the site's zoom. */
    int width() {
        return sideways ? Web.LONG : Web.WIDTH;
    }

    int height() {
        return sideways ? Web.TALL : site.height();
    }

    /** As large as the phone is now. */
    void fit() {
        had = -1;
        size();
        if (shown) stream();
    }

    /** Lies down or stands up, by what the site shows and where it is. */
    private void turn() {
        boolean is = video || site.sideways(url);
        if (sideways == is) return;
        sideways = is;
        // The next film may try again to be a bit sharper than the last one could.
        if (is && less > 0) less--;
        had = -1;
        size();
        if (shown) stream();
        sharp();
    }

    /** A film that keeps going is better than a sharp one. While the computer is too busy for all of its pictures, they get smaller. */
    private void keepsUp() {
        long now = System.nanoTime();
        if (now - since < 1_000_000_000L) return;
        // Not the ones that arrive, but the ones that were unpacked in time to be seen.
        long count = frames.count();
        double seconds = (now - since) / 1e9, pictures = Math.max(0, count - came) / seconds;
        came = count;
        since = now;
        if (!shown || finer() == 1) {
            had = -1;
            return;
        }
        helper("shown()").thenAccept(answer -> {
            if (!answer.has("result") || !answer.getAsJsonObject("result").has("value")) return;
            double all = answer.getAsJsonObject("result").get("value").getAsDouble(), before = had;
            had = all;
            // It only just started, or it's another version of the film that counts from the beginning.
            int steps = before < 0 || all < before ? 0 : tooSharp(pictures, (all - before) / seconds);
            late = steps == 0 ? 0 : late + 1;
            if (late < 2) return;
            late = 0;
            had = -1;
            less = Math.min(STEPS, less + steps);
            size();
            if (shown) stream();
        });
    }

    /** How many steps of sharpness to give up when this many of the film's own pictures arrive each second. */
    static int tooSharp(double pictures, double film) {
        double part = pictures / Math.clamp(film, 1, 60);
        return part < 0.4 ? 2 : part < 0.7 ? 1 : 0;
    }

    /** YouTube sends the version that fits the glass. Other sites find that out by themselves. */
    private void sharp() {
        if (site == Site.YOUTUBE) send("Runtime.evaluate", "expression", SHARP.strip() + "('" + (!sideways ? "auto" : finer() > 1 ? "hd1440" : "hd1080") + "')");
    }

    /** Whether the phone has its dark look, which most sites have one of their own for. */
    void dark(boolean dark) {
        this.dark = dark;
        helper("dark(" + dark + ")");
        JsonArray looks = new JsonArray();
        looks.add(json("name", "prefers-color-scheme", "value", dark ? "dark" : "light"));
        send("Emulation.setEmulatedMedia", "features", looks);
    }

    /** Says it's a phone, or a computer with an ordinary Chrome. */
    static void pretend(Chrome chrome, String session, boolean computer) {
        JsonArray brands = new JsonArray();
        brands.add(json("brand", "Chromium", "version", chrome.version));
        brands.add(json("brand", "Google Chrome", "version", chrome.version));
        if (computer) {
            String system = Web.WINDOWS ? "Windows NT 10.0; Win64; x64" : Web.MAC ? "Macintosh; Intel Mac OS X 10_15_7" : "X11; Linux x86_64", processor = System.getProperty("os.arch", "");
            // Some only let people play or watch in a browser that says all of this.
            chrome.send(session, "Emulation.setUserAgentOverride", json("userAgent", agent(chrome, system, ""), "platform", Web.WINDOWS ? "Win32" : Web.MAC ? "MacIntel" : "Linux x86_64", "userAgentMetadata",
                json("brands", brands, "platform", Web.WINDOWS ? "Windows" : Web.MAC ? "macOS" : "Linux", "platformVersion", Web.WINDOWS || Web.MAC ? "15.0.0" : "6.8.0",
                    "architecture", processor.contains("aarch64") || processor.contains("arm") ? "arm" : "x86", "bitness", "64", "model", "", "mobile", false)));
            return;
        }
        chrome.send(session, "Emulation.setTouchEmulationEnabled", json("enabled", true, "maxTouchPoints", 5));
        chrome.send(session, "Emulation.setUserAgentOverride", json("userAgent", agent(chrome, "Linux; Android 10; K", "Mobile "), "platform", "Linux armv81", "userAgentMetadata",
            json("brands", brands, "platform", "Android", "platformVersion", "14.0.0", "architecture", "", "model", "K", "mobile", true)));
    }

    private static String agent(Chrome chrome, String system, String mobile) {
        return "Mozilla/5.0 (" + system + ") AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + chrome.version + ".0.0.0 " + mobile + "Safari/537.36";
    }

    @Override
    public void on(String from, String method, JsonObject params) {
        if (!from.equals(session)) return;
        switch (method) {
            case "Page.screencastFrame" -> {
                // Asking for the next one right away keeps it smooth.
                send("Page.screencastFrameAck", "sessionId", params.get("sessionId").getAsInt());
                if (shown) frames.accept(site, params.get("data").getAsString());
                keepsUp();
            }
            case "Runtime.executionContextCreated" -> {
                JsonObject context = params.getAsJsonObject("context"), about = context.getAsJsonObject("auxData");
                if (WORLD.equals(context.get("name").getAsString()) && about != null && about.has("frameId") && target.equals(about.get("frameId").getAsString())) {
                    world = context.get("id").getAsInt();
                    typing = false;
                    // Every page starts with how things were when the tab was made.
                    helper("volume(" + number(loudness) + ")");
                    helper("awake(" + lively + ")");
                    helper("dark(" + dark + ")");
                }
            }
            case "Runtime.executionContextsCleared" -> world = -1;
            case "Page.frameNavigated" -> {
                JsonObject frame = params.getAsJsonObject("frame");
                if (frame.has("parentId")) return;
                String before = url;
                url = frame.get("url").getAsString();
                // Roblox closes its tab when a game is over, and leaves this one empty because it can't.
                if (url.equals("about:blank") && site == Site.ROBLOX && before.startsWith("http") && moved) back(() -> go(site.start(true)));
                moved = true;
                listening = filming = loud = video = held = check = asks = shut = false;
                song = null;
                turn();
            }
            case "Page.navigatedWithinDocument" -> {
                if (!target.equals(params.get("frameId").getAsString())) return;
                url = params.get("url").getAsString();
                turn();
            }
            case "Page.fileChooserOpened" -> {
                files = params.has("backendNodeId") ? params.get("backendNodeId").getAsInt() : 0;
                boolean several = params.has("mode") && params.get("mode").getAsString().equals("selectMultiple");
                if (shown && files != 0) send("DOM.describeNode", "backendNodeId", files).handle((about, error) -> {
                    Consumer<Web.Wants> say = onFiles;
                    if (say != null) say.accept(new Web.Wants(Web.Wants.kinds(about == null ? "" : attribute(about.getAsJsonObject("node"), "accept")), several));
                    return null;
                });
            }
            case "Runtime.bindingCalled" -> {
                JsonObject said = JsonParser.parseString(params.get("payload").getAsString()).getAsJsonObject();
                if (params.get("name").getAsString().equals("phoneNote")) {
                    Note say = onNote;
                    if (say != null) say.say(text(said, "title"), text(said, "text"), said.get("number").getAsInt());
                    return;
                }
                if (params.get("name").getAsString().equals("phoneMic")) {
                    if (said.has("live")) listening = said.get("live").getAsInt() > 0;
                    if (said.has("films")) filming = said.get("films").getAsInt() > 0;
                    if (said.has("back")) back = said.get("back").getAsBoolean();
                    BiConsumer<String, Web.Wish> say = onWish;
                    if (said.has("wants") && say != null) say.accept(text(said, "wants"), text(said, "kind").equals("cam") ? Web.Wish.CAMERA : Web.Wish.MICROPHONE);
                    return;
                }
                if (said.has("loud")) loud = said.get("loud").getAsBoolean();
                if (said.has("song")) heard(said.getAsJsonObject("song"));
                if (said.has("check")) check = said.get("check").getAsBoolean();
                if (said.has("asks")) asks = said.get("asks").getAsBoolean();
                if (said.has("shut")) shut = said.get("shut").getAsBoolean();
                if (said.has("feed")) feed = said.get("feed").getAsBoolean();
                if (said.has("sideways")) {
                    video = said.get("sideways").getAsBoolean();
                    turn();
                }
                if (said.has("unread")) unread = said.get("unread").getAsInt();
                if (said.has("title")) title = text(said, "title");
                if (said.has("typing")) typing = said.get("typing").getAsBoolean();
                if (said.has("linked")) linked(said.get("linked").getAsBoolean());
                // The site looks different from what the phone knows. The names of its parts tell why.
                if (said.has("lost")) Web.LOG.warn("oPhone doesn't recognize {}: {}", site.title, said.get("lost").getAsString());
            }
            case "Page.windowOpen" -> popup(params.get("url").getAsString());
            // An empty answer leaves everything as it was, while a refusal would show an error page.
            case "Fetch.requestPaused" -> {
                send("Fetch.fulfillRequest", "requestId", params.get("requestId").getAsString(), "responseCode", 204);
                store();
            }
            // Nobody could see or answer these, and the site waits forever for it.
            case "Page.javascriptDialogOpening" -> send("Page.handleJavaScriptDialog", "accept", true);
            default -> {
            }
        }
    }

    /** What's written on a part of the page. They come one after the other, each with its name before it. */
    private static String attribute(JsonObject node, String name) {
        JsonArray all = node.getAsJsonArray("attributes");
        if (all != null) for (int i = 0; i + 1 < all.size(); i += 2) if (all.get(i).getAsString().equalsIgnoreCase(name)) return all.get(i + 1).getAsString();
        return "";
    }

    private static String text(JsonObject from, String key) {
        String text = from.get(key).getAsString();
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    /** Lets the site use something, or not anymore. */
    void answer(Web.Wish wish, boolean yes) {
        if (wish == Web.Wish.CAMERA) {
            // It isn't a real one, so Chrome has nothing to do with it.
            helper("cam(" + yes + ")");
            return;
        }
        // Until then Chrome itself refuses the microphone.
        String origin = url.replaceFirst("^(https?://[^/]+).*$", "$1");
        JsonObject wanted = json("origin", origin, "setting", yes ? "granted" : "denied");
        wanted.add("permission", json("name", "microphone"));
        chrome.send(null, "Browser.setPermission", wanted).whenComplete((done, error) -> {
            if (error != null) Web.LOG.warn("oPhone couldn't change who may use the microphone", error);
            helper("mic(" + yes + "," + Web.which() + ")");
        });
    }

    /** Ends what it's using right now. */
    void stop(Web.Wish wish) {
        if (wish == Web.Wish.CAMERA ? filming : listening) helper(wish == Web.Wish.CAMERA ? "cam('off')" : "mic('off')");
    }

    /** The next picture from the camera, or an empty one when it's covered. */
    void film(String picture) {
        helper("film('" + picture + "')");
    }

    /** Turns to the other camera. The site keeps the one it has, which shows something else from now on. */
    void turn(boolean back) {
        this.back = back;
        helper("turn(" + back + ")");
    }

    /** Gives the site pictures or videos from this computer. */
    void files(java.util.List<java.nio.file.Path> all) {
        JsonArray list = new JsonArray();
        all.forEach(file -> list.add(file.toString()));
        if (files != 0) send("DOM.setFileInputFiles", "files", list, "backendNodeId", files);
        files = 0;
    }

    // ---------------------------------------------------------------- songs

    private void heard(JsonObject said) {
        boolean plays = said.get("playing").getAsBoolean();
        if (plays) over = false;
        else if (!shown && sings()) over = true;
        song = new Web.Song(site, text(said, "title"), text(said, "artist"), said.get("cover").getAsString(), Math.max(0, said.get("length").getAsDouble()), Math.max(0, said.get("at").getAsDouble()),
            plays, said.get("skips").getAsBoolean(), said.get("rewinds").getAsBoolean(), System.nanoTime());
        Runnable say = onSong;
        if (say != null) say.run();
    }

    /** Whether a song is playing right now. */
    boolean sings() {
        Web.Song now = song;
        return now != null && now.playing();
    }

    /** What the player sees changes right away, and the site says a moment later what came of it. */
    void sing(Web.Sing what) {
        Web.Song now = song;
        held = false;
        if (now != null && what != Web.Sing.SKIP && what != Web.Sing.REWIND) song = now.now(what == Web.Sing.PLAY);
        // It may have been put to sleep with nothing playing.
        if (what == Web.Sing.PLAY && !lively) awake(true);
        helper("sing('" + what.action + "')");
    }

    /** Waits for the end of a call. */
    void hold(boolean hold) {
        if (hold == held || hold && !sings()) return;
        sing(hold ? Web.Sing.PAUSE : Web.Sing.PLAY);
        held = hold;
    }

    private void linked(boolean is) {
        Consumer<Boolean> say = onLinked;
        if (say != null) say.accept(is);
    }

    /** A page that opens an empty tab first, and then says what goes in there. */
    @Override
    public void popup(String opener, String url) {
        if (opener.equals(target)) popup(url);
    }

    /** What would open in a new tab opens here instead, as there's nowhere to see other tabs. {@link Chrome} closes the new one. */
    private void popup(String url) {
        // The other one was in front for a moment.
        if (shown) front();
        if (site != Site.GOOGLE && STORE.matcher(url).find()) store();
        else if (url.startsWith("http")) send("Page.navigate", "url", url);
    }

    private void store() {
        Runnable say = onStore;
        if (say != null) say.run();
    }

    CompletableFuture<JsonObject> send(String method, Object... params) {
        return send(method, json(params));
    }

    CompletableFuture<JsonObject> send(String method, JsonObject params) {
        return chrome.send(session, method, params);
    }

    /** Runs something in the helper. Does nothing while the site is still loading. */
    CompletableFuture<JsonObject> helper(String code) {
        int in = world;
        if (in < 0) return CompletableFuture.failedFuture(new IOException("still loading"));
        return send("Runtime.evaluate", "expression", "phone." + code, "contextId", in, "returnByValue", true);
    }

    void show() {
        shown = true;
        frames.clear();
        // Only then does it know that somebody's reading.
        send("Emulation.setFocusEmulationEnabled", "enabled", true);
        send("Page.setWebLifecycleState", "state", "active");
        front();
        awake(true);
        stream();
    }

    /** Only a site that's in front may fill the screen. It loses that place whenever it's hidden and to every other one that's made, and never gets it back by itself. */
    void front() {
        send("Page.bringToFront");
    }

    private void stream() {
        send("Page.stopScreencast");
        // Sharp enough to read, and small enough to unpack 30 times a second.
        float sharp = Web.sharpness * finer();
        send("Page.startScreencast", "format", "jpeg", "quality", 85, "maxWidth", Math.round(width() * sharp), "maxHeight", Math.round(height() * sharp));
    }

    /** Stops the video and its sound, and leaves everything where it was. Songs go on, unless the site itself stops them when nobody's looking. */
    void hide() {
        shown = false;
        // A call goes on, like on every phone. Anything else has no reason to listen while it's closed.
        if (!site.tells()) {
            stop(Web.Wish.MICROPHONE);
            stop(Web.Wish.CAMERA);
        }
        // Nobody's on camera with the app closed.
        else if (filming) film("");
        if ((!listening || !site.tells()) && !sings()) awake(false);
        send("Page.stopScreencast");
        send("Emulation.setFocusEmulationEnabled", "enabled", false);
    }

    private void awake(boolean awake) {
        lively = awake;
        helper("awake(" + awake + ")");
    }

    void volume(float volume) {
        loudness = volume;
        helper("volume(" + number(volume) + ")");
    }

    void go(String to) {
        send("Page.navigate", "url", to);
    }

    void reload() {
        send("Page.reload");
    }

    /** One step back, or tells that there's none left. */
    void back(Runnable none) {
        helper("back()").handle((answer, error) -> answer != null && answer.getAsJsonObject("result").has("value") && answer.getAsJsonObject("result").get("value").getAsBoolean()).thenAccept(done -> {
            if (done) return;
            send("Page.getNavigationHistory").thenAccept(history -> {
                int at = history.get("currentIndex").getAsInt();
                // The first one is the empty page it started with.
                if (at > 1) send("Page.navigateToHistoryEntry", "entryId", history.getAsJsonArray("entries").get(at - 1).getAsJsonObject().get("id").getAsInt());
                else none.run();
            });
        });
    }

    /** Signs out by forgetting everything this site has saved. */
    void forget() throws IOException {
        for (String place : site.places) chrome.ask(session, "Storage.clearDataForOrigin", json("origin", place, "storageTypes", "all"), 10);
    }

    void close() {
        shown = false;
        chrome.listeners.remove(this);
        chrome.send(null, "Target.closeTarget", json("targetId", target));
    }

    static String number(float value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    static JsonObject json(Object... pairs) {
        JsonObject object = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2) {
            String key = (String) pairs[i];
            switch (pairs[i + 1]) {
                case String text -> object.addProperty(key, text);
                case Number number -> object.addProperty(key, number);
                case Boolean yes -> object.addProperty(key, yes);
                case com.google.gson.JsonElement element -> object.add(key, element);
                default -> throw new IllegalArgumentException(key);
            }
        }
        return object;
    }

    private static final String HELPER = read("page.js"), NOTES = read("notes.js"), MEDIA = hearing("media.js"), SONGS = read("songs.js"), SHARP = read("sharp.js");

    /** One that opens the microphone. */
    static String hearing(String name) {
        return read(name).replace("/*HEAR*/", read("hear.js"));
    }

    static String read(String name) {
        try (InputStream in = Tab.class.getResourceAsStream("/assets/ophone/web/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException(name + " is missing", e);
        }
    }
}
