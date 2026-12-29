package com.studiobing.ophone;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides which parts of what the microphone hears are worth understanding. While it waits for its name, that's only the first moment after every pause, as
 * nobody says "Siri" in the middle of a sentence to somebody else. Once it has heard it, or the button was pressed, it follows along until the question is
 * over.
 */
final class Listener {
    /** A fiftieth of a second. */
    static final int FRAME = Ears.RATE / 50;
    /** In frames: when it looks for the name the first and the second time, how long a pause it takes for that, and what counts as a new sentence. */
    private static final int FIRST = 55, SECOND = 105, BREATH = 10, PAUSE = 22;
    /** How long it stays quiet after a question, after half of one, and how long it waits for one to begin. */
    private static final int OVER = 42, HALF = 90, NOTHING = 6 * 50;
    private static final int BEFORE = 15, LONGEST = 15 * 50, STEP = 45;

    /** What it hears its name as, with a hello in front of it and without. */
    private static final Pattern CALLED = Pattern.compile("\\b(?:hey|hay|hey,? hey|hi|ok|okay)[\\s,.!-]*(?:siri|siris|siree|sirie|suri|serie|series|seri|sirius|syria|cyrie|siry|sirree|cirie|ciri)\\b|\\b(?:heysiri|hasiri|haysiri)\\b"
        + "|^\\W*(?:(?:a|eh|he|the|k|kay)\\W+)?(?:siri|siree|sirie|suri|siry|ciri)\\b", Pattern.CASE_INSENSITIVE);
    /** Nothing ends with one of these. */
    private static final Pattern OPEN = Pattern.compile("(?:^|\\s)(?:a|an|the|to|of|is|are|was|and|or|in|on|at|for|with|what|what's|who|who's|how|when|where|why|my|your|open|play|call|text|set|turn|tell|um|uh)\\W*$", Pattern.CASE_INSENSITIVE);

    /** Sound that somebody else has to understand, away from the microphone's thread. The answer goes to {@link #heard}. */
    record Look(float[] sound, int sentence, long spoke) {
    }

    interface Owner {
        void understand(Look look);

        /** Somebody said its name. */
        void called();

        /** The words so far. */
        void follows(String words);

        /** The whole question, or nothing if there was none. */
        void asked(String question);
    }

    private final Owner owner;
    private final List<float[]> frames = new ArrayList<>();
    private double quiet = -55, top = -90;
    private int loud, still, last, sentence, looks, spoken;
    private boolean talking, open, waiting, all;
    private long now, spoke, looked, opened;
    private String words = "";
    private float level;

    Listener(Owner owner) {
        this.owner = owner;
    }

    /** How loud it is right now, from 0 to 1. */
    synchronized float level() {
        return level;
    }

    /** From the start, as if nothing had been said. */
    synchronized void reset() {
        frames.clear();
        loud = still = last = looks = spoken = 0;
        top = -90;
        talking = open = waiting = all = false;
        words = "";
        sentence++;
    }

    /** Whatever comes now is a question, without its name in front. */
    synchronized void ask() {
        reset();
        open = true;
        opened = now;
    }

    /** What the name's behind, or null without it. */
    static String after(String text) {
        Matcher found = CALLED.matcher(text);
        return found.find() ? tidy(text.substring(found.end())) : null;
    }

    static String tidy(String text) {
        return text.replaceAll("^[\\s,.!?-]+|[\\s,.-]+$", "");
    }

    synchronized void heard(Look look, String text) {
        waiting = false;
        if (look.sentence != sentence) return;
        String after = after(text);
        if (!open) {
            if (after == null) return;
            open = true;
            opened = now;
            words = after;
            all = look.spoke == spoke;
            owner.called();
            owner.follows(words);
            return;
        }
        words = after != null ? after : tidy(text);
        // Whether something was said since.
        all = look.spoke == spoke;
        owner.follows(words);
    }

    synchronized void add(float[] frame) {
        now++;
        double sum = 1e-12;
        for (float f : frame) sum += f * f;
        double loudness = 10 * Math.log10(sum / frame.length);
        // The room: it follows quiet moments right away and noise slowly.
        quiet = Math.max(-75, loudness < quiet ? quiet * 0.9 + loudness * 0.1 : Math.min(-30, quiet + 0.03));
        // Somebody at the microphone is much louder than the game that comes out of the speakers behind them.
        boolean voice = loudness > Math.max(quiet + 9, Math.max(-58, top - 24));
        level += ((voice ? (float) Math.clamp((loudness - quiet) / 40, 0, 1) : 0) - level) * 0.35F;
        frames.add(frame);
        if (!talking) {
            loud = voice ? loud + 1 : Math.max(0, loud - 1);
            if (loud >= 4) {
                talking = true;
                still = spoken = looks = 0;
                last = 31;
                top = loudness;
                spoke = now;
                looked = 0;
            } else {
                if (frames.size() > BEFORE) frames.removeFirst();
                if (open && now - opened > NOTHING) end("");
            }
            return;
        }
        spoken++;
        top = Math.max(top - 0.1, loudness);
        // One loud moment is a key or the mouse. Only a few of them together are a word.
        last = last << 1 & 31 | (voice ? 1 : 0);
        if (voice && Integer.bitCount(last) >= 3) {
            still = 0;
            spoke = now;
            all = false;
        } else still++;
        if (open) question();
        else name();
    }

    private void name() {
        if (waiting) return;
        boolean pause = still >= BREATH;
        if (looks == 0 && (spoken >= FIRST || pause) || looks == 1 && spoke > looked && (spoken >= SECOND || pause)) {
            looks++;
            look();
            return;
        }
        // Everything after that is none of its business, until the next sentence.
        if (still >= PAUSE) reset();
        else if (looks == 2) while (frames.size() > BEFORE) frames.removeFirst();
    }

    private void question() {
        // Nobody needs to hear a long silence.
        if (still > 2 * BREATH) frames.remove(frames.size() - BEFORE);
        if (!waiting && all) {
            if (!words.isEmpty() && still >= (OPEN.matcher(words).find() ? HALF : OVER)) {
                end(words);
                return;
            }
            if (words.isEmpty() && still >= NOTHING) {
                end("");
                return;
            }
        }
        if (frames.size() >= LONGEST && !waiting) {
            end(words);
            return;
        }
        if (!waiting && (still >= BREATH ? spoke > looked : now - looked >= STEP)) look();
    }

    private void look() {
        waiting = true;
        looked = now;
        owner.understand(new Look(join(), sentence, spoke));
    }

    private void end(String question) {
        reset();
        owner.asked(question);
    }

    private float[] join() {
        float[] out = new float[frames.size() * FRAME];
        for (int i = 0; i < frames.size(); i++) System.arraycopy(frames.get(i), 0, out, i * FRAME, FRAME);
        return out;
    }
}
