package com.studiobing.ophone;

import com.mojang.text2speech.Narrator;
import com.studiobing.ophone.web.Oracle;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Listens for its name while the phone's out, does what the phone can do by itself, asks Google about everything else, and reads the answer out loud. What's
 * said is turned into words on this computer. Only a question it can't answer goes to Google, as a search.
 */
final class Siri implements Listener.Owner {
    /** Where the sound comes from, 16,000 numbers a second in pieces of a fiftieth of a second, until it's closed. */
    interface Sound {
        AutoCloseable open(Consumer<float[]> to) throws Exception;
    }

    interface Voice {
        void say(String text, float loud);

        void hush();

        /** Something's asked, so there will be an answer soon. */
        default void wake() {
        }

        /** How long it takes to say this, in milliseconds, or 0 for one that knows when it {@link #talks}. */
        default long lasts(String text) {
            return 600 + (long) text.length() * LETTER;
        }

        default boolean talks() {
            return false;
        }

        /** How loud it is right now, from 0 to 1, or -1 if it doesn't know. */
        default float level() {
            return -1;
        }
    }

    /** What Google knows about it. */
    interface Knows {
        void ask(String question, Consumer<Answer> to);
    }

    /** Something that Siri can look at, like the camera's picture. */
    interface Eyes {
        /** What can be said about it, or null if that isn't what the question's about. Without a question, it's whatever is there. */
        Insight.@Nullable Answer see(String question);

        /** The answer is another one now, as something had to be looked up first. */
        void seen(Insight.@Nullable Answer answer);

        /** The question for somebody who can't see it. @param outside whether that's a website */
        String told(String question, boolean outside);
    }

    /** Somebody who wants the words themselves and no answer, like a search. */
    interface Writer {
        /** The words so far. */
        void follows(String words);

        /** All of them, or nothing if none were said. */
        void done(String words);

        /** @param why there won't be any, in a few words */
        void fails(String why);
    }

    enum Kind { AI, SNIPPET, CHECK, NOTHING }

    /** @param from the site it's from, if it isn't Google's own */
    record Answer(Kind kind, String text, @Nullable String from) {
    }

    enum State { OFF, WELCOME, LISTENS, THINKS, ANSWERS }

    /** The game's own voice, which is the computer's. */
    private static final Voice GAME = new Voice() {
        private @Nullable Narrator narrator;

        @Override
        public void say(String text, float loud) {
            if (narrator == null) narrator = Narrator.getNarrator();
            narrator.say(text, true, loud);
        }

        @Override
        public void hush() {
            if (narrator != null) narrator.clear();
        }
    };

    private static final float ORB = 142.5F, ROUND = 9;
    /** How long an answer stays in the hand once it has been read, and how long somebody takes to read it out, for every letter. */
    private static final int STAYS = 5000, LETTER = 68;
    /** Trying again after the microphone was lost. */
    private static final int RETRY = 60;

