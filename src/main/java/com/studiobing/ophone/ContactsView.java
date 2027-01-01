package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Everybody in the address book, and the way to somebody's card and back. It's the whole Contacts app, and one part of the Phone app. In Messages it's the same for
 * all players with a phone.
 */
final class ContactsView {
    private static final float ROW = 12.6F, HEAD = 6.4F, ME = 18, INDEX = 5, LEFT = Canvas.X + 4, FACE = 8.4F, NAME = LEFT + FACE + 3.4F, TEXT = 0.45F;
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#";
    /** How often it looks who's on the server. */
    private static final int LOOK = 1000;

    private record Section(char letter, List<Contacts.Contact> who) {
    }

    private final Phone phone;
    /** Or null for the address book. */
    private final @Nullable Roster players;
    final Page.Scroll scroll = new Page.Scroll();
    final Field search = new Field(24);
    private final ContactCard card;
    private final ContactForm form;
    private Contacts.@Nullable Contact open, left;
    private final Slide slide = new Slide();
    private final PeopleRow near = new PeopleRow();
    private List<String> here = List.of();
    private long looked = -LOOK;

    private List<Section> sections = List.of();
    private List<String> others = List.of();
    /** What the sections were made of. */
    private @Nullable Object madeOf;
    private String madeFor = "";
    /** Where they start in the list, to jump there. */
    private final float[] places = new float[LETTERS.length()];
    private float indexY = -999, indexStep = 1;
    private boolean jumps, pushes;
    private long drawn;

    ContactsView(Phone phone) {
        this(phone, null);
    }

    ContactsView(Phone phone, @Nullable Roster players) {
        this.phone = phone;
        this.players = players;
        card = new ContactCard(phone, this);
        form = new ContactForm(phone, this);
    }

    // ---------------------------------------------------------------- getting around

    void show(Contacts.Contact who) {
        if (open == who) return;
        // From one card to another there's nothing to go back to.
        if (open == null) slide.go(true);
        left = null;
        open = who;
        search.focused = false;
        card.rest();
        card.scroll.at = 0;
    }

    /** Right away, for whoever comes from somewhere else. */
    void jump(Contacts.Contact who) {
        form.close();
        open = null;
        show(who);
        slide.stop();
    }

    void add() {
        search.focused = false;
        form.edit(null);
    }

    void edit(Contacts.Contact who) {
        form.edit(who);
    }

    void create(Contacts.Contact who) {
        form.create(who);
    }

    /** Whether there's a card with its own color at the top. */
    boolean colored() {
        return open != null;
    }

    /** Whether there's more than the list, which the finger moves then. */
    boolean inside() {
        return open != null || form.covers();
    }

    boolean back() {
        if (form.back()) return true;
        if (form.isOpen()) form.close();
        else if (open != null) {
            if (card.back()) return true;
            left = open;
            open = null;
            slide.go(false);
        } else if (search.focused || !search.text.isEmpty()) {
            search.set("", false);
            search.focused = false;
        } else return false;
        return true;
    }

    void closed() {
        search.focused = false;
        form.close();
        card.rest();
    }

    /** Players who are on the same server, first the ones who are contacts. From the list of all players, a card can only go to other phones. */
    List<String> here() {
        if (players != null) return phone.chats.phones.here();
        long now = Util.getMeasuringTimeMs();
        if (now - looked > LOOK) {
            looked = now;
            here = Chats.others().stream().map(one -> one.getProfile().name()).filter(one -> !phone.contacts.blocks(one))
                .sorted(Comparator.comparing((String one) -> phone.contacts.of(one) == null)).toList();
        }
        return here;
    }

    // ---------------------------------------------------------------- the finger and the keys

    boolean typing() {
        return form.isOpen() ? form.typing() : open == null && search.focused;
    }

