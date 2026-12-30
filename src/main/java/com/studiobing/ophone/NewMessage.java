package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Everybody a conversation can be started with: whoever is on this server, every contact, and the groups there are. Several of them together are a new group.
 * Also who everyone is, which is only the ones here with a phone, and who else could be in a group.
 */
final class NewMessage extends MessagesPage.View {
    private static final float ROW = 13.5F, FIELD = Canvas.LIST + 1, CHIPS = 8.8F, CHIP = 7.6F, TEXT = 0.43F, LEAST = 20;
    /** How many rows of chosen ones can be seen at once, and how many groups before somebody looks for one. */
    private static final int ROWS = 3, GROUPS = 3;
    /** A photo or a place that's waiting for somebody to send it to. */
    record Along(@Nullable Path photo, @Nullable Pin pin) {
        void to(Draft draft) {
            if (photo != null) draft.add(photo);
            if (pin != null) draft.pin = pin;
        }
    }

    private final @Nullable Along along;
    private final boolean phones;
    /** The group that somebody's to be added to. */
    private final Chats.@Nullable Talk into;
    /** Whoever has been chosen so far. */
    private final List<String> chosen = new ArrayList<>();
    private final Field to = new Field(32);
    private final Page.Scroll scroll = new Page.Scroll();
    /** A name that's being looked up, and one that nobody has. */
    private @Nullable String wanted, unknown;

    /** @param along goes along with the first message */
    NewMessage(MessagesPage page, @Nullable Along along, boolean phones) {
        this(page, along, phones, null);
    }

    NewMessage(MessagesPage page, Chats.Talk into) {
        this(page, null, false, into);
    }

    private NewMessage(MessagesPage page, @Nullable Along along, boolean phones, Chats.@Nullable Talk into) {
        super(page);
        this.along = along;
        this.phones = phones;
        this.into = into;
    }

    boolean phones() {
        return phones;
    }

    @Override
    Field field() {
        return to;
    }

    @Override
    boolean key(KeyInput input) {
        if (phones || !to.focused) return false;
        if (input.key() == GLFW.GLFW_KEY_BACKSPACE && to.text.isEmpty() && !chosen.isEmpty()) {
            chosen.removeLast();
            return true;
        }
        if (!input.isEnter()) return to.key(input);
        if (to.text.isBlank() && picks()) {
            done();
            return true;
        }
        // The first one is who was meant.
        List<Someone> all = all();
        if (!all.isEmpty()) press(all.getFirst());
        else if (valid()) find();
        return true;
    }

    /** Whether several can be chosen by now, so a press doesn't open anything yet. */
    private boolean picks() {
        return into != null || !chosen.isEmpty();
    }

    private void press(Someone one) {
        if (picks()) pick(one.name);
        else choose(one.name);
    }

    private boolean can(String name) {
        return !name.equals(Chats.EVERYONE) && !Groups.is(name) && phone.chats.groups.can(name);
    }

    /** In or out again. */
    private void pick(String name) {
        if (chosen.remove(name)) return;
        int there = into == null ? 0 : into.group.members.size();
        if (!can(name) || there + chosen.size() >= Groups.OTHERS) return;
        chosen.add(name);
        to.set("", false);
        to.focused = true;
    }

    private void done() {
        if (chosen.isEmpty()) return;
        if (into != null) {
            phone.chats.groups.add(into, chosen);
            phone.back();
        } else if (chosen.size() == 1) choose(chosen.getFirst());
        else page.choose(phone.chats.groups.start(chosen), along);
    }

    @Override
    void slide(float by) {
        scroll.by(by);
    }

    private void choose(String name) {
        page.choose(phone.chats.talk(name), along);
    }

    /** @param here whether they're on this server */
    private record Someone(String name, String title, boolean here) {
    }

    /** Who they were a moment ago, and for what. */
    private List<Someone> before = List.of();
    private String asked = "";
    private long looked;

    private List<Someone> all() {
        long now = Util.getMeasuringTimeMs();
        if (now - looked > 500 || !asked.equals(to.text)) {
            looked = now;
            asked = to.text;
            before = look(asked);
        }
        return before;
    }

