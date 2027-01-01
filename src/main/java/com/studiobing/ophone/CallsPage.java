package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Calling somebody, everybody there is to call, and the calls there have been. */
final class CallsPage extends Page {
    private static final float ROW = 15.4F, SIDE = 4, BAR = Canvas.END - 13, HIGH = 12, INFO = 11;

    private enum Tab { FAVORITES, RECENTS, CONTACTS, VOICEMAIL }

    /** Calls with the same player right after each other are one line. */
    private record Recent(Calls.Past last, int count) {
    }

    private Tab tab = Tab.RECENTS;
    /** Whether somebody's being looked for, which is written where the tabs are. */
    private boolean looks;
    private final ContactsView view;
    private final MailView mail;
    private List<Recent> recents = List.of();
    private Calls.@Nullable Past newest;
    /** Whoever the player wanted to call before there was a browser to do it with, and whether with pictures. */
    private @Nullable String waits;
    private boolean video;
    private final Consent consent;

    CallsPage(Phone phone) {
        super(phone, App.CALLS);
        view = new ContactsView(phone);
        mail = new MailView(phone, scroll);
        consent = new Consent(phone);
    }

    @Override
    void opened() {
        phone.calls.looked();
        phone.notices.remove(App.CALLS);
        // Nobody has called yet, so there's nothing in the other list.
        if (phone.calls.past().isEmpty() && tab == Tab.RECENTS) tab = Tab.CONTACTS;
    }

    @Override
    void start(String how) {
        if (!how.equals("voicemail")) return;
        view.closed();
        while (view.back()) continue;
        choose(Tab.VOICEMAIL);
    }

    /** Goes to the voicemail and plays the first one. @return false if there's none */
    boolean listen() {
        start("voicemail");
        return mail.play();
    }

    /** Whether somebody looks at the list of voicemail, and sees by themselves that there's a new one. */
    boolean lists() {
        return mails() && !mail.inside();
    }

    /** Whether the voicemail is what the finger is on. */
    private boolean mails() {
        return tab == Tab.VOICEMAIL && !view.inside() && !looks;
    }

    @Override
    void closed() {
        view.closed();
        mail.rest();
        looks = false;
        waits = null;
        consent.close();
    }

    /** Asks for whatever a call still needs, or calls. */
    void call(String name, boolean video) {
        if (phone.calls.busy()) return;
        phone.beep.hangUp();
        this.video = video;
        String trouble = phone.calls.trouble();
        if (trouble != null && !trouble.equals("no_connection")) waits = name;
        else if (trouble == null && asks(name)) consent.calls(!phone.look().calls, strange(name), () -> call(name, video));
        else if (trouble == null && phone.chats.invites(name)) consent.ask(() -> call(name, video));
        else {
            phone.calls.call(name);
            if (!video && phone.calls.busy()) phone.calls.film();
        }
    }

    /** Picks up. The first time it says what that means. */
    void accept() {
        String name = phone.calls.name();
        if (!asks(name) || phone.calls.trouble() != null) phone.calls.accept();
        else consent.calls(!phone.look().calls, strange(name), phone.calls::accept);
    }

    /** Whether something has to be said before they talk, the first time and once more for the first one who isn't a contact. */
    boolean asks(String name) {
        return !phone.look().calls || !phone.look().callsUnknown && strange(name);
    }

    /** Whether somebody who isn't a contact would get to know where this computer is. */
    private boolean strange(String name) {
        return !Groups.is(name) && phone.contacts.of(name) == null && !phone.carrier.reaches(name);
    }

    /** Nothing but the call can be used while there's one. */
    private boolean calls() {
        return phone.calls.state() != Calls.State.NONE || phone.beep.on();
    }

    /** Whether something's in front of the lists. */
    private boolean covered() {
        return calls() || waits != null || consent.isOpen();
    }

    @Override
    boolean pale() {
        return super.pale() && !calls() && (waits != null || !view.colored());
    }

    @Override
    boolean paleBelow() {
        return super.pale() && !calls();
    }

