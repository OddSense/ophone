package com.studiobing.ophone;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * How good somebody is at PvP, by the lists of the people who test players. There are a few of them, and most players are only on one, so all of them are
 * asked at the same moment, and the first one that knows the account is the one that counts.
 */
final class Tiers {
    /** @param dashes whether it wants an account's number the way the game writes it */
    record Site(String title, String at, boolean dashes) {
    }

    /** @param tier from 1, the best, to 5 */
    record Rank(String mode, int tier, boolean high, boolean retired) {
        String title() {
            return (retired ? "R" : "") + (high ? "HT" : "LT") + tier;
        }

        private int worth() {
            return tier * 2 + (high ? 0 : 1);
        }
    }

    /** @param ranks the best one first */
    record Found(String site, List<Rank> ranks) {
    }

    static List<Site> sites = List.of(new Site("MCTiers", "https://mctiers.net/api/v2/profile/", true), new Site("SubTiers", "https://subtiers.net/api/v2/profile/", true), new Site("PvPTiers", "https://pvptiers.com/api/profile/", false));
    private static final Map<String, String> MODES = Map.ofEntries(Map.entry("uhc", "UHC"), Map.entry("smp", "SMP"), Map.entry("nethop", "NethPot"), Map.entry("neth_pot", "NethPot"), Map.entry("dia_smp", "Diamond SMP"),
        Map.entry("dia_crystal", "Diamond Vanilla"), Map.entry("og_vanilla", "OG Vanilla"), Map.entry("debuff", "DeBuff"));
    /** Asking twice within a few minutes brings the same. */
    private static final long KEEPS = 10 * 60_000;

    private record Kept(Found found, long when) {
    }

    private final Map<UUID, Kept> known = new HashMap<>();

    static String mode(String id) {
        return MODES.getOrDefault(id, Facts.Fact.words(id));
    }

    /** Whether it's an account that anybody else could know, and not one of a server without a real sign-in. */
    static boolean real(@Nullable UUID player) {
        return player != null && player.version() == 4;
    }

    /** What comes back about somebody who's on none of them. */
    static final Found NOWHERE = new Found("", List.of());

    /** Returns right away. The answer comes on another thread, and it's null if none of them could be asked. */
    void ask(UUID player, Consumer<@Nullable Found> then) {
        synchronized (known) {
            Kept kept = known.get(player);
            if (kept != null && System.currentTimeMillis() - kept.when < KEEPS) {
                then.accept(kept.found);
                return;
            }
        }
        HttpClient web = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NORMAL).build();
        AtomicInteger left = new AtomicInteger(sites.size()), answered = new AtomicInteger();
        AtomicBoolean done = new AtomicBoolean();
        for (Site site : sites) {
            HttpRequest ask = HttpRequest.newBuilder(URI.create(site.at + (site.dashes ? player.toString() : player.toString().replace("-", "")))).timeout(Duration.ofSeconds(8)).header("User-Agent", "MinecraftMod/1.0").build();
            web.sendAsync(ask, HttpResponse.BodyHandlers.ofString()).whenComplete((got, error) -> {
                Found found = null;
                if (got != null) {
                    if (got.statusCode() == 200 || got.statusCode() == 404) answered.incrementAndGet();
                    if (got.statusCode() == 200) found = read(site.title, got.body());
                } else OPhone.LOG.info("oPhone got nothing from {}: {}", site.title, error.getClass().getSimpleName());
                // The one that was found is said before it's counted, or the last one could be quicker with its nothing.
                if (found != null && done.compareAndSet(false, true)) tell(player, found, then);
                if (left.decrementAndGet() == 0 && done.compareAndSet(false, true)) tell(player, answered.get() > 0 ? NOWHERE : null, then);
            });
        }
    }

    private void tell(UUID player, @Nullable Found found, Consumer<@Nullable Found> then) {
        if (found != null) synchronized (known) {
            known.put(player, new Kept(found, System.currentTimeMillis()));
        }
        then.accept(found);
    }

    /** Null for an account without a single tier. */
    static @Nullable Found read(String site, String body) {
        try {
            JsonElement all = JsonParser.parseString(body);
            if (!(all instanceof JsonObject one) || !(one.get("rankings") instanceof JsonObject ranks)) return null;
            List<Rank> list = new ArrayList<>();
            for (var entry : ranks.entrySet()) {
                if (!(entry.getValue() instanceof JsonObject rank) || !rank.has("tier")) continue;
                int tier = rank.get("tier").getAsInt();
                if (tier < 1 || tier > 5 || entry.getKey().length() > 24) continue;
                list.add(new Rank(mode(entry.getKey()), tier, !rank.has("pos") || rank.get("pos").getAsInt() == 0, rank.has("retired") && rank.get("retired").getAsBoolean()));
            }
            list.sort(Comparator.comparingInt(Rank::worth).thenComparing(Rank::mode));
            return list.isEmpty() ? null : new Found(site, List.copyOf(list));
        } catch (JsonParseException | IllegalStateException | ClassCastException | NumberFormatException | UnsupportedOperationException e) {
            return null;
        }
    }
}