    private final Phone phone;
    private final Orders orders;
    private final Listener listener = new Listener(this);
    private final Queue<Runnable> news = new ConcurrentLinkedQueue<>();
    private final ExecutorService ears = Executors.newSingleThreadExecutor(work -> {
        Thread thread = new Thread(work, "oPhone ears");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    @Nullable Sound sound;
    Knows knows;
    final Kore kore;
    Voice voice;
    /** Whether it says hello by itself the first time somebody uses the phone. */
    boolean introduces;
    private State state = State.OFF;
    private String words = "", asked = "", text = "";
    private @Nullable String from;
    private @Nullable Runnable sure, more;
    private @Nullable Eyes eyes;
    private @Nullable Writer writer;
    private final Tiers tiers = new Tiers();
    private float shows, card, level, spin;
    private int question, wait, misses;
    private volatile int silent;
    /** Until when it's talking. */
    private long talks;
    private volatile @Nullable AutoCloseable open;
    private volatile boolean opening, ready, failed;
    /** Whether the question on the glass is about the new voice. */
    private boolean offers;
    private boolean welcomed, checked;

    /** The computer's own microphone, turned into what {@link Listener} wants. */
    static Sound computer(Siri siri, Microphone microphone) {
        return to -> microphone.listen(Ears.RATE, new Microphone.Ear() {
            private float[] frame = new float[Listener.FRAME];
            private int at;

            @Override
            public void heard(short[] sound, int count) {
                boolean nothing = true;
                for (int i = 0; i < count && nothing; i++) nothing = sound[i] == 0;
                // Not even noise: the computer doesn't let the game listen, and doesn't say so either.
                siri.silent = nothing ? siri.silent + count : 0;
                for (int i = 0; i < count; i++) {
                    frame[at++] = sound[i] / 32768F;
                    if (at < frame.length) continue;
                    to.accept(frame);
                    frame = new float[Listener.FRAME];
                    at = 0;
                }
            }

            @Override
            public void gone() {
                siri.lost();
            }
        });
    }

    Siri(Phone phone) {
        this.phone = phone;
        orders = new Orders(phone);
        voice = kore = new Kore(phone, GAME);
        knows = this::google;
    }

    /** Google's own answer. Until it believes that somebody's there, an encyclopedia has to do. */
    private void google(String question, Consumer<Answer> to) {
        new Oracle(phone.web).ask(question, answer -> {
            Kind kind = switch (answer.kind()) {
                case AI -> Kind.AI;
                case SNIPPET, RESULT -> Kind.SNIPPET;
                case ROBOT_CHECK -> Kind.CHECK;
                case NOTHING -> Kind.NOTHING;
            };
            if (kind == Kind.AI || kind == Kind.SNIPPET) {
                to.accept(new Answer(kind, answer.text(), answer.source().isEmpty() ? App.GOOGLE.title() : answer.source()));
                return;
            }
            if (kind == Kind.CHECK) news.add(() -> check(question));
            Answer other = Wiki.ask(question);
            to.accept(other != null ? other : new Answer(kind, "", null));
        });
    }

    /** Only once, as it works again after that. */
    private void check(String question) {
        if (checked) return;
        checked = true;
        phone.notices.post(App.GOOGLE, "siri", App.GOOGLE.title(), Canvas.say("siri.check"), () -> phone.browse(question));
    }

    State state() {
        return state;
    }

    /** What it says right now. */
    String text() {
        return text;
    }

    String words() {
        return words;
    }

    /** Whether it's on the screen. */
    boolean on() {
        return state != State.OFF;
    }

    /** Whether it's in front of everything else. With something to look at, only that shows what it says. */
    boolean covers() {
        return on() && (eyes() == null || state == State.WELCOME || sure != null);
    }

    /** What it looks at from now on, or null for nothing. */
    void look(@Nullable Eyes at) {
        if (eyes == at) return;
        stop();
        eyes = at;
    }

    /** That one isn't looking anymore, also when the phone's been locked since. */
    void leave(Eyes one) {
        if (eyes == one) look(null);
    }

    /** Nothing while the phone's locked, as nobody sees the picture then. */
    @Nullable Eyes eyes() {
        return phone.locked() ? null : eyes;
    }

    String asked() {
        return asked;
    }

    @Nullable String from() {
        return from;
    }

    /** What a touch on the answer does. */
    @Nullable Runnable more() {
        Runnable does = more;
        return does == null ? null : () -> {
            stop();
            does.run();
        };
    }

    /** What was heard until now, or why nothing's heard yet. */
    String heard() {
        float part = Ears.part();
        return state == State.LISTENS && !ready ? part >= 0 ? Canvas.say("siri.downloading", Math.round(part * 100)) : Canvas.say("siri.starting") : words;
    }

    /** Whether everything else should be quieter. */
    boolean talks() {
        return state == State.LISTENS || state == State.THINKS || Util.getMeasuringTimeMs() < talks;
    }

    boolean hears() {
        return state == State.LISTENS;
    }

    // ---------------------------------------------------------------- the microphone

    /** Whether it should be open: to hear its name, or because it was called with the button. */
    private boolean wants() {
        if (phone.where() == Phone.Where.AWAY || phone.setup.on() || phone.battery.dead() || phone.calls.busy() || phone.memos.recorder.on() || phone.voices.recorder.on() || !phone.look().meetsSiri || failed && state != State.LISTENS && writer == null) return false;
        return state == State.LISTENS || writer != null || state != State.WELCOME && phone.look().siri;
    }

    void tick() {
        for (Runnable next; (next = news.poll()) != null; ) next.run();
        if (wait > 0) wait--;
        if (writer != null && phone.where() == Phone.Where.AWAY) leave(writer);
        if (wants()) {
            if (open == null && !opening && wait == 0) open();
        } else if (open != null && !opening) shut();
        if (introduces && !welcomed && !phone.look().meetsSiri && calm()) {
            welcomed = true;
            state = State.WELCOME;
            offers = false;
        }
        if (introduces && !welcomed && phone.look().meetsSiri && phone.look().speaks && kore.offers() && phone.online() && calm()) {
            welcomed = offers = true;
            state = State.WELCOME;
        }
        // Something else has opened meanwhile, so it's asked again some other time.
        if (state == State.WELCOME && offers && phone.page() != null) {
            state = State.OFF;
            offers = false;
        }
        kore.tick();
        if (state == State.ANSWERS && voice.talks()) talks = Math.max(talks, Util.getMeasuringTimeMs() + 100);
        if (state == State.ANSWERS && phone.where() == Phone.Where.HAND && sure == null && Util.getMeasuringTimeMs() > talks + STAYS) stop();
        // There's no finger to close it while the mouse looks around. It has more to read, though.
        if (state == State.ANSWERS && phone.where() == Phone.Where.AIM && sure == null && Util.getMeasuringTimeMs() > talks + 2 * STAYS) stop();
        // It has asked something and waits for a yes.
        if (state == State.ANSWERS && sure != null && talks > 0 && Util.getMeasuringTimeMs() > talks) {
            talks = 0;
            if (ready && open != null) {
                words = "";
                state = State.LISTENS;
                listener.ask();
            }
        }
    }

    /** Nothing's going on that a question would be in the way of. */
    private boolean calm() {
        return phone.up() && !phone.setup.on() && !phone.locked() && phone.page() == null && !phone.moves() && phone.shade.over == Shade.Over.NONE && !on();
    }

    private void open() {
        Sound from = sound;
        if (from == null) {
            fail("no_microphone");
            return;
        }
        opening = true;
        Thread thread = new Thread(() -> {
            AutoCloseable now = null;
            try {
                Path folder = folder();
                if (!ready) Ears.open(folder, others());
                ready = true;
            } catch (Throwable e) {
                OPhone.LOG.warn("oPhone can't understand speech", e);
                opening = false;
                failed = true;
                news.add(() -> fail("no_speech"));
                return;
            }
            try {
                now = from.open(listener::add);
            } catch (Throwable e) {
                OPhone.LOG.warn("oPhone has no microphone: {}", e.toString());
                news.add(() -> fail("no_microphone"));
            }
            open = now;
            opening = false;
        }, "oPhone microphone");
        thread.setDaemon(true);
        thread.start();
    }

    /** Only says it to somebody who has asked. */
    private void fail(String why) {
        // Somebody without a microphone doesn't need one tried every few seconds.
        wait = RETRY * Math.min(40, 1 << Math.min(6, misses++));
        if (state == State.LISTENS) reply(new Orders.Reply(Canvas.say("siri." + why), null));
        Writer to = writer;
        writer = null;
        if (to != null) to.fails(Canvas.say("siri." + why));
    }

    private void shut() {
        AutoCloseable was = open;
        open = null;
        listener.reset();
        if (was == null) return;
        Thread thread = new Thread(() -> {
            try {
                was.close();
            } catch (Exception e) {
                OPhone.LOG.debug("The microphone didn't close", e);
            }
        }, "oPhone microphone");
        thread.setDaemon(true);
        thread.start();
    }

    /** The microphone's gone, like with headphones that were taken off. */
    void lost() {
        news.add(() -> {
            shut();
            fail("no_microphone");
        });
    }

    private Path folder() {
        return phone.settings.folder().resolve("voice");
    }

    /** The user's own mod "Wishes" listens with the same file. */
    private static List<Path> others() {
        try {
            return List.of(net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("wishes"));
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    @Override
    public void understand(Listener.Look look) {
        ears.execute(() -> {
            String heard = "";
            try {
                heard = Ears.hear(look.sound());
            } catch (Throwable e) {
                OPhone.LOG.warn("oPhone couldn't understand that", e);
            }
            listener.heard(look, heard);
        });
    }

    @Override
    public void called() {
        news.add(() -> {
            if (phone.where() == Phone.Where.AWAY || state == State.WELCOME || writer != null) return;
            begin();
        });
    }

    @Override
    public void follows(String now) {
        news.add(() -> {
            if (writer != null) writer.follows(now);
            else if (state == State.LISTENS) words = now;
        });
    }

    @Override
    public void asked(String question) {
        news.add(() -> {
            Writer to = writer;
            writer = null;
            if (to != null) to.done(question);
            else if (state == State.LISTENS) ask(question);
        });
    }

    // ---------------------------------------------------------------- only writing

    /** Writes down what's said from now on until there's a pause. Somebody who never said yes to the microphone is asked that first. */
    void write(Writer to) {
        if (!phone.look().meetsSiri) {
            ask();
            return;
        }
        stop();
        failed = false;
        wait = misses = 0;
        writer = to;
        listener.ask();
    }

    void leave(Writer one) {
        if (writer != one) return;
        writer = null;
        listener.reset();
    }

    /** How loud it is, and whether it can understand something yet. */
    float loud() {
        return listener.level();
    }

    boolean ready() {
        return ready && open != null;
    }

    boolean writes() {
        return writer != null && open != null;
    }

    // ---------------------------------------------------------------- the conversation

    /** Without its name, with the button. */
    void ask() {
        if (!phone.look().meetsSiri) {
            state = State.WELCOME;
            offers = false;
            return;
        }
        failed = false;
        wait = misses = 0;
        begin();
        listener.ask();
    }

    private void begin() {
        writer = null;
        voice.hush();
        if (phone.look().speaks && !phone.settings.muted()) voice.wake();
        talks = 0;
        question++;
        words = asked = text = "";
        from = null;
        sure = more = null;
        state = State.LISTENS;
        phone.island.shut();
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.2F, 0.35F);
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.6F, 0.35F);
    }

    /** Shows these words as if somebody was saying them right now. Only for pictures. */
    void show(String now) {
        begin();
        ready = true;
        words = now;
        level = 0.6F;
    }

    /** Somebody has written this. */
    void write(String question) {
        stop();
        words = asked = text = "";
        from = null;
        more = null;
        ask(question);
    }

    /** Somebody has said this. */
    void ask(String said) {
        if (sure != null) {
            Runnable does = sure;
            sure = null;
            if (Orders.yes(said)) does.run();
            stop();
            return;
        }
        Eyes eyes = eyes();
        if (said.isEmpty()) {
            Insight.Answer all = silent > Ears.RATE * 3 || eyes == null ? null : eyes.see("");
            if (silent > Ears.RATE * 3) reply(Orders.Reply.say("silent"));
            else if (all != null) reply(new Orders.Reply(all.text(), null));
            else stop();
            return;
        }
        asked = Character.toUpperCase(said.charAt(0)) + said.substring(1);
        words = asked;
        Insight.Answer seen = eyes == null ? null : eyes.see(said);
        if (seen != null) {
            see(seen);
            return;
        }
        Orders.Reply reply = orders.answer(eyes == null ? said : eyes.told(said, false));
        if (reply != null) {
            if (reply.text() == null) {
                state = State.OFF;
            } else reply(reply);
            return;
        }
        if (!phone.online()) {
            reply(Orders.Reply.say("offline"));
            return;
        }
        state = State.THINKS;
        int mine = question;
        String told = eyes == null ? said : eyes.told(said, true);
        knows.ask(told, answer -> news.add(() -> {
            if (mine != question || state != State.THINKS) return;
            more = () -> phone.browse(told);
            from = answer.kind == Kind.AI ? Canvas.say("siri.ai") : answer.from;
            reply(switch (answer.kind) {
                case CHECK, NOTHING -> Orders.Reply.say("nothing");
                default -> new Orders.Reply(answer.text, null);
            });
        }));
    }

    /** It can see that by itself, except for how good somebody is. */
    private void see(Insight.Answer seen) {
        if (seen.ranks() == null) {
            reply(new Orders.Reply(seen.text(), null));
            return;
        }
        if (!phone.online()) {
            reply(Orders.Reply.say("offline"));
            return;
        }
        state = State.THINKS;
        int mine = question;
        Eyes asks = eyes();
        tiers.ask(seen.ranks().uuid, found -> news.add(() -> {
            if (mine != question || state != State.THINKS || asks != eyes() || asks == null) return;
            Insight.Answer all = Insight.tiers(seen, found);
            asks.seen(all);
            reply(new Orders.Reply(all.text(), null));
        }));
    }

    private void reply(Orders.Reply reply) {
        text = reply.text() == null ? "" : reply.text();
        sure = reply.sure();
        state = State.ANSWERS;
        talks = Util.getMeasuringTimeMs();
        if (!phone.look().speaks || phone.settings.muted()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        float loud = phone.settings.loudness() * client.options.getSoundVolume(SoundCategory.MASTER);
        if (loud <= 0) return;
        talks += voice.lasts(text);
        try {
            voice.say(text, Math.min(1, loud));
        } catch (RuntimeException | Error e) {
            OPhone.LOG.warn("oPhone can't talk", e);
        }
    }

    void stop() {
        if (state == State.OFF) return;
        // It was seen, and that's enough.
        if (state == State.WELCOME && offers) kore.choose(false);
        if (Util.getMeasuringTimeMs() < talks || voice.talks()) voice.hush();
        talks = 0;
        question++;
        sure = null;
        state = State.OFF;
        listener.reset();
    }

    private void welcome(boolean yes) {
        met(yes);
        state = State.OFF;
        if (yes) ask();
    }

    private void met(boolean yes) {
        phone.look().meetsSiri = true;
        phone.look().siri = yes;
        phone.settings.changed();
    }

    /** The same answer while setting up the phone, where nobody has to talk to it right away. There's nothing left to ask this time. */
    void answered(boolean yes) {
        met(yes);
        welcomed = true;
    }

    // ---------------------------------------------------------------- how it looks

    /** More about it in the settings. */
    void settings(Rows r) {
        if (phone.look().speaks) kore.settings(r);
        r.foot(Canvas.say("siri.privacy"));
    }

    void draw(Canvas c, float seconds) {
        shows = Phone.toward(shows, covers() ? 1 : 0, seconds * 14);
        card = Phone.toward(card, state == State.ANSWERS || state == State.WELCOME ? 1 : 0, seconds * 12);
        float loud = state == State.LISTENS ? listener.level() : voice.level() >= 0 ? voice.level() : Util.getMeasuringTimeMs() < talks ? 0.45F + 0.35F * (float) Math.sin(Util.getMeasuringTimeMs() / 95.0) * (float) Math.sin(Util.getMeasuringTimeMs() / 231.0) : 0;
        level = Phone.toward(level, loud, seconds * 16);
        spin += seconds * (state == State.THINKS ? 3.2F : 1 + level * 2.5F);
        if (shows < 0.01F || on() && !covers()) return;
        if (on()) {
            c.cover();
            c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, state == State.WELCOME ? () -> {
            } : this::stop);
        }
        int dark = Math.round(shows * 190);
        c.lower(0, () -> c.fade(Canvas.X, Canvas.BOTTOM - 62, Canvas.WIDTH, 62, 0, 0, dark / 2 << 24, dark << 24));
        orb(c, Canvas.MIDDLE, ORB + (1 - shows) * 16, ROUND * (0.4F + 0.6F * shows) * (1 + level * 0.1F), shows);
        if (!on()) return;
        if (state == State.WELCOME) {
            if (offers) offer(c);
            else hello(c);
            return;
        }
        c.spot(Canvas.MIDDLE - ROUND, ORB - ROUND, ROUND * 2, ROUND * 2, state == State.LISTENS ? this::stop : this::ask);
        if (state == State.ANSWERS) answer(c);
        else {
            String line = heard();
            if (line.isEmpty()) return;
            var lines = Letters.SEMIBOLD.wrap(line, 56 / 0.48F);
            // Only the end of something long.
            int first = Math.max(0, lines.size() - 5);
            float wide = 0, high = (lines.size() - first) * 5 + 5.4F, y = ORB - 13.5F - high;
            for (int i = first; i < lines.size(); i++) wide = Math.max(wide, Letters.width(lines.get(i)) * 0.48F);
            c.glass(Canvas.MIDDLE - wide / 2 - 5, y, wide + 10, high, Math.min(7, high / 2), GLASS);
            for (int i = first; i < lines.size(); i++) c.centered(lines.get(i), Canvas.MIDDLE, y + 3.1F + (i - first) * 5, 0.48F, state == State.THINKS ? 0xC0FFFFFF : Canvas.WHITE);
        }
    }

    private static final int GLASS = 0xE01C1C22, SOFT = 0xB0EBEBF5;

    private void answer(Canvas c) {
        // Where a notification would be, next to the clock and not under it.
        float x = Shade.CARD_X, wide = Shade.CARD_WIDE, room = wide - 9, size = 0.46F, step = 4.9F;
        var lines = c.wrap(text, size, room);
        // Something short is large, like the time.
        boolean large = lines.size() <= 2 && text.length() < 32;
        if (large) {
            size = 0.62F;
            step = 6.6F;
            lines = Letters.SEMIBOLD.wrap(text, room / size);
        }
        int most = Math.min(lines.size(), 17);
        float high = 5 + (asked.isEmpty() || sure != null ? 0 : 6) + most * step + (sure != null ? 14.5F : from != null ? 9 : 3), y = Canvas.TOP + 3.5F - (1 - card) * 8;
        boolean lit = more != null && c.lit(c.spot(x, y, wide, high, () -> {
            Runnable does = more;
            stop();
            if (does != null) does.run();
        }));
        if (more == null) c.spot(x, y, wide, high, () -> {
        });
        c.glass(x, y, wide, high, 7, lit ? 0xE02A2A32 : GLASS);
        float at = y + 5;
        if (!asked.isEmpty() && sure == null) {
            c.text(c.fit(asked, 0.36F, room), x + 4.5F, at - 0.4F, 0.36F, SOFT);
            at += 6;
        }
        for (int i = 0; i < most; i++) c.text(lines.get(i), x + 4.5F, at + i * step, size, Canvas.WHITE);
        at += most * step;
        if (sure != null) {
            float half = (room - 3) / 2;
            choice(c, Canvas.say("cancel"), x + 4.5F, at + 1.5F, half, 0x40FFFFFF, this::stop);
            choice(c, Canvas.say("siri.yes"), x + 7.5F + half, at + 1.5F, half, 0xFF0A84FF, () -> ask("yes"));
        } else if (from != null) {
            c.rect(x + 4.5F, at + 1.2F, room, 0.25F, 0x30FFFFFF);
            c.icon(App.GOOGLE, x + 4.5F, at + 2.6F, 4.6F);
            c.text(c.fit(from, 0.36F, room - 12), x + 10.6F, at + 3.4F, 0.36F, SOFT);
            c.mark(Canvas.Mark.NEXT, x + wide - 7.5F, at + 3.1F, 3.6F, SOFT);
        }
    }

    private void choice(Canvas c, String words, float x, float y, float wide, int color, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, 9.5F, action));
        c.box(x, y, wide, 9.5F, 4.75F, lit ? Canvas.mix(color, Canvas.WHITE, 0.15F) : color);
        c.boldCentered(words, x + wide / 2, y + 2.8F, 0.46F, Canvas.WHITE);
    }