    @Override
    boolean back() {
        if (consent.close()) return true;
        if (calls()) return false;
        if (waits != null) {
            waits = null;
            return true;
        }
        if (view.back()) {
            looks &= view.search.focused || !view.search.text.isEmpty() || view.colored();
            return true;
        }
        if (mails() && mail.back()) return true;
        if (!looks) return false;
        looks = false;
        return true;
    }

    @Override
    boolean typing() {
        return !covered() && view.typing();
    }

    @Override
    void type(String text) {
        view.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        return !covered() && view.key(input);
    }

    @Override
    boolean touches(Vector2f at) {
        return !covered() && (mails() ? mail.touches(at) : view.touches(at));
    }

    @Override
    void down(Vector2f at) {
        held = mails();
        if (held) mail.down(at);
        else view.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (held) mail.drag(at);
        else view.drag(at);
    }

    @Override
    void up(Vector2f at) {
        if (held) mail.up(at);
        else view.up(at);
    }

    /** Whether the finger went down on the voicemail. */
    private boolean held;

    /** The key at the end of a message, as on any telephone. */
    @Override
    boolean hears(String text) {
        if (!text.equals("#") || !phone.beep.on()) return false;
        phone.beep.hash();
        return true;
    }

    @Override
    void across(Vector2f at, double right) {
        view.across(at, right);
    }

