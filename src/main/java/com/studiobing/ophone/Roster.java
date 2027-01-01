package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everybody else with a phone: whoever is in the list that all phones share, see {@link Far}. Each of them was put in there by their own phone, which has
 * proven whose it is. The mark in a skin's settings, see {@link Phones#MARK}, only looks like a phone, so nobody gets in here just for being on the
 * same server.
 */
final class Roster {
    private static final int LOOK = 500;
    private final Phone phone;
    /** The ones who aren't contacts, always the same for the same account. */
    private final Map<UUID, Contacts.Contact> strangers = new HashMap<>();
    private List<Contacts.Contact> all = List.of();
    /** What all of them were made of. */
    private @Nullable Object listed, book;
    private long looked = -LOOK;

    Roster(Phone phone) {
        this.phone = phone;
    }

    /** By what they're called. It's another list whenever something about it is different. */
    List<Contacts.Contact> all() {
        look();
        return all;
    }

    Contacts.@Nullable Contact of(UUID player) {
        for (Contacts.Contact one : all()) if (player.equals(one.uuid)) return one;
        return null;
    }

    /** Whether there may be somebody in a moment. */
    boolean seeks() {
        return phone.look().anywhere && phone.chats.far.reads();
    }

    private void look() {
        long now = Util.getMeasuringTimeMs();
        if (now - looked < LOOK) return;
        looked = now;
        boolean anywhere = phone.look().anywhere;
        if (anywhere) phone.chats.far.browse();
        List<Far.Listed> from = anywhere ? phone.chats.far.everybody() : List.of();
        if (from == listed && phone.contacts.all() == book) return;
        listed = from;
        book = phone.contacts.all();
        Map<UUID, Contacts.Contact> known = phone.contacts.accounts();
        Collection<Contacts.Contact> found = new LinkedHashSet<>();
        for (Far.Listed one : from) {
            if (!one.sure() && phone.chats.taken(one.player(), one.name())) {
                // Anybody can say that they're called like a friend, so Mojang has to say it too.
                phone.chats.far.check(one.player());
                continue;
            }
            found.add(who(known, one.player(), one.name()));
        }
        List<Contacts.Contact> sorted = new ArrayList<>(found);
        sorted.sort(Contacts.ORDER);
        all = List.copyOf(sorted);
    }

    private Contacts.Contact who(Map<UUID, Contacts.Contact> known, UUID player, String name) {
        Contacts.Contact one = known.get(player);
        if (one == null) one = phone.contacts.of(name);
        if (one != null && (one.uuid == null || one.uuid.equals(player) || !Contacts.real(one.uuid) || !Contacts.real(player))) return one;
        one = strangers.computeIfAbsent(player, key -> new Contacts.Contact(key, name));
        one.name = name;
        return one;
    }
}