    void type(String text) {
        if (form.isOpen()) form.type(text);
        else {
            search.type(text);
            scroll.at = 0;
        }
    }

    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (form.isOpen()) form.key(input);
        else if (input.isEnter()) search.focused = false;
        else search.key(input);
        return true;
    }

    boolean touches(Vector2f at) {
        if (form.covers()) return form.touches();
        if (open != null) return card.touches(at);
        return near.has(at) && at.x < Canvas.RIGHT - INDEX || at.x > Canvas.RIGHT - INDEX && at.y >= indexY && at.y < indexY + LETTERS.length() * indexStep;
    }

    void down(Vector2f at) {
        if (form.covers()) {
            form.down(at);
            return;
        }
        if (open != null) {
            card.down(at);
            return;
        }
        pushes = near.has(at) && at.x < Canvas.RIGHT - INDEX;
        jumps = !pushes;
        if (pushes) near.down(at);
        else jump(at);
    }

    void drag(Vector2f at) {
        if (form.covers()) form.drag(at);
        else if (open != null) card.drag(at);
        else if (pushes) near.drag(at);
        else if (jumps) jump(at);
    }

    void up(Vector2f at) {
        if (form.covers()) return;
        if (open != null) card.up(at, open);
        else if (pushes) {
            String who = near.up(at);
            if (who != null) show(phone.contacts.anybody(who));
        }
        pushes = jumps = false;
    }

    private void jump(Vector2f at) {
        int i = Within.of((int) ((at.y - indexY) / indexStep), 0, LETTERS.length() - 1);
        scroll.at = Within.of(places[i], 0, scroll.most);
    }

    void across(Vector2f at, double right) {
        if (near.has(at)) near.by((float) right * 14);
    }

    void slide(float by) {
        if (form.covers()) form.slide(by);
        else if (open != null) card.slide(by);
        else scroll.by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return form.covers() ? form.sheet(from, down) : open != null ? card.sheet(from, down) : null;
    }

    // ---------------------------------------------------------------- drawing

    /** @param root what's there without a card */
    void draw(Canvas c, Runnable root) {
        long now = System.nanoTime();
        float seconds = Math.min((now - drawn) / 1e9F, 0.1F);
        drawn = now;
        near.gone();
        indexY = -999;
        phone.stripeShown = slide.moves() ? slide.depth() : 1;
        if (slide.moves()) {
            Contacts.Contact who = open == null ? left : open;
            Runnable one = () -> card.draw(c, who, seconds);
            slide.draw(c, open == null ? one : root, open == null ? root : one);
        } else if (open != null) card.draw(c, open, seconds);
        else root.run();
        form.draw(c, seconds);
    }

    private void make() {
        String text = search.text.strip().toLowerCase(Locale.ROOT);
        List<Contacts.Contact> all = players == null ? phone.contacts.all() : players.all();
        if (all == madeOf && text.equals(madeFor)) return;
        madeOf = all;
        madeFor = text;
        List<Section> made = new ArrayList<>();
        for (int i = 0; i < LETTERS.length(); i++) {
            char letter = LETTERS.charAt(i);
            List<Contacts.Contact> who = all.stream().filter(one -> letter(one.title()) == letter && (text.isEmpty() || has(one, text))).toList();
            if (!who.isEmpty()) made.add(new Section(letter, who));
        }
        sections = made;
    }

    private static boolean has(Contacts.Contact who, String text) {
        return who.name.toLowerCase(Locale.ROOT).contains(text) || who.nickname.toLowerCase(Locale.ROOT).contains(text);
    }

    /** What it's sorted under, where letters with accents are with the ones without. */
    private static char letter(String title) {
        String plain = Normalizer.normalize(title.substring(0, Math.min(2, title.length())), Normalizer.Form.NFD).toUpperCase(Locale.ROOT);
        char first = plain.isEmpty() ? '#' : plain.charAt(0);
        return first >= 'A' && first <= 'Z' ? first : '#';
    }

    /**
     * The list on its own.
     *
     * @param to where whatever is over it at the bottom starts
     */
    void list(Canvas c, float from, float to) {
        make();
        boolean looks = !madeFor.isEmpty();
        // Something's written, so whoever isn't a contact but here can be meant too.
        others = looks && players == null ? here().stream().filter(one -> phone.contacts.of(one) == null && one.toLowerCase(Locale.ROOT).contains(madeFor)).toList() : List.of();
        c.clip(from, Canvas.BOTTOM);
        float y = from - scroll.at, first = y;
        if (!looks) {
            if (players == null) y = me(c, y);
            if (players == null && !here().isEmpty()) {
                y += 3.4F;
                c.bold(Canvas.say("here_now"), LEFT, y, 0.36F, Canvas.SOFT);
                near.draw(c, here(), y + 5.4F, sections.isEmpty() ? Canvas.RIGHT : Canvas.RIGHT - INDEX, Canvas.BACK);
                y += 5.4F + PeopleRow.HIGH + 0.6F;
            }
        }
        int at = 0;
        for (Section section : sections) {
            while (at < LETTERS.indexOf(section.letter) + 1) places[at++] = y - first;
            // While looking for somebody, the letters would only be in the way.
            float top = looks ? 0 : HEAD, end = y + top + section.who.size() * ROW;
            if (end > from && y < Canvas.BOTTOM) {
                float line = y + top;
                for (Contacts.Contact one : section.who) {
                    if (line + ROW > from && line < Canvas.BOTTOM) row(c, one, line, line > (looks ? first : y + top));
                    line += ROW;
                }
                // Its letter stays at the top until the next one pushes it away.
                float head = Math.min(Math.max(y, from), end - HEAD);
                if (!looks) {
                    c.rect(Canvas.X, head, Canvas.WIDTH, HEAD, Canvas.BACK);
                    c.bold(String.valueOf(section.letter), LEFT, head + 1.9F, 0.38F, Canvas.SOFT);
                    c.rect(LEFT, head + HEAD - 0.24F, Canvas.RIGHT - INDEX - LEFT, 0.24F, Canvas.LINE);
                    // Under it, a row can't be pressed.
                    c.spot(Canvas.X, head, Canvas.WIDTH - INDEX, HEAD, () -> {
                    });
                }
            }
            y = end;
        }
        while (at < places.length) places[at++] = y - first;
        if (!others.isEmpty()) {
            y += 2;
            c.bold(Canvas.say("here_now"), LEFT, y + 1.6F, 0.36F, Canvas.SOFT);
            y += HEAD;
            for (String one : others) {
                row(c, phone.contacts.anybody(one), y, one != others.getFirst());
                y += ROW;
            }
        }
        if (sections.isEmpty() && others.isEmpty()) c.lines(Canvas.say(looks ? "no_results" : players == null ? "no_contacts" : players.seeks() ? "searching" : "no_other_players"), looks ? 74 : Math.max(y + 20, 84 - scroll.at), 0.5F, Canvas.SOFT);
        else if (!looks) {
            int count = players == null ? phone.contacts.all().size() : players.all().size();
            String what = players == null ? "contact" : "player";
            c.centered(count == 1 ? Canvas.say("one_" + what) : Canvas.say("many_" + what + "s", count), Canvas.MIDDLE, y + 4.5F, 0.42F, Canvas.SOFT);
            y += 12;
        }
        scroll.fit(y - first + Canvas.BOTTOM - to + 3, Canvas.BOTTOM - from);
        c.clip();
        if (!looks && !sections.isEmpty()) index(c, from + 2, to - 3);
    }

    /** The letters at the side. */
    private void index(Canvas c, float from, float to) {
        indexStep = Math.min(3.7F, (to - from) / LETTERS.length());
        indexY = (from + to - indexStep * LETTERS.length()) / 2;
        for (int i = 0; i < LETTERS.length(); i++) c.boldCentered(LETTERS.substring(i, i + 1), Canvas.RIGHT - 2.7F, indexY + i * indexStep + indexStep / 2 - 1.1F, 0.28F, Canvas.BLUE);
    }

    private float me(Canvas c, float y) {
        Contacts.Contact me = phone.contacts.me();
        boolean lit = c.lit(c.spot(Canvas.X, y, Canvas.WIDTH, ME, () -> show(me)));
        if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, ME, Canvas.FILL);
        phone.contacts.faces.portrait(c, me, LEFT, y + 2.6F, 12.8F);
        c.bold(c.boldFit(me.title(), 0.5F, Canvas.WIDTH - 28), LEFT + 16, y + 4.4F, 0.5F, Canvas.INK);
        c.text(Canvas.say("my_contact"), LEFT + 16, y + 10.2F, 0.38F, Canvas.SOFT);
        c.rect(LEFT, y + ME - 0.12F, Canvas.RIGHT - INDEX - LEFT, 0.24F, Canvas.LINE);
        return y + ME;
    }

    private void row(Canvas c, Contacts.Contact who, float y, boolean line) {
        // What somebody says they're called is only looked up once it can be seen.
        if (players != null && who.uuid != null) phone.chats.far.check(who.uuid);
        boolean lit = c.lit(c.spot(Canvas.X, y, Canvas.WIDTH - INDEX, ROW, () -> show(who)));
        if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, ROW, Canvas.FILL);
        if (line) c.rect(NAME, y - 0.12F, Canvas.RIGHT - INDEX - NAME, 0.24F, Canvas.LINE);
        phone.contacts.faces.portrait(c, who, LEFT, y + (ROW - FACE) / 2, FACE);
        c.text(c.fit(who.title(), TEXT, Canvas.RIGHT - INDEX - 2 - NAME), NAME, y + ROW / 2 - 1.55F, TEXT, Canvas.INK);
    }
}