    /** The first time: what it does, before the microphone's ever opened. */
    private void hello(Canvas c) {
        float wide = Math.min(Canvas.WIDTH - 6, 104), x = Canvas.MIDDLE - wide / 2, room = wide - 12;
        var lines = c.wrap(Canvas.say("siri.about"), 0.44F, room);
        var small = c.wrap(Canvas.say("siri.privacy"), 0.35F, room);
        float high = 14 + lines.size() * 4.8F + 2 + small.size() * 3.9F + 28, y = ORB - 15 - high + (1 - card) * 10;
        c.glass(x, y, wide, high, 9, GLASS);
        c.spot(x, y, wide, high, () -> {
        });
        c.boldCentered(Canvas.say("app.siri"), Canvas.MIDDLE, y + 5, 0.72F, Canvas.WHITE);
        float at = y + 14;
        for (var line : lines) {
            c.centered(line, Canvas.MIDDLE, at, 0.44F, Canvas.WHITE);
            at += 4.8F;
        }
        at += 2;
        for (var line : small) {
            c.centered(line, Canvas.MIDDLE, at, 0.35F, SOFT);
            at += 3.9F;
        }
        choice(c, Canvas.say("siri.turn_on"), x + 5, at + 2.5F, wide - 10, 0xFF0A84FF, () -> welcome(true));
        choice(c, Canvas.say("siri.not_now"), x + 5, at + 14, wide - 10, 0x30FFFFFF, () -> welcome(false));
    }

