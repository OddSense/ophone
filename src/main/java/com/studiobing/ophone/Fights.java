package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

/**
 * Raids, the wither and the dragon, by the bars at the top of the screen. The number of a wave isn't on any of them, so it's counted: before each one, the
 * bar fills up again.
 */
final class Fights {
    private static final String RAID = "event.minecraft.raid";
    private static final int GONE = 40, NEAR = 5;

    /** One that goes on, from the first time its bar was there. */
    private static final class Fight {
        final long since = System.currentTimeMillis();
        /** 0 for a raid that was already going on, as nobody knows how far. */
        int wave;
        float before = -1, part;
        boolean fills, over;
        /** For how long its bar hasn't been there. */
        int gone;
        String name = "";

        String lasted() {
            return Clock.length(System.currentTimeMillis() - since);
        }
    }

    private final Goings goings;
    private @Nullable Fight raid, boss;
    /** Where the bars are. */
    Supplier<Collection<? extends BossBar>> bars = () -> {
        var hud = MinecraftClient.getInstance().inGameHud;
        return hud == null ? List.of() : ((com.studiobing.ophone.mixin.BossBarHudAccessor) hud.getBossBarHud()).ophone$bars().values();
    };

    Fights(Goings goings) {
        this.goings = goings;
    }

    void leave() {
        raid = boss = null;
    }

    private static @Nullable String key(Text text) {
        return text.getContent() instanceof TranslatableTextContent said ? said.getKey() : null;
    }

    void tick(MinecraftClient client) {
        BossBar raids = null, bosses = null;
        for (BossBar bar : bars.get()) {
            String key = key(bar.getName());
            if (key != null && key.startsWith(RAID)) raids = bar;
            else if (bosses == null && (bar.shouldDarkenSky() || bar.hasDragonMusic() || "entity.minecraft.wither".equals(key) || "entity.minecraft.ender_dragon".equals(key))) bosses = bar;
        }
        raid(raids);
        boss(client, bosses);
    }

    // ---------------------------------------------------------------- raids

    /** The game tells how many are left once there are only a few. */
    private static int left(Text name) {
        for (Text part : name.getSiblings()) if ((RAID + ".raiders_remaining").equals(key(part)) && part.getContent() instanceof TranslatableTextContent said && said.getArgs().length > 0)
            return said.getArgs()[0] instanceof Number number ? number.intValue() : -1;
        return -1;
    }

    private void raid(@Nullable BossBar bar) {
        Going live = goings.of(Goings.Kind.RAID);
        if (bar == null) {
            live.rows = List.of();
            // Whoever walks away for a moment is still in the same raid.
            if (raid != null && ++raid.gone > GONE * 20) raid = null;
            return;
        }
        String key = key(bar.getName());
        boolean won = (RAID + ".victory.full").equals(key), lost = (RAID + ".defeat.full").equals(key);
        if (won || lost) {
            live.rows = List.of();
            if (raid != null && !raid.over) goings.post(Goings.Kind.RAID, "raid", Canvas.say(won ? "goings.raid_won" : "goings.raid_lost"),
                raid.wave == 0 ? raid.lasted() : Canvas.say(raid.wave == 1 ? "goings.wave_in" : "goings.waves_in", raid.wave, raid.lasted()), null);
            if (raid != null) raid.over = true;
            return;
        }
        if (raid == null || raid.over) raid = new Fight();
        raid.gone = 0;
        float now = bar.getPercent();
        // It fills up from nothing before a wave, and is full once that's there.
        int left = left(bar.getName());
        if (raid.before < 0 ? now < 0.1F : !raid.fills && left <= 0 && now > raid.before + 0.001F && raid.before < 0.1F) {
            raid.fills = true;
            if (raid.wave > 0 || raid.before < 0) raid.wave++;
        }
        if (raid.fills && (now >= 0.99F || now < raid.before - 0.001F)) raid.fills = false;
        raid.before = now;
        Goings.Kind kind = Goings.Kind.RAID;
        String title = raid.wave == 0 ? kind.title() : Canvas.say("goings.wave", raid.wave);
        String text = raid.fills ? Canvas.say("goings.wave_comes") : left > 0 ? Canvas.say(left == 1 ? "goings.raider" : "goings.raiders", left) : Canvas.say("goings.raiders_health");
        live.rows = List.of(new Going.Row(kind.mark, kind.color, title, text, raid.fills ? "" : Math.round(now * 100) + "%", now));
    }

    // ---------------------------------------------------------------- bosses

    private void boss(MinecraftClient client, @Nullable BossBar bar) {
        Going live = goings.of(Goings.Kind.BOSS);
        if (bar == null) {
            live.rows = List.of();
            if (boss == null || ++boss.gone < NEAR) return;
            // One that's far away also has no bar, so only one with nothing left has lost.
            if (boss.over || boss.part <= 0.02F) goings.post(Goings.Kind.BOSS, "boss", Canvas.say("goings.defeated", boss.name), Canvas.say("goings.in", boss.lasted()), null);
            boss = null;
            return;
        }
        String name = bar.getName().getString();
        if (boss == null || !boss.name.equals(name)) {
            boss = new Fight();
            boss.name = name;
            // It fills up while a wither comes to life.
            boss.fills = bar.getPercent() < 0.5F && !bar.hasDragonMusic();
        }
        boss.gone = 0;
        boss.part = bar.getPercent();
        Goings.Kind kind = Goings.Kind.BOSS;
        boss.fills &= boss.part < 0.99F && boss.part >= boss.before;
        String text = boss.fills ? Canvas.say("goings.awakes") : bar.hasDragonMusic() || boss.part > 0.5F ? "" : Canvas.say("goings.armored");
        for (Entity one : client.world.getEntities()) {
            if (one instanceof EndCrystalEntity && bar.hasDragonMusic()) text = Canvas.say("goings.crystals");
            // Its bar goes with it, and still has whatever was left before the last hit.
            if (one instanceof WitherEntity wither && wither.isDead()) boss.over = true;
        }
        boss.before = boss.part;
        live.rows = List.of(new Going.Row(kind.mark, kind.color, name, text, Math.round(boss.part * 100) + "%", boss.part));
    }
}
