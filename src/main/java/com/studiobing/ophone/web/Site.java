package com.studiobing.ophone.web;

import java.util.List;

/** The apps that are real websites, so everything in them is the site's own. */
public enum Site {
    YOUTUBE("youtube", "YouTube", "https://m.youtube.com/shorts", "https://m.youtube.com/", false,
        "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F",
        List.of("https://www.youtube.com", "https://m.youtube.com", "https://youtube.com", "https://accounts.google.com", "https://www.google.com", "https://google.com")),
    /** Its phone site only sends people to the app when they like or comment. The one for computers does both, but wants an account first. */
    TIKTOK("tiktok", "TikTok", "https://www.tiktok.com/foryou", "https://www.tiktok.com/foryou", true,
        "https://www.tiktok.com/login",
        List.of("https://www.tiktok.com", "https://tiktok.com", "https://m.tiktok.com")),
    INSTAGRAM("instagram", "Instagram", "https://www.instagram.com/reels/", "https://www.instagram.com/", false,
        "https://www.instagram.com/accounts/login/",
        List.of("https://www.instagram.com", "https://instagram.com")),
    /** Its phone site is nothing but a link to the app. */
    DISCORD("discord", "Discord", "https://discord.com/login", "https://discord.com/channels/@me", true,
        "https://discord.com/login",
        List.of("https://discord.com"), Is.PRIVATE, Is.TELLS),
    CHATGPT("chatgpt", "ChatGPT", "https://chatgpt.com/", "https://chatgpt.com/", false,
        "https://chatgpt.com/auth/login",
        List.of("https://chatgpt.com", "https://auth.openai.com", "https://openai.com")),
    CLAUDE("claude", "Claude", "https://claude.ai/login", "https://claude.ai/new", false,
        "https://claude.ai/login",
        List.of("https://claude.ai"), Is.PRIVATE),
    GEMINI("gemini", "Gemini", "https://gemini.google.com/app", "https://gemini.google.com/app", false,
        "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fgemini.google.com%2Fapp",
        YOUTUBE.places),
    GMAIL("gmail", "Gmail", "https://mail.google.com/mail/mu/mp/", "https://mail.google.com/mail/mu/mp/", false,
        "https://accounts.google.com/ServiceLogin?service=mail&continue=https%3A%2F%2Fmail.google.com%2Fmail%2F",
        YOUTUBE.places, Is.PRIVATE),
    /** Texts to real phones, and calls. Guests would only see an ad for companies, and whoever has no number yet gets to pick one first. */
    VOICE("googlevoice", "Google Voice", "https://voice.google.com/signup", "https://voice.google.com/u/0/messages", false,
        "https://accounts.google.com/ServiceLogin?service=grandcentral&continue=https%3A%2F%2Fvoice.google.com%2Fsignup",
        java.util.stream.Stream.concat(java.util.stream.Stream.of("https://voice.google.com"), YOUTUBE.places.stream()).toList(), Is.PRIVATE, Is.TELLS),
    /** Only made for computers. Its camera is the one in the game. */
    SNAPCHAT("snapchat", "Snapchat", "https://www.snapchat.com/web", "https://www.snapchat.com/web", true,
        "https://accounts.snapchat.com/v2/login?continue=https%3A%2F%2Fwww.snapchat.com%2Fweb",
        List.of("https://www.snapchat.com", "https://web.snapchat.com", "https://accounts.snapchat.com"), Is.COMPUTER, Is.PRIVATE),
    /** Real songs with the player's own Apple account, on Apple's own site. */
    APPLEMUSIC("applemusic", "Apple Music", "https://music.apple.com/new", "https://music.apple.com/home", false,
        "https://music.apple.com/login",
        List.of("https://music.apple.com", "https://idmsa.apple.com", "https://account.apple.com", "https://buy.music.apple.com", "https://authorize.music.apple.com"), Is.MUSIC),
    SPOTIFY("spotify", "Spotify", "https://open.spotify.com/", "https://open.spotify.com/", false,
        "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F",
        List.of("https://open.spotify.com", "https://accounts.spotify.com", "https://www.spotify.com"), Is.MUSIC),
    /** Uses the same account as YouTube. */
    YTMUSIC("ytmusic", "YouTube Music", "https://music.youtube.com/", "https://music.youtube.com/", false,
        "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F",
        java.util.stream.Stream.concat(java.util.stream.Stream.of("https://music.youtube.com"), YOUTUBE.places.stream()).toList(), Is.MUSIC),
    TWITCH("twitch", "Twitch", "https://m.twitch.tv/", "https://m.twitch.tv/", false,
        "https://www.twitch.tv/login",
        List.of("https://m.twitch.tv", "https://www.twitch.tv", "https://twitch.tv")),
    /** Its editor needs a lot of room. Without an account it opens, but keeps nothing. */
    CAPCUT("capcut", "CapCut", "https://www.capcut.com/editor", "https://www.capcut.com/my-edit", true,
        "https://www.capcut.com/login",
        List.of("https://www.capcut.com"), Is.COMPUTER, Is.WIDE),
    NETFLIX("netflix", "Netflix", "https://www.netflix.com/", "https://www.netflix.com/browse", true,
        "https://www.netflix.com/login",
        List.of("https://www.netflix.com"), Is.PRIVATE),
    PRIME("prime", "Prime Video", "https://www.primevideo.com/", "https://www.primevideo.com/", false,
        "https://www.primevideo.com/auth-redirect",
        List.of("https://www.primevideo.com", "https://www.amazon.com")),
    DISNEY("disney", "Disney+", "https://www.disneyplus.com/", "https://www.disneyplus.com/home", true,
        "https://www.disneyplus.com/identity/login/enter-email",
        List.of("https://www.disneyplus.com", "https://disneyplus.com"), Is.PRIVATE),
    HULU("hulu", "Hulu", "https://www.hulu.com/welcome", "https://www.hulu.com/hub/home", true,
        "https://auth.hulu.com/web/login",
        List.of("https://www.hulu.com", "https://secure.hulu.com", "https://auth.hulu.com"), Is.PRIVATE),
    MAX("max", "HBO Max", "https://www.hbomax.com/", "https://play.hbomax.com/", true,
        "https://auth.hbomax.com/login",
        List.of("https://www.hbomax.com", "https://play.hbomax.com", "https://auth.hbomax.com"), Is.PRIVATE),
    PEACOCK("peacock", "Peacock", "https://www.peacocktv.com/", "https://www.peacocktv.com/watch/home", true,
        "https://www.peacocktv.com/signin",
        List.of("https://www.peacocktv.com"), Is.PRIVATE),
    PARAMOUNT("paramount", "Paramount+", "https://www.paramountplus.com/", "https://www.paramountplus.com/home/", true,
        "https://www.paramountplus.com/account/signin/",
        List.of("https://www.paramountplus.com"), Is.PRIVATE),
    APPLETV("appletv", "Apple TV", "https://tv.apple.com/", "https://tv.apple.com/", false,
        "https://tv.apple.com/login",
        List.of("https://tv.apple.com")),
    /** What checks for robots there turns the phone version away as well, so at least it's the same browser that somebody has signed in with. */
    CRUNCHYROLL("crunchyroll", "Crunchyroll", "https://www.crunchyroll.com/", "https://www.crunchyroll.com/discover", true,
        "https://sso.crunchyroll.com/login",
        List.of("https://www.crunchyroll.com", "https://sso.crunchyroll.com"), Is.COMPUTER, Is.PRIVATE),
    /** On phones it plays nothing and only sends people to its app. */
    TUBI("tubi", "Tubi", "https://tubitv.com/", "https://tubitv.com/home", true,
        "https://tubitv.com/login",
        List.of("https://tubitv.com"), Is.COMPUTER),
    PLUTO("pluto", "Pluto TV", "https://pluto.tv/", "https://pluto.tv/", false,
        "https://pluto.tv/account/sign-in",
        List.of("https://pluto.tv")),
    CHESS("chess", "Chess.com", "https://www.chess.com/play/computer", "https://www.chess.com/home", false,
        "https://www.chess.com/login",
        List.of("https://www.chess.com")),
    NYTGAMES("nytgames", "NYT Games", "https://www.nytimes.com/crosswords", "https://www.nytimes.com/crosswords", false,
        "https://myaccount.nytimes.com/auth/login?redirect_uri=https%3A%2F%2Fwww.nytimes.com%2Fcrosswords",
        List.of("https://www.nytimes.com", "https://myaccount.nytimes.com")),
    /** The official one in the browser, from the people who make the game. */
    GEOMETRY("geometry", "Geometry Dash", "https://geometrydash.com/game/index.html", "https://geometrydash.com/game/index.html", false,
        "https://geometrydash.com/",
        List.of("https://geometrydash.com"), Is.GAME, Is.WIDE, Is.OPEN),
    /** Plays in the browser for everybody whose account has that already. */
    ROBLOX("roblox", "Roblox", "https://www.roblox.com/charts", "https://www.roblox.com/home", true,
        "https://www.roblox.com/login",
        List.of("https://www.roblox.com", "https://play.roblox.com"), Is.COMPUTER, Is.PRIVATE, Is.GAME),
    AMAZON("amazon", "Amazon", "https://www.amazon.com/", "https://www.amazon.com/", false,
        "https://www.amazon.com/gp/sign-in.html",
        List.of("https://www.amazon.com")),
    DOORDASH("doordash", "DoorDash", "https://www.doordash.com/", "https://www.doordash.com/home", true,
        "https://www.doordash.com/consumer/login/",
        List.of("https://www.doordash.com", "https://identity.doordash.com"), Is.COMPUTER, Is.PRIVATE),
    /** Real rides, in the version that Uber makes for browsers on phones. */
    UBER("uber", "Uber", "https://m.uber.com/", "https://m.uber.com/", false,
        "https://m.uber.com/go/login-redirect/",
        List.of("https://m.uber.com", "https://www.uber.com", "https://auth.uber.com")),
    /** Not as a computer, whose page is too wide. Only after a check it has to be: {@link Tab#zoom}. */
    UBEREATS("ubereats", "Uber Eats", "https://www.ubereats.com/", "https://www.ubereats.com/feed", false,
        "https://www.ubereats.com/login-redirect/",
        List.of("https://www.ubereats.com", "https://auth.uber.com")),
    DUOLINGO("duolingo", "Duolingo", "https://www.duolingo.com/", "https://www.duolingo.com/learn", false,
        "https://www.duolingo.com/log-in",
        List.of("https://www.duolingo.com")),
    /** Asks for a library card by itself. */
    LIBBY("libby", "Libby", "https://libbyapp.com/", "https://libbyapp.com/", false,
        "https://libbyapp.com/",
        List.of("https://libbyapp.com"), Is.OPEN),
    /** The whole internet, with an address bar. */
    GOOGLE("google", "Google", "https://www.google.com/", "https://www.google.com/", false,
        "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fwww.google.com%2F",
        YOUTUBE.places);