    @Override
    void slide(float by) {
        if (covered() || mails() && mail.covers()) return;
        if (view.inside() || tab == Tab.CONTACTS) view.slide(by);
        else super.slide(by);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        return consent.isOpen() ? consent.sheet() : covered() ? null : mails() ? mail.sheet(from, down) : view.sheet(from, down);
    }

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        boolean rings = phone.calls.state() == Calls.State.RINGING;
        // Whoever called has given up.
        if (rung && !rings) consent.close();
        rung = rings;
        if (phone.beep.on() && !phone.calls.busy() && phone.beep.state() != Beep.State.ASKS) beep(c, seconds);
        else if (calls()) call(c);
        else if (waits != null) browser(c);
        else {
            view.draw(c, () -> tabs(c, seconds));
            if (mails()) mail.over(c, seconds);
        }
        consent.draw(c, seconds);
    }

    private boolean rung;

    private long drawn;

    /** Calls need the same browser as the websites. It calls by itself once that's there. */
    private void browser(Canvas c) {
        if (!Needs.there(phone)) {
            Needs.draw(c, phone, app, () -> waits = null);
            return;
        }
        c.back();
        c.icon(app, Canvas.MIDDLE - 14, 34, 28);
        String name = waits;
        waits = null;
        call(name, video);
    }

    private void tabs(Canvas c, float seconds) {
        c.back();
        if (tab == Tab.VOICEMAIL) {
            mail.draw(c, seconds, BAR);
            if (!mail.inside()) bar(c);
            return;
        }
        switch (tab) {
            case FAVORITES -> favorites(c);
            case RECENTS -> recents(c);
            default -> view.list(c, Canvas.LARGE, BAR - 1);
        }
        c.large(Canvas.say(key(tab)));
        if (tab == Tab.CONTACTS) c.titleButton(Canvas.Mark.PLUS, true, view::add);
        bar(c);
    }

    private static String key(Tab tab) {
        return switch (tab) {
            case FAVORITES -> "favorites";
            case RECENTS -> "recents";
            case CONTACTS -> "contacts";
            case VOICEMAIL -> "voicemail";
        };
    }

    private void choose(boolean contacts) {
        choose(contacts ? Tab.CONTACTS : Tab.RECENTS);
    }

    private void choose(Tab to) {
        if (tab == to) view.scroll.at = 0;
        mail.rest();
        tab = to;
        scroll.at = 0;
        looks = false;
        view.search.set("", false);
        view.search.focused = false;
    }

    private void bar(Canvas c) {
        c.fade(Canvas.X, BAR - 9, Canvas.WIDTH, Canvas.BOTTOM - BAR + 9, 0, Canvas.BACK & 0xFFFFFF, Canvas.BACK & 0xFFFFFF | 0xB8000000, Canvas.BACK & 0xFFFFFF | 0xF0000000);
        c.spot(Canvas.X, BAR, Canvas.WIDTH, Canvas.BOTTOM - BAR, () -> {
        });
        float wide = Math.min(Canvas.WIDTH - 6, Canvas.TABS), x = Canvas.MIDDLE - wide / 2, right = x + wide;
        if (looks) {
            ContactsPage.bar(c, view.search, x, BAR + 0.5F, wide - 13.5F, 11);
            c.glassMark(Canvas.Mark.CROSS, right - 5.5F, BAR + 6, 11, () -> choose(Tab.CONTACTS));
            return;
        }
        wide -= HIGH + 2;
        float part = wide / Tab.values().length, size = 0.28F;
        // All of them are as large as the longest one can be.
        for (Tab one : Tab.values()) size = Math.min(size, (part - 2.7F) / c.boldWidth(Canvas.say(key(one))));
        c.glass(x, BAR, wide, HIGH, HIGH / 2, Canvas.bar(false));
        for (Tab one : Tab.values()) {
            boolean on = tab == one, lit = c.lit(c.spot(x, BAR, part, HIGH, () -> choose(one)));
            if (on || lit) c.box(x + 0.5F, BAR + 0.6F, part - 1, HIGH - 1.2F, HIGH / 2 - 0.6F, (on ? 0x20000000 : 0x12000000) | Canvas.INK & 0xFFFFFF);
            int color = on ? Canvas.BLUE : Canvas.INK;
            c.mark(one == Tab.FAVORITES ? Canvas.Mark.STAR : one == Tab.RECENTS ? Canvas.Mark.CLOCK : one == Tab.CONTACTS ? Canvas.Mark.PERSON_CIRCLE : Canvas.Mark.VOICEMAIL, x + part / 2 - 2.6F, BAR + 1.5F, 5.2F, color);
            c.boldCentered(Canvas.say(key(one)), x + part / 2, BAR + 9.4F - size * 6.8F, size, color);
            int missed = one == Tab.RECENTS ? phone.calls.missed() : one == Tab.VOICEMAIL ? phone.voicemail.unheard() : 0;
            if (missed > 0) c.badge(missed, x + part - 1.4F, BAR + 0.5F, 0.27F);
            x += part;
        }
        x = right - HIGH;
        boolean lit = c.lit(c.spot(x, BAR, HIGH, HIGH, () -> {
            choose(Tab.CONTACTS);
            looks = view.search.focused = true;
        }));
        c.glass(x, BAR, HIGH, HIGH, HIGH / 2, Canvas.bar(lit));
        c.mark(Canvas.Mark.SEARCH, x + 3.2F, BAR + 3.2F, 5.6F, Canvas.INK);
    }

    private void favorites(Canvas c) {
        List<Contacts.Contact> all = phone.contacts.favorites();
        scroll.fit(all.size() * ROW + Canvas.BOTTOM - BAR + 3, Canvas.BOTTOM - Canvas.LARGE);
        c.clip(Canvas.LARGE, Canvas.BOTTOM);
        float y = Canvas.LARGE - scroll.at;
        for (Contacts.Contact one : all) {
            line(c, one.name, y);
            c.bold(c.boldFit(one.title(), 0.46F, Canvas.WIDTH - 20 - INFO), Canvas.X + 18, y + ROW / 2 - 1.6F, 0.46F, Canvas.INK);
            y += ROW;
        }
        c.clip();
        if (all.isEmpty()) c.lines(Canvas.say("no_favorites"), 80, 0.5F, Canvas.SOFT);
    }

    /** What's the same in both lists: whoever it is at the start, and the way to their card at the end. */
    private void line(Canvas c, String player, float y) {
        c.row(Canvas.X, y, Canvas.WIDTH, ROW, () -> phone.call(player));
        Contacts.face(c, player, Canvas.X + 4, y + ROW / 2 - 5.2F, 10.4F);
        float x = Canvas.RIGHT - 1.5F - INFO;
        boolean lit = c.lit(c.spot(x, y, INFO + 1.5F, ROW, () -> {
            if (Groups.of(player) != null) phone.talk(player);
            else if (!Groups.is(player)) view.show(phone.somebody(player));
        }));
        c.mark(Canvas.Mark.INFO, x + INFO / 2 - 2.8F, y + ROW / 2 - 2.8F, 5.6F, lit ? Canvas.INK : Canvas.BLUE);
        c.rect(Canvas.X + 18, y + ROW - 0.25F, Canvas.WIDTH - 18, 0.25F, Canvas.LINE);
    }

    private List<Recent> recents() {
        List<Calls.Past> all = phone.calls.past();
        Calls.Past first = all.isEmpty() ? null : all.getFirst();
        if (first == newest && first != null) return recents;
        newest = first;
        List<Recent> made = new ArrayList<>();
        for (Calls.Past one : all) {
            Recent before = made.isEmpty() ? null : made.getLast();
            if (before != null && before.last.name().equals(one.name()) && before.last.missed() == one.missed()) made.set(made.size() - 1, new Recent(before.last, before.count + 1));
            else made.add(new Recent(one, 1));
        }
        return recents = made;
    }

    private void recents(Canvas c) {
        List<Recent> all = recents();
        scroll.fit(all.size() * ROW + Canvas.BOTTOM - BAR + 3, Canvas.BOTTOM - Canvas.LARGE);
        c.clip(Canvas.LARGE, Canvas.BOTTOM);
        float y = Canvas.LARGE - scroll.at, size = 0.46F, small = 0.36F, left = Canvas.X + 18;
        for (Recent recent : all) {
            Calls.Past one = recent.last;
            line(c, one.name(), y);
            String many = recent.count > 1 ? " (" + recent.count + ")" : "";
            float end = Canvas.RIGHT - 1 - INFO, room = end - left - c.boldWidth(many) * size;
            String name = c.boldFit(Contacts.name(one.name()), size, room);
            c.bold(name + many, left, y + 3.1F, size, one.missed() ? Canvas.RED : Canvas.INK);
            c.mark(one.mine() ? Canvas.Mark.OUTGOING : Canvas.Mark.INCOMING, left - 0.4F, y + 8.5F, 3.8F, Canvas.SOFT);
            c.text(one.seconds() < 0 ? Canvas.say(one.mine() ? "no_answer" : "missed") : length(one.seconds()), left + 4.4F, y + 9.2F, small, Canvas.SOFT);
            c.right(Canvas.when(one.time()), end, y + 9.2F, small, Canvas.SOFT);
            y += ROW;
        }
        c.clip();
        if (all.isEmpty()) c.lines(Canvas.say("no_calls"), 80, 0.5F, Canvas.SOFT);
    }

    static String length(int seconds) {
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    /** Next to each other above the button that ends it. */
    private static final float ROW_Y = 105, BUTTON = 12.5F, SMALL = 19, SMALL_HIGH = 26.5F;

    /** Everybody sees each other: one other on all of the screen with the player in a corner, or all of them next to each other. */
    private void call(Canvas c) {
        Calls calls = phone.calls;
        Calls.State state = calls.state();
        boolean busy = calls.busy();
        phone.cameras.next();
        List<Calls.Other> there = state == Calls.State.TALKING ? calls.there() : List.of();
        // Everybody who had picked up in a group is gone again, and somebody else is still being called.
        boolean talking = !there.isEmpty(), many = there.size() > 1;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0xFF46586E, 0xFF14181F);
        if (many) all(c, there);
        else {
            Calls.Other other = talking ? there.getFirst() : null;
            // Until somebody answers, there's only the player to see.
            Calls.Shows large = talking ? other.seen() : calls.shown();
            GpuTextureView far = talking && large != Calls.Shows.NOTHING ? phone.cameras.far(other.name) : null;
            GpuTextureView picture = !busy || far != null ? null : talking ? phone.cameras.theirs(other.name, large, Canvas.WIDTH, Canvas.HEIGHT) : phone.cameras.mine(large, Canvas.WIDTH, Canvas.HEIGHT);
            if (far != null) fill(c, far, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0);
            else if (picture != null) c.film(picture, !talking && large == Calls.Shows.FRONT, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0);
            else {
                Contacts.face(c, talking ? other.name : calls.name(), Canvas.MIDDLE - 16, 54, 32);
                if (talking && large == Calls.Shows.NOTHING) c.label(Canvas.say("camera_off"), Canvas.MIDDLE, 91, 0.44F);
            }
            c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 46, 0, 0x88000000, 0x50000000, 0);
            c.fade(Canvas.X, 84, Canvas.WIDTH, Canvas.BOTTOM - 84, 0, 0, 0x60000000, 0x90000000);
        }

        if (talking) {
            float left = Canvas.X + 5, size = 0.6F;
            c.bold(c.boldFit(Contacts.name(calls.name()), size, Canvas.WIDTH - (many ? 10 : SMALL + 15)), left, Canvas.TOP + 3.5F, size, Canvas.WHITE);
            c.text(!many && there.getFirst().shaky() ? Canvas.say("reconnecting") : length(calls.seconds()), left, Canvas.TOP + 9.6F, 0.44F, 0xE0FFFFFF);
            if (!many) mine(c, Canvas.RIGHT - 4 - SMALL, Canvas.TOP + 3);
        } else {
            float size = 0.85F;
            String name = Contacts.name(calls.name());
            while (size > 0.4F && c.boldWidth(name) * size > Canvas.WIDTH - 8) size -= 0.1F;
            c.label(Canvas.say(switch (state) {
                case CALLING -> calls.joins() ? "joining" : "calling";
                case TALKING -> "calling";
                case RINGING -> "incoming_call";
                case CONNECTING -> "connecting";
                default -> calls.reason();
            }), Canvas.MIDDLE, 24, 0.5F);
            c.boldCentered(c.boldFit(name, size, Canvas.WIDTH - 6), Canvas.MIDDLE, 31, size, Canvas.WHITE);
        }

        // They'd wonder why nobody answers them.
        if (calls.silent()) c.label(Canvas.say("no_microphone"), Canvas.MIDDLE, 97, 0.4F);

        if (state == Calls.State.RINGING) {
            under(c, Canvas.Mark.HANG_UP, "decline", Canvas.X + 18, 122, Canvas.RED, calls::hangUp);
            under(c, Canvas.Mark.CALL, "accept", Canvas.RIGHT - 18, 122, Canvas.GREEN, this::accept);
        } else if (busy) {
            // At the side, where nobody can press them, they'd only be in the way.
            if (state == Calls.State.TALKING && phone.used()) {
                boolean muted = calls.muted(), off = calls.shown() == Calls.Shows.NOTHING;
                float step = (Canvas.WIDTH - 4) / 4F, at = Canvas.X + 2 + step / 2;
                c.glassButton(muted ? Canvas.Mark.MIC_OFF : Canvas.Mark.MIC, "mute", at, ROW_Y, BUTTON, muted, calls::mute);
                c.glassButton(off ? Canvas.Mark.VIDEO_OFF : Canvas.Mark.VIDEO, "camera", at + step, ROW_Y, BUTTON, off, calls::film);
                c.glassButton(Canvas.Mark.FLIP, "flip", at + 2 * step, ROW_Y, BUTTON, calls.shown() == Calls.Shows.BACK, calls::flip);
                c.glassButton(Canvas.Mark.CHAT, "message", at + 3 * step, ROW_Y, BUTTON, false, () -> phone.talk(calls.name()));
            }
            if (phone.used()) under(c, Canvas.Mark.HANG_UP, "end", Canvas.MIDDLE, 128, Canvas.RED, calls::hangUp);
        }
    }

    /** Nobody has picked up: what they say to that, and then what this player has to say. */
    private void beep(Canvas c, float seconds) {
        Beep beep = phone.beep;
        Beep.State state = beep.state();
        boolean records = state == Beep.State.RECORDS;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0xFF46586E, 0xFF14181F);
        float size = 0.85F;
        String name = Contacts.name(beep.name());
        while (size > 0.4F && c.boldWidth(name) * size > Canvas.WIDTH - 8) size -= 0.1F;
        c.label(Canvas.say(state == Beep.State.OVER ? beep.reason() : "voicemail"), Canvas.MIDDLE, 24, 0.5F);
        c.boldCentered(c.boldFit(name, size, Canvas.WIDTH - 6), Canvas.MIDDLE, 31, size, Canvas.WHITE);
        Contacts.face(c, beep.name(), Canvas.MIDDLE - 13, 46, 26);
        Levels levels = records ? phone.voices.hears() : null;
        if (levels != null) {
            phone.voices.recorder.seen();
            double now = phone.voices.seconds();
            flows += seconds;
            flows += (now - flows) * Math.min(1, seconds * 6);
            VoiceBar.wave(c, levels, flows, Canvas.MIDDLE - 24, Canvas.MIDDLE + 24, 86, 13, MemoLive.RED);
            String length = length((int) flows);
            float wide = c.boldWidth(length) * 0.5F;
            c.disc(Canvas.MIDDLE - wide / 2 - 1.6F, 99.2F, 1.3F, MemoLive.RED);
            c.bold(length, Canvas.MIDDLE - wide / 2 + 1.6F, 97.4F, 0.5F, Canvas.WHITE);
            if (phone.voices.silent()) c.label(Canvas.say("no_microphone_sound"), Canvas.MIDDLE, 104.5F, 0.38F);
        } else {
            flows = 0;
            if (state == Beep.State.WAITS) for (int i = 0; i < 3; i++) c.disc(Canvas.MIDDLE + (i - 1) * 4, 86, 1.1F, Canvas.mix(Canvas.WHITE, 0xFFFFFF, 0.35F - 0.3F * (float) Math.sin(Util.getMeasuringTimeMs() / 210.0 - i * 0.9)));
            else if (state != Beep.State.OVER && !beep.own()) c.lines(Canvas.say("greeting_text", name), 80, 0.5F, 0xF2FFFFFF);
            else if (state != Beep.State.OVER) MemoWave.whole(c, second -> phone.voices.player.tape() == null ? 0 : phone.voices.player.tape().loud(second), Math.max(1, phone.voices.player.tape() == null ? 1 : phone.voices.player.tape().seconds()),
                phone.voices.player.at(), Canvas.MIDDLE - 24, 80, 48, 12, Canvas.WHITE, 0x59FFFFFF);
        }
        if (state == Beep.State.OVER || !phone.used()) return;
        under(c, Canvas.Mark.HANG_UP, "end", Canvas.MIDDLE - 13, 122, Canvas.RED, beep::hangUp);
        float middle = Canvas.MIDDLE + 13, y = 122;
        boolean lit = c.lit(c.spot(middle - 9.5F, y - 1, 19, 26, beep::hash));
        c.glass(middle - 8.5F, y, 17, 17, 8.5F, lit ? 0x73FFFFFF : 0x40FFFFFF);
        c.boldCentered("#", middle, y + 4.6F, 1.1F, Canvas.WHITE);
        c.label(Canvas.say(records ? "done" : "skip"), middle, y + 19, 0.38F);
    }

    private double flows;

    /** A picture from another phone on all of its place, whatever its shape is. */
    static void fill(Canvas c, GpuTextureView picture, float x, float y, float wide, float high, float corner) {
        float width = picture.getWidth(0), height = picture.getHeight(0), shape = wide / high;
        float across = Math.min(1, height * shape / width) / 2, down = Math.min(1, width / shape / height) / 2;
        c.image(picture, FilterMode.LINEAR, x, y, wide, high, corner, 0.5F - across, 0.5F - down, 0.5F + across, 0.5F + down);
    }

    private static final float GAP = 1.4F, CORNER = 4;

    /** Next to each other and as large as there's room for. The player is the last one, and the first ones get the most room when it doesn't come out even. */
    private void all(Canvas c, List<Calls.Other> there) {
        int count = there.size() + 1, across = count > 8 ? 3 : 2, rows = (count + across - 1) / across;
        float left = Canvas.X + 2, top = Canvas.TOP + 15, wide = Canvas.WIDTH - 4, high = ((phone.used() ? ROW_Y - 3 : Canvas.END - 1) - top - GAP * (rows - 1)) / rows;
        for (int i = 0, row = 0; row < rows; row++) {
            int in = row == 0 ? count - (rows - 1) * across : across;
            float each = (wide - GAP * (in - 1)) / in, y = top + row * (high + GAP);
            for (int at = 0; at < in; at++, i++) {
                float x = left + at * (each + GAP);
                if (i < there.size()) one(c, there.get(i), x, y, each, high);
                else own(c, x, y, each, high, CORNER, phone.cameras.mine(phone.calls.shown(), each, high));
            }
        }
    }

    /** One of several. */
    private void one(Canvas c, Calls.Other who, float x, float y, float wide, float high) {
        if (who.speaking()) c.box(x - 0.8F, y - 0.8F, wide + 1.6F, high + 1.6F, CORNER + 0.8F, Canvas.WHITE);
        Calls.Shows shows = who.seen();
        GpuTextureView far = who.talks() && shows != Calls.Shows.NOTHING ? phone.cameras.far(who.name) : null;
        GpuTextureView picture = far != null || !who.talks() ? null : phone.cameras.theirs(who.name, shows, wide, high);
        if (far != null) fill(c, far, x, y, wide, high, CORNER);
        else if (picture != null) c.film(picture, false, x, y, wide, high, CORNER);
        else {
            float size = Math.min(wide, high) * 0.5F;
            c.fade(x, y, wide, high, CORNER, 0xFF4A4F5A, 0xFF2A2D34);
            Contacts.face(c, who.name, x + wide / 2 - size / 2, y + high / 2 - size / 2 - 1, size);
        }
        // Too small to read when the phone's at the side.
        if (phone.used()) {
            c.fade(x, y + high - 9, wide, 9, CORNER, 0, 0x80000000);
            float at = x + 2.4F, line = y + high - 5;
            if (who.muted()) {
                c.mark(Canvas.Mark.MIC_OFF, at - 0.6F, line - 0.7F, 4, Canvas.WHITE);
                at += 3.8F;
            }
            String say = !who.talks() ? Canvas.say("connecting") : who.shaky() ? Canvas.say("reconnecting") : Contacts.name(who.name);
            c.bold(c.boldFit(say, 0.34F, x + wide - at - 2), at, line, 0.34F, Canvas.WHITE);
        }
        c.rim(x, y, wide, high, CORNER, 0.35F);
    }

    private void mine(Canvas c, float x, float y) {
        own(c, x, y, SMALL, SMALL_HIGH, 4, phone.cameras.mine(phone.calls.shown()));
    }

    /** What the others see. */
    private void own(Canvas c, float x, float y, float wide, float high, float corner, @Nullable GpuTextureView picture) {
        if (picture != null) c.film(picture, phone.calls.shown() == Calls.Shows.FRONT, x, y, wide, high, corner);
        else {
            c.box(x, y, wide, high, corner, 0xFF2A2D34);
            c.mark(Canvas.Mark.VIDEO_OFF, x + wide / 2 - 3.5F, y + high / 2 - 3.5F, 7, Canvas.SOFT);
        }
        c.rim(x, y, wide, high, corner, 0.5F);
    }

    private static void under(Canvas c, Canvas.Mark mark, String key, float middle, float y, int color, Runnable action) {
        c.round(mark, middle, y, 17, color, Canvas.WHITE, action);
        c.label(Canvas.say(key), middle, y + 19, 0.38F);
    }
}