    /** Once, for somebody who knows Siri already. */
    private void offer(Canvas c) {
        float wide = Math.min(Canvas.WIDTH - 6, 104), x = Canvas.MIDDLE - wide / 2, high = 45, y = ORB - 15 - high + (1 - card) * 10;
        c.glass(x, y, wide, high, 9, GLASS);
        c.spot(x, y, wide, high, () -> {
        });
        c.boldCentered(Canvas.say("kore.title"), Canvas.MIDDLE, y + 5, 0.62F, Canvas.WHITE);
        c.centered(Canvas.say("kore.download", kore.kit().megabytes()), Canvas.MIDDLE, y + 12.6F, 0.44F, SOFT);
        choice(c, Canvas.say("download"), x + 5, y + 20, wide - 10, 0xFF0A84FF, () -> offered(true));
        choice(c, Canvas.say("siri.not_now"), x + 5, y + 31.5F, wide - 10, 0x30FFFFFF, () -> offered(false));
    }

    private void offered(boolean yes) {
        state = State.OFF;
        kore.choose(yes);
    }

    /** Colors: how far around it each one starts, how fast it goes, and how large it is. */
    private static final int[] COLORS = {0xFF19E3FF, 0xFFFF2D87, 0xFF3D6BFF, 0xFF8A3DFF, 0xFF2BFFC6, 0xFFFF6BD5};

