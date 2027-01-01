package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Who on this server has a phone, and what goes to them as the server's own private messages.
 * <p>
 * A server that has oPhone too says who has one, see {@link Relay}. On any other one a phone knows them by a mark in their skin's settings, which every
 * server passes on to whoever is close enough to see them, or because something has come from their phone. Both phones keep what they say to each other
 * that way out of the chat. So it's only for players who surely have one, because everybody else would see it.
 */
final class Phones {
    /** The parts of a skin are numbers up to 64. Nothing uses this one. */
    public static final int MARK = 0x80;
    /** Phones used to have a conversation with everybody in it. Older ones still write to it, which nobody has to see. */
    private static final String BEFORE = "[oPhone] Everyone: ";
    /** Servers throw out who sends too much at once. */
    private static final int BURST = 5, EACH = 22;

    /** How it gets to the others. */
    interface Post {
        /** Whether the server has the mod too. */
        boolean relays();

        void whisper(String to, String text);

        /** Everybody else on the server. */
        Collection<String> online();
    }

    private record Letter(String to, String text) {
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

    Phones(Post post) {
        this.post = post;
    }

    /** Everybody else who has one and is here. */
    List<String> here() {
        Set<String> have = post.relays() ? told : known;
        return post.online().stream().filter(have::contains).toList();
    }

    /** Something from phone to phone, one after the other so the server doesn't mind.
     *  @param now before what waits for others. What they still have to get themselves comes first, or it would be in the wrong order */
    void whisper(String to, List<String> texts, boolean now) {
        List<Letter> theirs = new ArrayList<>();
        if (now) letters.removeIf(one -> one.to.equals(to) && theirs.add(one));
        for (String text : texts) theirs.add(new Letter(to, text));
        if (now) for (Letter one : theirs.reversed()) letters.addFirst(one);
        else letters.addAll(theirs);
        go();
    }

    private void go() {
        while (left > 0 && !letters.isEmpty()) {
            Letter next = letters.poll();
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

    /** Whether a private message is only from an older phone to everybody at once. */
    static boolean before(String text) {
        return text.startsWith(BEFORE);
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