    private static final String PLAY = "https://play.roblox.com/";

    /** What's different about some of them. */
    private enum Is {
        /** Always the version for computers, also for guests. */
        COMPUTER,
        /** There's nothing to do without an account. */
        PRIVATE,
        /** Has no accounts at all. */
        OPEN,
        /** Gets every key, down and up. */
        GAME,
        /** Too wide for a phone that's upright. */
        WIDE,
        /** Its songs go on while it's closed. */
        MUSIC,
        /** Somebody can write or call while it's closed. */
        TELLS
    }

    public final String id;
    public final String title;
    private final String guest, member;
    private final boolean computerWhenLinked;
    final String signIn;
    final List<String> places;
    private final List<Is> is;

    Site(String id, String title, String guest, String member, boolean computerWhenLinked, String signIn, List<String> places, Is... is) {
        this.id = id;
        this.title = title;
        this.guest = guest;
        this.member = member;
        this.computerWhenLinked = computerWhenLinked;
        this.signIn = signIn;
        this.places = places;
        this.is = List.of(is);
    }

    /** Whose account it uses: YouTube's is a Google account. */
    public Site account() {
        return this == GOOGLE || this == GEMINI || this == GMAIL || this == VOICE || this == YTMUSIC ? YOUTUBE : this;
    }

