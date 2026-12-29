package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Everything the player should know about, newest first. Only used on the game's own thread. */
final class Notices {
    /** @param key the same for everything about the same thing, like one conversation */
    record Notice(App app, String key, String title, String text, long time, Runnable open) {
    }

    private static final int SHOWN = 5000, MOST = 40, SLIDE = 180;
    private final Settings settings;
    private final List<Notice> all = new ArrayList<>();
    private @Nullable Notice banner;
    private long bannerSince;
    /** How far above its place it is when it's gone, and how far the finger has pushed it there. */
    static final float AWAY = 34;
    float pushed;

    Notices(Settings settings) {
        this.settings = settings;
    }

    void post(App app, String key, String title, String text, Runnable open) {
        Notice notice = new Notice(app, key, title, text, System.currentTimeMillis(), open);
        all.addFirst(notice);
        while (all.size() > MOST) all.removeLast();
        if (settings.quiet()) return;
        banner = notice;
        bannerSince = Util.getMeasuringTimeMs();
        pushed = 0;
        sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.6F, 0.5F);
        sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 0.5F, 0.35F);
    }

    /** What a call sounds like, by its number in the settings. */
    static void ring(int which) {
        switch (which) {
            case 1 -> {
                sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.2F, 0.7F);
                sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.8F, 0.6F);
            }
            case 2 -> {
                sound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 1, 0.8F);
                sound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 1.5F, 0.7F);
            }
            case 3 -> {
                sound(SoundEvents.BLOCK_NOTE_BLOCK_FLUTE.value(), 1.33F, 0.8F);
                sound(SoundEvents.BLOCK_NOTE_BLOCK_XYLOPHONE.value(), 1, 0.5F);
            }
            case 4 -> {
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 1, 0.5F);
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 1.5F, 0.4F);
            }
            default -> {
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.2F, 0.7F);
                sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.5F, 0.6F);
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 0.5F, 0.35F);
            }
        }
    }

    static void sound(SoundEvent sound, float pitch, float loud) {
        var sounds = MinecraftClient.getInstance().getSoundManager();
        if (sounds != null) sounds.play(PositionedSoundInstance.ui(sound, pitch, loud));
    }

    List<Notice> all() {
        return all;
    }

    /** The one that has just come in. */
    @Nullable Notice banner() {
        if (banner != null && Util.getMeasuringTimeMs() - bannerSince > SHOWN) banner = null;
        return banner;
    }

    /** How far it has slid in, from 0 to 1. */
    float bannerPart() {
        long since = Util.getMeasuringTimeMs() - bannerSince;
        return Math.clamp(Math.min(since, SHOWN - since) / (float) SLIDE, 0, 1);
    }

    /** Goes on from where the finger has left it. */
    void let(boolean away) {
        if (away) bannerSince = Util.getMeasuringTimeMs() - SHOWN + Math.round(SLIDE * Math.max(0, 1 - pushed / AWAY));
        pushed = 0;
    }

    void hide() {
        banner = null;
    }

    void open(Notice notice) {
        remove(notice.app, notice.key);
        notice.open.run();
    }

    void remove(Notice notice) {
        all.remove(notice);
        if (banner == notice) banner = null;
    }

    void remove(App app, String key) {
        all.removeIf(notice -> notice.app == app && notice.key.equals(key));
        if (banner != null && banner.app == app && banner.key.equals(key)) banner = null;
    }

    void remove(App app) {
        all.removeIf(notice -> notice.app == app);
        if (banner != null && banner.app == app) banner = null;
    }

    void clear() {
        all.clear();
        banner = null;
    }

    int count(App app) {
        int count = 0;
        for (Notice notice : all) if (notice.app == app) count++;
        return count;
    }
}
