package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The conversation of everybody who has a phone. The server's chat never sees any of it.
 * <p>
 * A server that has oPhone too passes it on, see {@link Relay}. On any other one it goes to each phone as a private message, which both phones keep out
 * of the chat. That's only for players who surely have a phone, because everybody else would see it. A phone knows them by a mark in their skin's
 * settings, which every server passes on to whoever is close enough to see them, or because they've written to everyone before.
 */
final class Everyone {
    /** The parts of a skin are numbers up to 64. Nothing uses this one. */
    public static final int MARK = 0x80;
    private static final String START = "[oPhone] Everyone: ";
    /** The longest command the game takes, without the command and the longest name. */
    static final int LONGEST = 256 - 5 - 16 - START.length();
    /** Servers throw out who sends too much at once. */
    private static final int BURST = 5, EACH = 22;

    /** How it gets to the others. */
    interface Post {
        /** Whether the server passes it on. */
        boolean relays();

        void relay(String text);

        void whisper(String to, String text);

        /** Everybody else on the server. */
        Collection<String> online();
    }

    /** @param sent what's to be done once it's on its way, or can't be anymore */
    private record Letter(String to, String text, Runnable sent) {
    }

    private final Post post;
    private final Deque<Letter> letters = new ArrayDeque<>();
    /** Who has a phone, by what this one has seen. */
    private Set<String> known = new TreeSet<>();
    /** Who has one, by what the server says. */
    private Set<String> told = Set.of();
    private @Nullable Path file;
    private boolean changed;
    private int left = BURST, ticks;

    Everyone(Post post) {
        this.post = post;
    }

    /** Everybody else who has one and is here. */
    List<String> phones() {
        Set<String> have = post.relays() ? told : known;
        return post.online().stream().filter(have::contains).toList();
    }

    void send(Chats.Line line) {
        List<String> to = phones();
        if (to.isEmpty()) {
            line.lost = true;
            return;
        }
        if (post.relays()) {
            post.relay(line.text);
            return;
        }
        line.left = to.size();
        for (String name : to) letters.add(new Letter(name, START + line.text, () -> line.left--));
        go();
    }

    /** Anything else from phone to phone, one after the other so the server doesn't mind.
     *  @param now before everything else that waits */
    void whisper(String to, List<String> texts, boolean now) {
        for (String text : now ? texts.reversed() : texts) {
            Letter letter = new Letter(to, text, () -> {
            });
            if (now) letters.addFirst(letter);
            else letters.add(letter);
        }
        go();
    }

    private void go() {
        while (left > 0 && !letters.isEmpty()) {
            Letter next = letters.poll();
            next.sent.run();
            // Gone in the meantime.
            if (!post.online().contains(next.to)) continue;
            post.whisper(next.to, next.text);
            left--;
        }
    }

    void tick() {
        if (++ticks % EACH == 0 && left < BURST) left++;
        go();
    }

    /** @return what somebody wrote to everyone, or null if this private message is something else */
    static @Nullable String read(String text) {
        return text.startsWith(START) ? text.substring(START.length()).strip() : null;
    }

    /** What the server says. */
    void told(Collection<String> names) {
        told = Set.copyOf(names);
    }

    void knows(String name, boolean phone) {
        if (phone ? known.add(name) : known.remove(name)) changed = true;
    }

    // ---------------------------------------------------------------- remembering

    void enter(@Nullable Path world) {
        save();
        letters.clear();
        left = BURST;
        told = Set.of();
        known = new TreeSet<>();
        file = world == null ? null : world.resolve("phones.json");
        String[] read = file == null ? null : Kept.read(file, String[].class);
        if (read != null) for (String name : read) if (name != null) known.add(name);
    }

    void save() {
        if (!changed || file == null) return;
        changed = false;
        Kept.write(file, known);
    }
}
