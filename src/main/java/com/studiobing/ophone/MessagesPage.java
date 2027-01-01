package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Everything in Messages: the list of conversations, one of them, somebody to start one with, and a photo from one. Each is a view of its own, and this shows one of them. */
final class MessagesPage extends Page {
    /** One of the places in Messages. What it doesn't care about does nothing. */
    abstract static class View {
        final MessagesPage page;
        final Phone phone;

        View(MessagesPage page) {
            this.page = page;
            phone = page.phone;
        }

        abstract void draw(Canvas c);

        void tick() {
        }

        /** Whether it went back a step on its own. */
        boolean back() {
            return false;
        }

        boolean night() {
            return false;
        }

        boolean touches(Vector2f at) {
            return false;
        }

        void down(Vector2f at) {
        }

        void drag(Vector2f at) {
        }

        void up(Vector2f at) {
        }

        @Nullable Sheet sheet(Vector2f from, float down) {
            return null;
        }

        void slide(float by) {
        }

        void wheel(Vector2f at, double down) {
            slide((float) down * 14);
        }

        void across(Vector2f at, double right) {
        }

        @Nullable Field field() {
            return null;
        }

        boolean typing() {
            Field field = field();
            return field != null && field.focused;
        }

        void type(String text) {
            Field field = field();
            if (field != null) field.type(text);
        }

        boolean key(KeyInput input) {
            Field field = field();
            return field != null && field.key(input);
        }
    }

    private final TalkList list = new TalkList(this);
    /** Everybody with a phone. */
    private @Nullable PlayersView players;
    private @Nullable NewMessage fresh;
    private @Nullable TalkView talk;
    /** Who's in a group, and somebody to add to it. */
    private @Nullable GroupView group;
    private @Nullable NewMessage adds;
    private @Nullable PhotoView photo;
    /** A game that's being played. */
    private @Nullable MatchView match;
    /** A poll that's being made. */
    private @Nullable PollView poll;
    final Consent consent;
    /** A question that's in front of everything else. */
    private @Nullable Ask ask;
    /** What was begun and not sent yet, for each conversation. */
    private final Map<String, Draft> drafts = new HashMap<>();
    private final Slide slide = new Slide();
    private @Nullable View before;
    private long frame;
    /** Whether it has already asked about the list of all players since the game was started. */
    private boolean told;

    MessagesPage(Phone phone) {
        super(phone, App.MESSAGES);
        consent = new Consent(phone);
    }

    void ask(Ask what) {
        ask = what;
    }

    private boolean asks() {
        return ask != null && ask.typing();
    }