    /** Clouds of light in a dark ball that go around each other, brighter the louder it gets. */
    void orb(Canvas c, float x, float y, float radius, float strong) {
        int alpha = Math.round(255 * strong);
        c.glow(x, y, radius * 1.75F, Math.round(alpha * (0.35F + level * 0.4F)) << 24 | 0x5A6BFF);
        c.disc(x, y, radius, alpha << 24 | 0x0B0B1E);
        for (int i = 0; i < COLORS.length; i++) {
            float turn = spin * (i % 2 == 0 ? 0.9F : -0.7F) + i * 1.05F, far = radius * (0.42F + 0.12F * (float) Math.sin(spin * 1.3F + i * 2)) * (1 + level * 0.25F);
            float size = radius * (0.92F + 0.18F * (float) Math.sin(spin * 0.8F + i) + level * 0.25F);
            c.cloud(x, y, radius, x + (float) Math.cos(turn) * far, y + (float) Math.sin(turn) * far, size, size * 0.62F, turn + 1.3F, alpha << 24 | COLORS[i] & 0xFFFFFF);
        }
        float core = radius * (0.5F + level * 0.45F);
        c.cloud(x, y, radius, x, y, core * 1.5F, core, spin * 0.5F, Math.round(alpha * (0.85F + level * 0.15F)) << 24 | 0xFFFFFF);
        c.rim(x - radius, y - radius, radius * 2, radius * 2, radius, 0.55F * strong);
    }
}