    private List<Someone> look(String text) {
        List<Someone> all = new ArrayList<>();
        String filter = phones ? "" : text.strip().toLowerCase(Locale.ROOT);
        List<String> with = phone.chats.everyone.phones();
        if (!phones && !picks()) {
            if ((along == null || along.photo == null) && Canvas.say("everyone").toLowerCase(Locale.ROOT).contains(filter)) all.add(new Someone(Chats.EVERYONE, Canvas.say("everyone"), true));
            phone.chats.all().stream().filter(talk -> talk.group != null && !talk.group.left && named(talk.group, filter)).limit(filter.isEmpty() ? GROUPS : 20)
                .forEach(talk -> all.add(new Someone(talk.name, Groups.title(talk.group), true)));
        }
        List<Someone> here = new ArrayList<>(), others = new ArrayList<>();
        for (PlayerListEntry one : Chats.others()) {
            String name = one.getProfile().name();
            if (!phones || with.contains(name)) here.add(new Someone(name, ContactsLink.title(name), true));
        }
        if (!phones) for (ContactsLink.Person one : phone.chats.contacts.all()) if (Chats.player(one.name()) == null) others.add(new Someone(one.name(), one.title(), false));
        for (List<Someone> some : List.of(here, others)) {
            if (into != null) some.removeIf(one -> into.group.member(null, one.name) != null);
            some.removeIf(one -> !one.name.toLowerCase(Locale.ROOT).contains(filter) && !one.title.toLowerCase(Locale.ROOT).contains(filter));
            some.sort(Comparator.comparing(Someone::title, String.CASE_INSENSITIVE_ORDER));
            all.addAll(some);
        }
        return all;
    }

    /** By what it's called, or by who's in it. */
    private static boolean named(Group group, String filter) {
        return Groups.title(group).toLowerCase(Locale.ROOT).contains(filter) || group.members.stream().anyMatch(one -> one.name().toLowerCase(Locale.ROOT).contains(filter) || Contacts.name(one.name()).toLowerCase(Locale.ROOT).contains(filter));
    }

    /** Whether it could be a player's name. */
    private boolean valid() {
        return to.text.strip().matches("\\w{3,16}");
    }

    /** Somebody who was never here before. */
    private void find() {
        String name = to.text.strip();
        if (name.equals(wanted)) return;
        wanted = name;
        unknown = null;
        phone.chats.far.find(name, found -> {
            if (!name.equals(wanted)) return;
            wanted = null;
            if (found == null) unknown = name;
            else if (picks()) pick(phone.chats.contacts.add(found, name).name());
            else choose(phone.chats.contacts.add(found, name).name());
        });
    }

    /** Where somebody who's been chosen is in the field at the top. */
    private record Chip(String name, String text, float x, int row, float wide) {
    }

    private List<Chip> chips(Canvas c, float after, float right) {
        List<Chip> all = new ArrayList<>();
        float x = after;
        int row = 0;
        for (String name : chosen) {
            String text = c.fit(ContactsLink.title(name), TEXT, 40);
            float wide = c.width(text) * TEXT + 6;
            if (x + wide > right && x > Canvas.X + 4) {
                x = Canvas.X + 4;
                row++;
            }
            all.add(new Chip(name, text, x, row, wide));
            x += wide + 1.4F;
        }
        return all;
    }

