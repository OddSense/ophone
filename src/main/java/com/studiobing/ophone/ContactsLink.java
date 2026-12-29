package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Everything that messages need from the address book, in one place. */
final class ContactsLink {
    /** @param title what they're called on this phone */
    record Person(@Nullable UUID uuid, String name, String title) {
        private static @Nullable Person of(Contacts.@Nullable Contact one) {
            return one == null ? null : new Person(one.uuid, one.name, one.title());
        }
    }

    private final Phone phone;

    ContactsLink(Phone phone) {
        this.phone = phone;
    }

    List<Person> all() {
        return phone.contacts.all().stream().map(Person::of).toList();
    }

    @Nullable Person of(String name) {
        return Person.of(phone.contacts.of(name));
    }

    @Nullable Person of(UUID player) {
        return Person.of(phone.contacts.of(player));
    }

    /** Also for a contact whose real account wasn't known before. */
    Person add(@Nullable UUID uuid, String name) {
        Contacts.Contact one = phone.contacts.add(uuid, name);
        if (uuid != null && !uuid.equals(one.uuid) && (one.uuid == null || !Contacts.real(one.uuid))) {
            one.uuid = uuid;
            phone.contacts.changed();
        }
        return Person.of(one);
    }

    /** The player has written to them. */
    void met(String name) {
        phone.contacts.met(name);
    }

    boolean blocks(String name) {
        return phone.contacts.blocks(name);
    }

    boolean blocks(UUID player) {
        return phone.contacts.blocks(player);
    }

    void block(@Nullable UUID uuid, String name) {
        Contacts.Contact one = uuid == null ? null : phone.contacts.of(uuid);
        if (one == null) one = phone.contacts.anybody(name);
        if (one.uuid == null) one.uuid = uuid;
        phone.contacts.block(one, true);
    }

    /** What somebody is called on this phone. */
    static String title(String name) {
        return Contacts.name(name);
    }

    static void face(Canvas c, String name, float x, float y, float size) {
        Contacts.face(c, name, x, y, size);
    }

    /** Opens their card. */
    void show(String name) {
        phone.contact(name);
    }
}