    private View view() {
        return photo != null ? photo : match != null ? match : poll != null ? poll : adds != null ? adds : group != null ? group : talk != null ? talk : fresh != null ? fresh : players != null ? players : list;
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void closed() {
        rest();
        ask = null;
        list.rest();
        fresh = adds = null;
        leave();
        photo = null;
        match = null;
        poll = null;
        if (players != null) players.closed();
        players = null;
        before = null;
        slide.stop();
    }

    /** Nobody's writing anymore. */
    private void rest() {
        Field field = view().field();
        if (field != null) field.focused = false;
        if (talk != null) talk.rest();
    }

    void show(String name) {
        show(phone.chats.talk(name));
    }

    void show(Chats.Talk to) {
        if (talk != null && talk.talk == to && photo == null && fresh == null && group == null) {
            talk.latest();
            return;
        }
        go(true);
        fresh = adds = null;
        leave();
        photo = null;
        match = null;
        poll = null;
        talk = new TalkView(this, to, drafts.computeIfAbsent(to.name, name -> new Draft(Chats.LONGEST * Chats.PARTS, true)));
        phone.chats.read(to);
    }

    /** Where in a conversation something was found. */
    void show(Chats.Talk to, Chats.Line line) {
        show(to);
        if (talk != null) talk.seek(line);
    }

    /** Somebody has another name now. */
    void renamed(Chats.Talk to) {
        Draft draft = drafts.remove(to.name);
        talk = null;
        if (draft != null) drafts.put(to.name, draft);
        show(to);
        slide.stop();
    }

    void write() {
        go(true);
        fresh = new NewMessage(this, (NewMessage.Along) null);
        fresh.field().focused = true;
    }

    /** Everybody with a phone, wherever they are. */
    void browse() {
        go(true);
        players = new PlayersView(this);
        if (!phone.look().anywhere && phone.chats.far.able()) consent.ask(null);
    }

    /** Everything about a group. */
    void group(Chats.Talk of) {
        go(true);
        group = new GroupView(this, of);
    }

    /** Whatever was being changed there and wasn't done stays like it was. */
    private void leave() {
        if (group != null) group.closed();
        group = null;
    }

    /** Somebody else for a group. */
    void add(Chats.Talk to) {
        go(true);
        adds = new NewMessage(this, to);
        adds.field().focused = true;
    }

    /** To somebody else. */
    void forward(Path file) {
        go(true);
        photo = null;
        talk = null;
        fresh = new NewMessage(this, new NewMessage.Along(file, null));
        fresh.field().focused = true;
    }

    /** With somebody, and maybe with something that's been waiting for that. */
    void choose(Chats.Talk to, NewMessage.@Nullable Along along) {
        show(to);
        if (talk == null) return;
        if (along != null) along.to(talk.draft);
        talk.draft.field.focused = true;
    }

    void large(Chats.Talk in, Chats.Line line) {
        rest();
        photo = new PhotoView(this, in, line);
    }

    /** Goes on with a game, or begins one. @param line the message with its newest turn, or null for a new one */
    void play(Chats.Talk in, Match.Kind kind, Chats.@Nullable Line line) {
        go(true);
        match = new MatchView(this, in, kind, line);
    }

    /** Something for everybody in a conversation to choose from. */
    void poll(Chats.Talk in) {
        go(true);
        poll = new PollView(this, in);
    }

    void close(View view) {
        if (view == photo) photo = null;
        else back();
    }

    private void go(boolean deeper) {
        rest();
        before = view();
        if (phone.page() == this) slide.go(deeper);
    }

    /** Begins to record in the conversation that's open. */
    void speak() {
        if (talk != null) talk.speak();
    }

    boolean reading(String name) {
        return talk != null && fresh == null && match == null && poll == null && talk.talk.name.equals(name);
    }

    @Override
    void start(String how) {
        if (!how.startsWith("send:")) return;
        Path file = phone.photos.named(how.substring(5));
        if (file != null) fresh(new NewMessage.Along(file, null));
    }

    /** Something from another app, and nobody's chosen yet. */
    void fresh(NewMessage.Along along) {
        photo = null;
        talk = null;
        leave();
        adds = null;
        match = null;
        poll = null;
        fresh = new NewMessage(this, along);
        fresh.field().focused = true;
        slide.stop();
    }

    /** Takes a photo for this conversation, and comes back with it. */
    void camera(Chats.Talk to) {
        List<Path> had = List.copyOf(phone.photos.all());
        String name = to.name;
        long[] taken = {0};
        phone.open(App.CAMERA);
        phone.chats.waits = () -> {
            if (!(phone.page() instanceof CameraPage)) {
                phone.chats.waits = null;
                return;
            }
            Path now = phone.photos.all().stream().findFirst().orElse(null);
            if (now == null || had.contains(now)) return;
            // Long enough to see what has been taken.
            if (taken[0]++ < 14) return;
            phone.chats.waits = null;
            phone.open(App.MESSAGES);
            choose(phone.chats.talk(name), new NewMessage.Along(now, null));
        };
    }

    @Override
    boolean back() {
        if (consent.close()) return true;
        if (asks()) {
            ask.close();
            return true;
        }
        View now = view();
        if (now.back()) return true;
        if (now == list) return false;
        if (now == photo) {
            photo = null;
            return true;
        }
        go(false);
        if (now == match) match = null;
        else if (now == poll) poll = null;
        else if (now == adds) adds = null;
        else if (now == group) leave();
        else if (now == fresh) fresh = null;
        else if (now == players) {
            players.closed();
            players = null;
        } else talk = null;
        return true;
    }

    @Override
    void tick() {
        view().tick();
    }

    // ---------------------------------------------------------------- what the finger and the keys do

    @Override
    boolean night() {
        return view().night();
    }

    @Override
    boolean pale() {
        return super.pale() && !(players != null && view() == players && players.colored());
    }

    @Override
    boolean paleBelow() {
        return super.pale();
    }

    @Override
    boolean touches(Vector2f at) {
        return !consent.isOpen() && !asks() && view().touches(at);
    }

    @Override
    void down(Vector2f at) {
        view().down(at);
    }

    @Override
    void drag(Vector2f at) {
        view().drag(at);
    }

    @Override
    void up(Vector2f at) {
        view().up(at);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        return consent.isOpen() ? consent.sheet() : asks() ? null : view().sheet(from, down);
    }

    @Override
    void slide(float by) {
        if (!consent.isOpen() && !asks()) view().slide(by);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (!consent.isOpen() && !asks()) view().wheel(at, down);
    }

    @Override
    void across(Vector2f at, double right) {
        if (!consent.isOpen() && !asks()) view().across(at, right);
    }

    @Override
    boolean typing() {
        if (asks()) return true;
        return !consent.isOpen() && view().typing();
    }

    @Override
    void type(String text) {
        if (asks()) {
            ask.type(text);
            return;
        }
        view().type(text);
        if (talk != null && view() == talk) talk.typed();
    }

    @Override
    boolean key(KeyInput input) {
        if (asks()) {
            ask.key(input);
            return true;
        }
        return !consent.isOpen() && view().key(input);
    }

    // ---------------------------------------------------------------- how it looks

    static String title(String name) {
        return ContactsLink.title(name.startsWith("?") ? name.substring(1) : name);
    }

    /** Whoever it is, or everybody in a group. */
    static void avatar(Canvas c, String name, float x, float y, float size) {
        ContactsLink.face(c, name.startsWith("?") ? name.substring(1) : name, x, y, size);
    }

    @Override
    void draw(Canvas c) {
        long now = net.minecraft.util.Util.getMeasuringTimeMs();
        float seconds = Math.clamp((now - frame) / 1000F, 0, 0.1F);
        frame = now;
        View view = view(), was = before;
        if (slide.moves() && was != null && was != view) slide.draw(c, () -> was.draw(c), () -> view.draw(c));
        else {
            before = null;
            view.draw(c);
        }
        // Not over a conversation that was opened from somewhere else.
        if (view == list && !slide.moves() && !consent.isOpen() && phone.chats.far.able()) {
            Look look = phone.look();
            if (!look.invited) consent.ask(null);
            else if (look.anywhere && !look.toldListed && !told) {
                told = true;
                consent.list();
            } else if (!told && phone.profiles.asks()) {
                told = true;
                consent.photo();
            }
        }
        consent.draw(c, seconds);
        if (ask == null) return;
        ask.draw(c, seconds);
        if (ask.gone()) ask = null;
    }

    /** How long the last frame took, for whatever moves. */
    static float seconds(long[] frame) {
        long now = net.minecraft.util.Util.getMeasuringTimeMs();
        float seconds = Math.clamp((now - frame[0]) / 1000F, 0, 0.1F);
        frame[0] = now;
        return seconds;
    }
}
