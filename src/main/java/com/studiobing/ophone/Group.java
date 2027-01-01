package com.studiobing.ophone;

import com.studiobing.ophone.far.Letter;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What a conversation with several players knows about itself. Everybody's phone knows the same, see {@link Groups}. */
final class Group {
    String id = Letter.newId();
    /** What somebody has called it, or nothing. */
    String title = "";
    /** What its picture is called, nothing if somebody has taken it away, or null if it never had one, see {@link GroupPhotos}. */
    @Nullable String photo;
    /** Goes up with everything that changes. */
    int stamp;
    /** Everybody else in it. */
    List<Letter.Member> members = List.of();
    /** Whoever this phone has heard of it from, or null if it was started here. */
    Letter.@Nullable Member by;
    /** Whether the others have heard of it. */
    boolean known;
    /** The player isn't in it anymore. */
    boolean left;
    /** Who has got all of this in the server's private messages, where there isn't room for it every time. */
    transient Set<String> told = new HashSet<>();
    /** Whether its picture is on this phone, if anybody has looked yet. Otherwise who has said that there's one, how many were asked for it, and when it's the next one's turn. */
    transient @Nullable Boolean there;
    transient @Nullable String teller;
    transient int asks;
    transient long again;

    Letter.@Nullable Member member(@Nullable UUID player, String name) {
        for (Letter.Member one : members) if (one.is(player, name)) return one;
        return null;
    }

    /** Whether it has a picture of its own. */
    boolean pictured() {
        return photo != null && !photo.isEmpty();
    }

    /** It has another picture from now on, or none. */
    void photo(@Nullable String id) {
        photo = id;
        there = null;
        asks = 0;
        again = 0;
    }

    /** Whether it isn't a real one, or changed by hand into something else. */
    boolean broken() {
        return id == null || !id.matches("[0-9a-f]{32}") || title == null || photo != null && !photo.matches("([0-9a-f]{32})?") || members == null || members.stream().anyMatch(one -> one == null || one.name() == null || !Contacts.PLAYER.matcher(one.name()).matches());
    }
}
