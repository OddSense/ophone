package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Siri's new voice. It's made on this computer, one sentence at a time, and the next one is ready before it's needed. Until it's downloaded, where it can't run, or
 * when anything goes wrong, the computer's own voice says it, like it always did.
 */
final class Kore implements Siri.Voice, KoreLine.Hears {
    /** How many sentences are ahead of the one that's heard. More would be work for nothing if somebody has heard enough. */
    private static final int AHEAD = 2;
    /** A breath after a sentence and in the middle of one, on top of the bit of silence that's left at its end. */
    private static final int BREATH = 50, COMMA = 0;
    /** How long somebody waits for a word before the other voice takes over, and how long all of it stays in memory after the last one. */
    private static final int PATIENCE = 10_000, STAYS = 90_000;
    /** How often it may go wrong until the game's closed. */
    private static final int MISSES = 2;
    /** After a download didn't work. */
    private static final int AGAIN = 300_000;

    /** One sentence on its way. */
    private static final class Take {
        final int id;
        final Spoken.Piece piece;
        boolean asked;
        short @Nullable [] sound;

        Take(int id, Spoken.Piece piece) {
            this.id = id;
            this.piece = piece;
        }
    }

    private final Phone phone;
    /** The one it takes over from. */
    Siri.Voice other;
    private @Nullable KoreKit kit;
    private final Queue<Runnable> news = new ConcurrentLinkedQueue<>();
    /** Finding the sounds of words and talking to the program never holds up the game. */
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone Kore words");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private final Deque<Take> takes = new ArrayDeque<>();
    /** Only on the thread for the work. */
    private @Nullable KoreWords list;
    private @Nullable Pronounced words;
    private volatile @Nullable KoreLine line;
    private String said = "";
    private float loud;
    private int misses;
    /** Only on the thread for the work: how many sentences there were. */
    private int ids;
    /** Which answer it is, so nothing of an older one is said, and whether its sentences are still being looked at. */
    private volatile int round;
    private boolean thinks;
    /** Whether anything of the answer was heard yet. */
    private boolean heard;
    private @Nullable KoreSound playing;
    private boolean breath;
    /** Since when the next sentence is waited for, when it may start, when it was used the last time, when a download is tried again, and until when the other voice talks. */
    private long waits, next, used, again, until;

    Kore(Phone phone, Siri.Voice other) {
        this.phone = phone;
        this.other = other;
    }

    /** Not before it's needed, as there are no settings yet when the phone's made. */
    KoreKit kit() {
        if (kit == null) kit = new KoreKit(phone.settings.folder().resolve("voice").resolve("kore"));
        return kit;
    }

    private static long now() {
        return Util.getMeasuringTimeMs();
    }

    /** Whether it's the one who answers. */
    boolean speaks() {
        return phone.look().kore && kit().there() && misses < MISSES;
    }

    /** Whether somebody could still want it. */
    boolean offers() {
        return kit().computer != null && !kit().there() && !phone.look().kore && !phone.look().meetsKore;
    }

    // ---------------------------------------------------------------- talking

    /** Somebody's asking something, so it will be needed in a moment. */
    @Override
    public void wake() {
        // The first time takes longer than there is between two pictures.
        work.execute(() -> Spoken.plain("Kai is HT2."));
        if (!speaks()) return;
        used = now();
        work.execute(this::open);
    }

    @Override
    public void say(String text, float loud) {
        hush();
        said = text;
        this.loud = loud;
        if (!speaks()) {
            aside(Spoken.plain(text));
            return;
        }
        thinks = true;
        heard = false;
        waits = used = now();
        next = 0;
        int mine = round;
        work.execute(() -> {
            if (mine != round) return;
            List<Take> all = new ArrayList<>();
            try {
                for (Spoken.Piece piece : Spoken.pieces(text)) all.add(new Take(++ids, piece));
            } catch (RuntimeException e) {
                gone(e.toString());
                return;
            }
            List<Take> first = all.subList(0, Math.min(AHEAD, all.size()));
            for (Take take : first) take.asked = true;
            news.add(() -> {
                if (mine != round) return;
                thinks = false;
                takes.addAll(all);
                ask();
            });
            // The first ones right away, without waiting for the game.
            for (Take take : first) make(take);
        });
    }

    private void aside(String text) {
        until = now() + other.lasts(text);
        other.say(text, loud);
    }

    @Override
    public void hush() {
        if (now() < until) other.hush();
        until = 0;
        boolean was = thinks || !takes.isEmpty();
        round++;
        thinks = false;
        takes.clear();
        if (playing != null) end();
        if (!was) return;
        work.execute(() -> {
            try {
                if (line != null && line.open()) line.forget(ids + 1);
            } catch (IOException e) {
                OPhone.LOG.debug("Kore didn't hear that", e);
            }
        });
    }

    @Override
    public boolean talks() {
        return thinks || !takes.isEmpty() || playing != null || now() < until;
    }

    /** It knows by itself when it's done. */
    @Override
    public long lasts(String text) {
        return 0;
    }

    @Override
    public float level() {
        return playing != null ? playing.level(now()) : thinks || !takes.isEmpty() ? 0 : -1;
    }

    /** Asks for as many as are needed now. */
    private void ask() {
        int many = 0;
        for (Take take : takes) {
            if (many++ >= AHEAD) return;
            if (take.asked) continue;
            take.asked = true;
            int mine = round;
            work.execute(() -> {
                if (mine == round) make(take);
            });
        }
    }

    /** Only on the thread for the work. */
    private void make(Take take) {
        if (!open()) return;
        try {
            line.say(take.id, KoreWords.numbers(words.of(take.piece.text())), (float) (1 / KoreSound.HIGHER));
        } catch (IOException | RuntimeException e) {
            gone(e.toString());
        }
    }

