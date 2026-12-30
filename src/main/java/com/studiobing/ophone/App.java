package com.studiobing.ophone;

import com.google.gson.annotations.SerializedName;
import com.studiobing.ophone.web.Site;
import org.jspecify.annotations.Nullable;

enum App {
    MAPS("maps", Group.UTILITIES), PHOTOS("photos", Group.CREATIVITY), WEATHER("weather", Group.UTILITIES), YOUTUBE(Site.YOUTUBE, Group.ENTERTAINMENT), TIKTOK(Site.TIKTOK, Group.ENTERTAINMENT),
    INSTAGRAM(Site.INSTAGRAM, Group.SOCIAL), DISCORD(Site.DISCORD, Group.SOCIAL), CHATGPT(Site.CHATGPT, Group.PRODUCTIVITY), CLAUDE(Site.CLAUDE, Group.PRODUCTIVITY),
    MUSIC("music", Group.ENTERTAINMENT), NOTES("notes", Group.PRODUCTIVITY), CALCULATOR("calculator", Group.UTILITIES), SETTINGS("settings", Group.UTILITIES), STORE("store", Group.UTILITIES),
    CALLS("calls", Group.SOCIAL), GOOGLE(Site.GOOGLE, Group.PRODUCTIVITY), MESSAGES("messages", Group.SOCIAL), CAMERA("camera", Group.CREATIVITY),
    CALENDAR("calendar", Group.PRODUCTIVITY), CLOCK("clock", Group.UTILITIES), COMPASS("compass", Group.UTILITIES), MEMOS("memos", Group.PRODUCTIVITY), CONTACTS("contacts", Group.SOCIAL),
    FITNESS("fitness", Group.HEALTH), CLIPS("clips", Group.CREATIVITY),
    /** Home screens from before know it by its first name. */
    @SerializedName(value = "CUBIT", alternate = "ENDER") CUBIT("cubit", Group.SOCIAL),
    GEMINI(Site.GEMINI, Group.PRODUCTIVITY), GMAIL(Site.GMAIL, Group.PRODUCTIVITY), SNAPCHAT(Site.SNAPCHAT, Group.SOCIAL), TWITCH(Site.TWITCH, Group.ENTERTAINMENT), SPOTIFY(Site.SPOTIFY, Group.ENTERTAINMENT), YTMUSIC(Site.YTMUSIC, Group.ENTERTAINMENT), CAPCUT(Site.CAPCUT, Group.CREATIVITY),
    NETFLIX(Site.NETFLIX, Group.STREAMING), PRIME(Site.PRIME, Group.STREAMING), DISNEY(Site.DISNEY, Group.STREAMING), HULU(Site.HULU, Group.STREAMING), MAX(Site.MAX, Group.STREAMING),
    PEACOCK(Site.PEACOCK, Group.STREAMING), PARAMOUNT(Site.PARAMOUNT, Group.STREAMING), APPLETV(Site.APPLETV, Group.STREAMING), CRUNCHYROLL(Site.CRUNCHYROLL, Group.STREAMING),
    TUBI(Site.TUBI, Group.STREAMING), PLUTO(Site.PLUTO, Group.STREAMING),
    CHESS(Site.CHESS, Group.GAMES), NYTGAMES(Site.NYTGAMES, Group.GAMES), GEOMETRY(Site.GEOMETRY, Group.GAMES), ROBLOX(Site.ROBLOX, Group.GAMES), BLOCKS("blocks", Group.GAMES),
    AMAZON(Site.AMAZON, Group.SHOPPING), DOORDASH(Site.DOORDASH, Group.SHOPPING), UBER(Site.UBER, Group.SHOPPING), UBEREATS(Site.UBEREATS, Group.SHOPPING), DUOLINGO(Site.DUOLINGO, Group.EDUCATION), LIBBY(Site.LIBBY, Group.EDUCATION);

    /** The boxes of the App Library and the App Store, which are also names for folders. */
    enum Group {
        SOCIAL, ENTERTAINMENT, STREAMING, GAMES, CREATIVITY, PRODUCTIVITY, SHOPPING, EDUCATION, HEALTH, UTILITIES;

        String title() {
            return Canvas.say("group." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    final String id;
    final @Nullable Site site;
    final Group group;

    App(String id, Group group) {
        this.id = id;
        this.group = group;
        site = null;
    }

    App(Site site, Group group) {
        id = site.id;
        this.group = group;
        this.site = site;
    }

    /** Not there until somebody gets it from the App Store. */
    boolean extra() {
        return site != null && this != GOOGLE || this == BLOCKS;
    }

    String title() {
        return Canvas.say("app." + id);
    }

    static App of(Site site) {
        for (App app : values()) if (app.site == site) return app;
        throw new IllegalArgumentException(site.id);
    }
}