    /** Whether there's nothing to see without an account. */
    public boolean needsAccount() {
        return is.contains(Is.PRIVATE);
    }

    /** Whether there's an account to link at all. */
    public boolean hasAccounts() {
        return !is.contains(Is.OPEN);
    }

    /** Whether it's for songs, which go on while it's closed. */
    public boolean music() {
        return is.contains(Is.MUSIC);
    }

    /** Whether it tells about messages and keeps a call going while it's closed. */
    public boolean tells() {
        return is.contains(Is.TELLS);
    }

    /** Whether all keys are for the site while it's open, because it's something to play. */
    public boolean game() {
        return is.contains(Is.GAME);
    }

    /** Whether the phone lies on its side at this address, without any video. */
    boolean sideways(String url) {
        // Their stores and everything else they lead to are ordinary pages.
        if (this == GEOMETRY) return url.startsWith("https://geometrydash.com/game");
        // Where everything's played. Their pages are upright.
        if (this == ROBLOX) return url.startsWith(PLAY);
        return is.contains(Is.WIDE);
    }

    /** How much more of the site fits on the glass, by making everything that much smaller. */
    float zoom() {
        return this == CAPCUT ? 1.6F : 1;
    }

    /** Leaves room for the address bar. */
    int height() {
        return this == GOOGLE ? Web.HEIGHT - Web.BAR : Web.HEIGHT;
    }

    /** Whether to pretend to be a computer instead of a phone. */
    boolean computer(boolean linked) {
        return is.contains(Is.COMPUTER) || linked && computerWhenLinked;
    }

    String start(boolean linked) {
        return linked ? member : guest;
    }
}
