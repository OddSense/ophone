package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * What whoever calls gets when nobody picks up: a few words from the other phone, a beep, and time to say something, which then goes to the other
 * phone's {@link Voicemail}. That phone may be turned off. So nothing here waits for it any longer than a moment, and without an answer it's the same
 * words that everybody starts with.
 */
final class Beep {
    enum State {
        NONE,
        /** Whether the microphone may be used, and what the other phone has to say first. */
        ASKS, WAITS,
        GREETS, BEEPS, RECORDS,
        /** It says what has become of it. */
        OVER
    }

    /** What somebody has recorded for whoever calls them. */
    private record Heard(String id, Media.Shot shot) {
    }

    /** How many ticks an answer may take, somebody's own greeting, the usual one to be read, the tone, and the last words. */
    private static final int ANSWERS = 45, COMES = 8 * 20, READS = 56, SOUNDS = 14, BYE = 34;
    private final Phone phone;
    private State state = State.NONE;
    private String name = "", reason = "";
    private int ticks;
    /** The number of the greeting that's on its way here, and the one that's played. */
    private @Nullable String comes;
    private Media.@Nullable Shot plays;
    /** The ones that are here already, by who they're from, so nobody has to send theirs twice. */
    private final Map<String, Heard> known = new HashMap<>();

    Beep(Phone phone) {
        this.phone = phone;
    }

    boolean on() {
        return state != State.NONE;
    }

    State state() {
        return state;
    }

    /** Whoever has been called. */
    String name() {
        return name;
    }

    /** What has become of it, as a key. */
    String reason() {
        return reason;
    }

    /** Whether their own words are played, and not the usual ones shown. */
    boolean own() {
        return plays != null;
    }

    private void go(State to) {
        state = to;
        ticks = 0;
    }

    private void over(String why) {
        reason = why;
        go(State.OVER);
    }

    /** Nobody has picked up. Groups have no voicemail, and neither has anybody whose phone nothing like that could get to. */
    void begin(String who) {
        if (on() || Groups.is(who) || phone.chats.speaks(who) == null || phone.voices.recorder.on()) return;
        name = who;
        comes = null;
        plays = null;
        go(State.ASKS);
        phone.speaks(App.CALLS, () -> {
            if (state != State.ASKS) return;
            go(State.WAITS);
            phone.voicemail.ask(name);
        }, () -> go(State.NONE));
    }

    /** What the other phone says about its voicemail: that there's none, the usual words, or that its own ones come with that number. */
    void hear(String from, String text) {
        if (state != State.WAITS || !from.equals(name) || comes != null) return;
        if (text.equals("off")) over("no_voicemail");
        else if (text.equals("default")) go(State.GREETS);
        else if (text.matches("own [0-9a-f]{32}")) {
            comes = text.substring(4);
            ticks = 0;
            Heard before = known.get(name);
            if (before != null && before.id.equals(comes)) greet(before.shot);
        }
    }

    /** Whether it waits for that one, and nobody else gets to play something here. */
    boolean wants(String from, String id) {
        return state == State.WAITS && from.equals(name) && id.equals(comes);
    }

    /** It's here. */
    void greets(String from, String id, Media.Shot shot) {
        if (!wants(from, id)) return;
        known.put(from, new Heard(id, shot));
        greet(shot);
    }

    private void greet(Media.Shot shot) {
        plays = shot;
        go(State.GREETS);
        phone.voices.play(phone.voicemail.media.file(shot.file), this::beep);
    }

    private void beep() {
        if (state != State.GREETS) return;
        go(State.BEEPS);
        phone.voices.unload();
        phone.tones.beep();
    }

    /** The key with that sign on it: straight to the beep, and then the end of the message. */
    void hash() {
        if (state == State.WAITS || state == State.GREETS) {
            go(State.GREETS);
            beep();
        } else if (state == State.RECORDS) phone.voices.stop();
    }

    /** Whatever was said until now is still sent, as with any telephone. */
    void hangUp() {
        if (state == State.RECORDS) phone.voices.stop();
        else {
            if (state == State.GREETS) phone.voices.unload();
            go(State.NONE);
        }
    }

    private void said(Voices.@Nullable Take take) {
        if (state != State.RECORDS) return;
        if (take == null || !take.says()) {
            if (take != null) phone.voices.delete(take.file());
            over(phone.voices.deaf() ? "no_microphone" : "no_message");
            return;
        }
        phone.voicemail.send(name, take);
        over("message_sent");
    }

    /** Twenty times a second. */
    void tick(boolean there) {
        if (!on()) return;
        ticks++;
        // Somebody calls, or there's no world to be in.
        if (!there || phone.calls.busy()) {
            hangUp();
            go(State.NONE);
            return;
        }
        switch (state) {
            case ASKS -> {
                // Closed without an answer.
                if (phone.question() == null) go(State.NONE);
            }
            case WAITS -> {
                if (ticks > (comes == null ? ANSWERS : COMES)) go(State.GREETS);
            }
            case GREETS -> {
                if (plays == null ? ticks > READS : ticks > (Packed.GREETING + 5) * 20 || ticks > 40 && !phone.voices.player.playing()) beep();
            }
            case BEEPS -> {
                if (ticks <= SOUNDS) return;
                go(State.RECORDS);
                phone.voices.record(Packed.MAIL, this::said);
                if (!phone.voices.recorder.on()) over("no_message");
            }
            case RECORDS -> {
                // Something else has stopped it, and nobody has said so.
                if (!phone.voices.recorder.on()) over("no_message");
            }
            case OVER -> {
                if (ticks > BYE) go(State.NONE);
            }
            default -> {
            }
        }
    }

    /** Red in the island as long as it records and somebody looks at something else. */
    static final class Live implements Island.Live {
        private final Phone phone;

        Live(Phone phone) {
            this.phone = phone;
        }

        @Override
        public boolean on() {
            return phone.beep.on() && phone.beep.state != State.ASKS;
        }

        @Override
        public App app() {
            return App.CALLS;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            if (phone.beep.state == State.RECORDS) MemoLive.wave(c, phone.voices.recorder, x, y, size);
            else c.mark(Canvas.Mark.VOICEMAIL, x, y, size, 0xFF30D158);
        }

        private String time() {
            return phone.beep.state == State.RECORDS ? CallsPage.length((int) phone.voices.seconds()) : "...";
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            c.boldRight(time(), right, y + 0.85F, 0.36F, phone.beep.state == State.RECORDS ? MemoLive.RED : 0xFF30D158);
        }

        @Override
        public float room(Canvas c) {
            return c.boldWidth(time()) * 0.36F;
        }

        @Override
        public float high() {
            return 20;
        }

        @Override
        public void large(Canvas c, float x, float y, float wide, float high) {
            float middle = y + high / 2 + 1.5F;
            Contacts.face(c, phone.beep.name, x + 4, middle - 5, 10);
            c.bold(c.boldFit(Contacts.name(phone.beep.name), 0.46F, wide - 32), x + 16.5F, middle - 4, 0.46F, Canvas.WHITE);
            boolean records = phone.beep.state == State.RECORDS;
            c.text(records ? time() : Canvas.say("voicemail"), x + 16.5F, middle + 1.4F, 0.36F, records ? MemoLive.RED : 0xFFAEAEB2);
            if (records) phone.voices.recorder.seen();
            Island.button(c, Canvas.Mark.HANG_UP, x + wide - 9, middle, 10, 0xFFFF3B30, Canvas.WHITE, phone.beep::hangUp);
        }
    }
}