    @Override
    void draw(Canvas c) {
        c.back();
        List<Someone> all = all();
        float after = Canvas.X + 4 + c.width(Canvas.say("to")) * 0.45F + 1.5F, right = Canvas.RIGHT - (along == null ? 3 : 13);
        List<Chip> chips = chips(c, after, right);
        // What's being written goes on after the last one, if there's room for a name.
        Chip last = chips.isEmpty() ? null : chips.getLast();
        boolean below = last != null && right - last.x - last.wide < LEAST;
        int row = last == null ? 0 : last.row + (below ? 1 : 0), hidden = Math.max(0, row + 1 - ROWS);
        float write = last == null ? after - 3 : below ? Canvas.X : last.x + last.wide - 2, top = FIELD + 3.2F + Math.min(ROWS, row + 1) * CHIPS;
        float from = phones ? Canvas.LIST + 1 : top, y = from + 1 - scroll.at, start = y;
        c.clip(from, Canvas.BOTTOM);
        Boolean here = null;
        for (Someone one : all) {
            if (!phones && !one.name.equals(Chats.EVERYONE) && !Groups.is(one.name) && (here == null || here != one.here)) {
                here = one.here;
                c.bold(Canvas.say(one.here ? "on_server" : "contacts"), Canvas.X + 4, y + 2.4F, 0.36F, Canvas.SOFT);
                y += 7;
            }
            boolean can = !phones && can(one.name), on = chosen.contains(one.name);
            float line = y;
            if (!picks() || can) {
                boolean lit = c.lit(c.spot(Canvas.X, y, Canvas.WIDTH, ROW, () -> press(one)));
                if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, ROW, Canvas.FILL);
            }
            if (can) {
                float middle = Canvas.RIGHT - 7.5F;
                c.spot(middle - 6, y, 13.5F, ROW, () -> pick(one.name));
                if (on) {
                    c.disc(middle, line + ROW / 2, 3.3F, Canvas.BLUE);
                    c.mark(Canvas.Mark.CHECK, middle - 2, line + ROW / 2 - 2, 4, Canvas.WHITE);
                } else c.ring(middle, line + ROW / 2, 2.9F, 0.6F, 1, Canvas.FAINT);
            }
            float room = Canvas.WIDTH - (can ? 34 : 21);
            MessagesPage.avatar(c, one.name, Canvas.X + 4, y + 2, 9.5F);
            boolean named = !one.title.equals(one.name) && !one.name.equals(Chats.EVERYONE);
            c.tight(one.title, Canvas.X + 17, y + (named ? 2.7F : 5.2F), 0.46F, room, Canvas.INK);
            if (named) c.text(one.name, Canvas.X + 17, y + 7.8F, 0.36F, Canvas.SOFT);
            c.rect(Canvas.X + 17, y + ROW - 0.2F, Canvas.WIDTH - 17, 0.2F, Canvas.LINE);
            y += ROW;
        }
        String name = to.text.strip();
        if (!phones && phone.chats.far.able() && valid() && all.stream().noneMatch(one -> one.name.equalsIgnoreCase(name))) {
            boolean lit = c.lit(c.spot(Canvas.X, y, Canvas.WIDTH, ROW, this::find));
            if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, ROW, Canvas.FILL);
            c.disc(Canvas.X + 8.75F, y + 6.75F, 4.75F, Canvas.BLUE);
            c.mark(Canvas.Mark.ADD_PERSON, Canvas.X + 5.9F, y + 3.9F, 5.7F, Canvas.WHITE);
            String text = name.equals(unknown) ? Canvas.say("no_such_player") : Canvas.say(name.equals(wanted) ? "searching" : "add_name", name);
            c.text(c.fit(text, 0.46F, Canvas.WIDTH - 21), Canvas.X + 17, y + 5.2F, 0.46F, name.equals(unknown) ? Canvas.SOFT : Canvas.BLUE);
            y += ROW;
        } else if (all.isEmpty()) c.lines(Canvas.say(phones ? "no_phones" : name.isEmpty() ? "no_players" : "no_results"), 78, 0.5F, Canvas.SOFT);
        scroll.fit(y - start + Pose.HOME + 1, Canvas.BOTTOM - from);
        c.clip();
        c.title(Canvas.say(phones ? "everyone" : into != null ? "talks.add" : chosen.size() > 1 ? "talks.new" : "new_message"), phone::back);
        if (phones) return;
        if (!chosen.isEmpty()) c.titleButton(Canvas.Mark.CHECK, true, this::done);
        c.rect(Canvas.X, Canvas.LIST, Canvas.WIDTH, top - Canvas.LIST, Canvas.BACK);
        c.spot(Canvas.X, FIELD, Canvas.WIDTH, top - FIELD, () -> to.focused = true);
        c.clip(FIELD, top);
        float up = FIELD + 1.7F - hidden * CHIPS;
        c.text(Canvas.say("to"), Canvas.X + 4, up + 2.2F, 0.45F, Canvas.SOFT);
        for (Chip one : chips) {
            float at = up + one.row * CHIPS;
            boolean lit = one.row >= hidden && c.lit(c.spot(one.x, at, one.wide, CHIP, () -> pick(one.name)));
            c.box(one.x, at, one.wide, CHIP, CHIP / 2, lit ? 0x4D0A84FF : 0x290A84FF);
            c.text(one.text, one.x + 3, at + 2.3F, TEXT, Canvas.BLUE);
        }
        to.draw(c, write, up + row * CHIPS, right - write, CHIP, "", 0);
        c.clip();
        if (along != null && along.photo != null) {
            Photos.Shown small = phone.photos.small(along.photo);
            if (small != null) PhotosPage.picture(c, small, Canvas.RIGHT - 12, FIELD + 1, 8, 9, 2);
        } else if (along != null && along.pin != null) {
            Glimpse.draw(c, phone.atlas, along.pin, Canvas.RIGHT - 12, FIELD + 1, 8, 9, 2, 0.4F);
            MapsPage.pin(c, Canvas.RIGHT - 8, FIELD + 6.8F, 0.5F, Canvas.RED);
        }
        c.rect(Canvas.X, top - 0.25F, Canvas.WIDTH, 0.25F, Canvas.LINE);
    }
}
