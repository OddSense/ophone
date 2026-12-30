package com.studiobing.ophone.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import org.jspecify.annotations.Nullable;

/**
 * A finished version that's on GitHub.
 *
 * @param file   what its jar is called
 * @param sha256 what GitHub says is in that file
 * @param notes  what's new, if anybody wrote that down
 */
public record Release(String version, String file, String url, long size, String sha256, String notes) {
    /** Nobody makes a phone that large, and it has to fit into the memory of whoever checks it. */
    private static final long LARGEST = 300_000_000;

    /**
     * @param said what GitHub answers
     * @param from where all the files have to be, so nothing from anywhere else is ever installed
     * @param game the version of Minecraft, for a release that has a jar for each
     * @return null if there's nothing in it for this game
     */
    static @Nullable Release read(JsonObject said, String from, String game) {
        if (is(said, "draft") || is(said, "prerelease") || !said.has("assets")) return null;
        String version = text(said, "tag_name").replaceFirst("^v", "");
        if (!version.matches("[0-9A-Za-z.+-]{1,40}")) return null;
        Release plain = null;
        for (JsonElement one : said.getAsJsonArray("assets")) {
            JsonObject asset = one.getAsJsonObject();
            String name = text(asset, "name"), url = text(asset, "browser_download_url"), sum = text(asset, "digest");
            boolean own = name.equals("ophone-" + version + "+" + game + ".jar");
            if (!own && !name.equals("ophone-" + version + ".jar")) continue;
            long size = asset.has("size") ? asset.get("size").getAsLong() : 0;
            if (!url.startsWith(from) || !sum.matches("sha256:[0-9a-f]{64}") || size <= 0 || size > LARGEST) continue;
            Release found = new Release(version, name, url, size, sum.substring(7), text(said, "body").strip());
            if (own) return found;
            plain = found;
        }
        return plain;
    }

    static boolean newer(String version, String than) {
        try {
            return Version.parse(version).compareTo(Version.parse(than)) > 0;
        } catch (VersionParsingException e) {
            return false;
        }
    }

    private static boolean is(JsonObject from, String name) {
        return from.has(name) && !from.get(name).isJsonNull() && from.get(name).getAsBoolean();
    }

    private static String text(JsonObject from, String name) {
        return from.has(name) && !from.get(name).isJsonNull() ? from.get(name).getAsString() : "";
    }
}