    /** Only on the thread for the work. */
    private boolean open() {
        KoreLine now = line;
        if (now != null && now.open()) return true;
        try {
            if (words == null) {
                KoreWords all = new KoreWords(kit().folder().resolve(KoreKit.WORDS));
                words = new Pronounced(all::find);
            }
            line = new KoreLine(kit().folder(), this);
            return true;
        } catch (IOException | RuntimeException e) {
            gone(e.toString());
            return false;
        }
    }

    @Override
    public void ready() {
    }

    @Override
    public void sound(int id, float[] made) {
        short[] sound = KoreSound.shape(made);
        news.add(() -> {
            for (Take take : takes) if (take.id == id) take.sound = sound;
        });
    }

    @Override
    public void gone(String why) {
        int mine = round;
        news.add(() -> {
            // Only once for everything that went wrong with one answer.
            if (mine == round) broke(why);
        });
    }

    /** The other voice says what's left. */
    private void broke(String why) {
        misses++;
        OPhone.LOG.warn("Siri's new voice stopped ({}), so the computer's own one takes over{}", why, misses < MISSES ? " for now" : "");
        close();
        kit().check();
        round++;
        if (takes.isEmpty() && !thinks) return;
        thinks = false;
        StringBuilder left = new StringBuilder();
        for (Take take : takes) left.append(left.isEmpty() ? "" : " ").append(take.piece.text());
        takes.clear();
        if (playing != null) end();
        aside(heard ? left.toString() : Spoken.plain(said));
    }

    private void close() {
        work.execute(() -> {
            KoreLine now = line;
            line = null;
            words = null;
            if (now != null) now.close();
        });
    }

    void tick() {
        for (Runnable one; (one = news.poll()) != null; ) one.run();
        kit().tick();
        long now = now();
        load(now);
        if (playing != null) {
            // It may never be heard, like without anything to hear it with.
            if (playing.since != 0 ? now >= playing.since + playing.lasts() : now >= waits + playing.lasts() + 2000) {
                end();
                next = now + (breath ? BREATH : COMMA);
                waits = now;
            }
            used = now;
        }
        Take first = takes.peek();
        if (thinks && now > waits + PATIENCE) broke("it took too long");
        if (playing == null && first != null) {
            used = now;
            if (first.sound != null) {
                if (now >= next) {
                    takes.poll();
                    play(first, now);
                    ask();
                }
            } else if (now > waits + PATIENCE) broke("it took too long");
        }
        if (line != null && now > used + STAYS) close();
    }

    private void play(Take take, long now) {
        waits = now;
        breath = take.piece.pause();
        heard = true;
        if (take.sound.length == 0) return;
        playing = new KoreSound(take.sound, () -> phone.settings.muted() ? 0 : phone.settings.loudness());
        phone.music.speaker.play(playing);
    }

    private void end() {
        playing.done = true;
        phone.music.speaker.stop(playing);
        playing = null;
    }

    // ---------------------------------------------------------------- getting it

    /** Whoever has chosen it gets it, also after the game was closed in the middle of the download. */
    private void load(long now) {
        if (!phone.look().kore) {
            if (kit().part() >= 0) kit().stop();
            return;
        }
        if (kit().there() || kit().part() >= 0 || !phone.online()) return;
        if (kit().failed()) {
            if (again == 0) again = now + AGAIN;
            if (now < again) return;
        }
        again = 0;
        kit().start();
    }

    /** From the settings, or from the question whether somebody wants it. */
    void choose(boolean kore) {
        Look look = phone.look();
        // Another touch on it tries again.
        again = 1;
        misses = 0;
        look.meetsKore = true;
        if (look.kore != kore) hush();
        look.kore = kore;
        phone.settings.changed();
    }

    private void hello(boolean kore) {
        choose(kore);
        // Nobody should be surprised by it with the sound off.
        if (phone.settings.muted() || kore && !kit().there()) return;
        hush();
        say(Canvas.say("siri.who"), phone.settings.loudness());
    }

    /** In the settings, below whether Siri speaks at all. */
    void settings(Rows r) {
        if (kit().computer == null) return;
        boolean kore = phone.look().kore, loads = kore && !kit().there();
        float part = kit().part();
        r.head(Canvas.say("kore.voice"));
        float top = r.y;
        r.card(loads || kit().any() && !kore || kit().there() ? 3 : 2).check(Canvas.say("kore.kore"), kore && kit().there(), () -> hello(true));
        if (!kit().there()) {
            Canvas c = r.c;
            float right = Rows.RIGHT - 3.6F, line = top + (Rows.ROW - 2.8F) / 2;
            if (part >= 0) {
                c.ring(right - 2.4F, top + Rows.ROW / 2, 2.2F, 0.7F, part, Canvas.BLUE);
                c.right((int) (part * 100) + "%", right - 6.4F, line, 0.4F, Canvas.SOFT);
            } else c.right(loads && kit().failed() ? Canvas.say("retry") : Canvas.say("kore.size", kit().megabytes()), right, line, 0.4F, loads && kit().failed() ? Canvas.BLUE : Canvas.SOFT);
        }
        r.check(Canvas.say("kore.computer"), !kore || !kit().there(), () -> hello(false));
        if (loads && !kit().failed()) r.act(Canvas.say("kore.stop"), Canvas.RED, () -> choose(false));
        else if (kit().any()) r.act(Canvas.say("kore.delete"), Canvas.RED, this::delete);
        r.end();
    }

    private void delete() {
        choose(false);
        close();
        work.execute(kit()::delete);
    }
}
