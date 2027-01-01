package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The part of the Phone app with everybody's voicemail. One of them is open, with everything to listen to it and to answer. Behind the button at the top is
 * what others hear before they leave one.
 */
final class MailView {
    private static final float ROW = 15.4F, FACE = 10.4F, LEFT = Canvas.X + 18, SIDE = 4, TEXT = 0.4F, LINE = 4.3F, REVEAL = 15, SHEET = 56;
    /** What an open one has below its name: the line with the knob, and the buttons. */
    private static final float SLIDES = 12, BUTTONS = 14;

    private record Row(Voicemail.Mail mail, float y, float high) {
    }

    private enum Grab { NONE, LIST, ROW, SLIDER }

    private final Phone phone;
    private final Voicemail voicemail;
    private final Page.Scroll scroll;
    private final List<Row> rows = new ArrayList<>();
    private Voicemail.@Nullable Mail open, shut, swiped;
    /** How far the open one and the one before are open. */
    private float grown, shrinks, slid;
    /** Whether it's the ones that were thrown away. */
    private boolean bin;
    private boolean greets, sure, records;
    private final Pull sheet = new Pull(), asks = new Pull();
    private final Slider slider = new Slider();
    private Grab grab = Grab.NONE;
    private boolean moved, goesOn;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private double flows;

    MailView(Phone phone, Page.Scroll scroll) {
        this.phone = phone;
        this.voicemail = phone.voicemail;
        this.scroll = scroll;
    }

    // ---------------------------------------------------------------- getting around

    /** Whether something of it is in front of the tabs. */
    boolean covers() {
        return greets || sure || sheet.part > 0 || asks.part > 0;
    }

    /** Whether it isn't the list with the tabs below it. */
    boolean inside() {
        return bin;
    }

    void rest() {
        closeSheet();
        sheet.part = asks.part = 0;
        sure = bin = false;
        select(null);
        shut = swiped = null;
        grab = Grab.NONE;
    }

    boolean back() {
        if (sure) sure = false;
        else if (greets) closeSheet();
        else if (open != null) select(null);
        else if (bin) go(false);
        else return false;
        swiped = null;
        return true;
    }

    private void go(boolean bin) {
        select(null);
        shut = swiped = null;
        this.bin = bin;
        scroll.at = 0;
    }

    private void select(Voicemail.@Nullable Mail mail) {
        if (mail == open) return;
        if (open != null && open.shot.file != null && phone.voices.has(voicemail.file(open))) phone.voices.unload();
        shut = open;
        shrinks = grown;
        grown = 0;
        open = mail;
    }

    /** The newest one that nobody has heard, or the newest at all. @return false if there's none */
    boolean play() {
        List<Voicemail.Mail> all = voicemail.all();
        if (all.isEmpty()) return false;
        go(false);
        select(all.stream().filter(mail -> !mail.shot.heard).findFirst().orElse(all.getFirst()));
        if (open.shot.file == null || !phone.voices.plays(voicemail.file(open))) voicemail.toggle(open);
        return true;
    }

    // ---------------------------------------------------------------- the finger

    boolean touches(Vector2f at) {
        return !covers() && at.y >= (bin ? Canvas.LIST : Canvas.LARGE);
    }

    private @Nullable Row row(Vector2f at) {
        for (Row row : rows) if (at.y >= row.y && at.y < row.y + row.high) return row;
        return null;
    }

    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        moved = false;
        grab = Grab.LIST;
        if (open == null || open.shot.file == null || !slider.has(at)) return;
        grab = Grab.SLIDER;
        goesOn = phone.voices.plays(voicemail.file(open));
        if (goesOn) phone.voices.player.pause();
        seek(slider.grab(at, part(open)));
    }

    private float part(Voicemail.Mail mail) {
        return (float) Within.of(phone.voices.at(voicemail.file(mail)) / Math.max(1, mail.shot.seconds), 0, 1);
    }

    private void seek(float part) {
        phone.voices.seek(voicemail.file(open), part * open.shot.seconds);
    }

    void drag(Vector2f at) {
        if (!moved && at.distance(start) > 2.5F) {
            moved = true;
            Row row = row(start);
            if (grab == Grab.LIST && row != null && row.mail != open && Math.abs(at.x - start.x) > Math.abs(at.y - start.y)) {
                grab = Grab.ROW;
                if (swiped != row.mail) slid = 0;
                swiped = row.mail;
            }
        }
        switch (grab) {
            case SLIDER -> seek(slider.to(at));
            case ROW -> slid = Within.of(slid + at.x - last.x, -Canvas.WIDTH, 0);
            case LIST -> {
                if (moved) scroll.by(last.y - at.y);
            }
            default -> {
            }
        }
        last.set(at);
    }

    void up(Vector2f at) {
        Grab was = grab;
        grab = Grab.NONE;
        switch (was) {
            case SLIDER -> {
                slider.let();
                if (goesOn && open != null) phone.voices.play(voicemail.file(open), null);
            }
            case ROW -> {
                // All the way is the same as pressing it.
                if (slid < -Canvas.WIDTH * 0.55F) delete(swiped);
                else if (slid > -REVEAL * 0.5F) swiped = null;
                else slid = -REVEAL;
            }
            case LIST -> {
                if (!moved) tap(at);
            }
            default -> {
            }
        }
    }

    private void tap(Vector2f at) {
        Row row = row(at);
        if (swiped != null) {
            if (row != null && row.mail == swiped && at.x > Canvas.RIGHT + slid) delete(swiped);
            swiped = null;
            return;
        }
        if (row == null) return;
        if (row.mail != open) select(row.mail);
        else if (at.y < row.y + ROW) select(null);
    }

    private void delete(Voicemail.@Nullable Mail mail) {
        if (mail == null) return;
        swiped = null;
        if (open == mail) {
            open = null;
            grown = 0;
        }
        if (bin) voicemail.forget(mail);
        else voicemail.delete(mail);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (!greets || sure) return null;
        return down > 0 && from.y > SHEET ? Page.sheet(sheet, Canvas.BOTTOM - SHEET, on -> {
            if (!on) closeSheet();
        }) : null;
    }

    // ---------------------------------------------------------------- the list

    /** @param to where whatever is over it at the bottom starts */
    void draw(Canvas c, float seconds, float to) {
        grown = Phone.toward(grown, open == null ? 0 : 1, seconds * 15);
        shrinks = Phone.toward(shrinks, 0, seconds * 15);
        if (shrinks == 0) shut = null;
        List<Voicemail.Mail> all = bin ? voicemail.deleted() : voicemail.all();
        if (open != null && !all.contains(open)) open = null;
        rows.clear();
        slider.gone();
        float from = bin ? Canvas.LIST + 1 : Canvas.LARGE, y = from - scroll.at;
        c.clip(from, Canvas.BOTTOM);
        for (Voicemail.Mail mail : all) {
            List<net.minecraft.text.OrderedText> words = mail == open || mail == shut ? words(c, mail) : List.of();
            float part = mail == open ? grown : mail == shut ? shrinks : 0, high = ROW + part * (SLIDES + BUTTONS + (words.isEmpty() ? 0 : words.size() * LINE + 3.5F));
            rows.add(new Row(mail, y, high));
            if (y < Canvas.BOTTOM && y + high > from) row(c, mail, words, y, high, part, from);
            y += high;
        }
        int gone = bin ? 0 : voicemail.deleted().size();
        if (gone > 0) {
            c.row(Canvas.X, y, Canvas.WIDTH, 12, () -> go(true));
            c.text(Canvas.say("recently_deleted"), Canvas.X + SIDE + 1, y + 4.5F, 0.43F, Canvas.INK);
            c.right(String.valueOf(gone), Canvas.RIGHT - 8.5F, y + 4.6F, 0.4F, Canvas.SOFT);
            c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - 7.5F, y + 4, 4, Canvas.FAINT);
            y += 12;
        }
        c.clip();
        scroll.fit(y + scroll.at - from + (bin ? 6 : Canvas.BOTTOM - to + 3), Canvas.BOTTOM - from);
        if (all.isEmpty()) c.lines(Canvas.say(phone.look().voicemail || bin ? "no_voicemail_yet" : "voicemail_off"), 80, 0.5F, Canvas.SOFT);
        if (bin) {
            c.title(Canvas.say("recently_deleted"), () -> go(false));
            if (!all.isEmpty()) c.titleButton(Canvas.Mark.TRASH, true, () -> sure = true);
            return;
        }
        c.large(Canvas.say("voicemail"));
        String say = Canvas.say("greeting");
        float wide = c.boldWidth(say) * 0.36F + 5, x = Canvas.RIGHT - 3.4F - wide, top = Canvas.TOP + 2.6F;
        boolean lit = c.lit(c.spot(x - 1, top - 2, wide + 4, 11, () -> greets = true));
        c.glass(x, top, wide, 7, 3.5F, Canvas.bar(lit));
        c.boldCentered(say, x + wide / 2, top + 2.3F, 0.36F, Canvas.BLUE);
    }

    private List<net.minecraft.text.OrderedText> words(Canvas c, Voicemail.Mail mail) {
        voicemail.understand(mail);
        String said = mail.shot.said;
        return said == null || said.isEmpty() ? List.of() : c.wrap(said, TEXT, Canvas.WIDTH - 2 * SIDE - 2);
    }

    private static int fade(int color, float part) {
        return Math.round((color >>> 24) * Math.clamp(part, 0, 1)) << 24 | color & 0xFFFFFF;
    }

    private void row(Canvas c, Voicemail.Mail mail, List<net.minecraft.text.OrderedText> words, float y, float high, float part, float from) {
        float by = mail == swiped ? slid : 0, size = 0.46F, small = 0.36F, right = Canvas.RIGHT - SIDE;
        boolean lit = part == 0 && swiped == null && grab == Grab.NONE && !covers() && c.mouse != null && c.mouse.y >= Math.max(y, from) && c.mouse.y < y + high && c.mouse.y < Canvas.END - 14 && c.mouse.x >= Canvas.X && c.mouse.x < Canvas.RIGHT;
        if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, high, Canvas.isDark() ? 0xFF1C1C1E : 0xFFEFEFF2);
        if (by < 0) {
            c.rect(Canvas.RIGHT + by, y, -by, high, Canvas.RED);
            float mark = 6.4F, x = Math.max(Canvas.RIGHT + by + (Math.min(-by, REVEAL) - mark) / 2, Canvas.RIGHT + by);
            if (-by > mark) c.mark(Canvas.Mark.TRASH, x, y + (high - mark) / 2, mark, Canvas.WHITE);
        }
        c.sides(Canvas.X, Canvas.RIGHT + by);
        Contacts.face(c, mail.name, Canvas.X + 4.6F + by, y + ROW / 2 - FACE / 2, FACE);
        if (!mail.shot.heard) c.disc(Canvas.X + 2.4F + by, y + ROW / 2, 1.1F, Canvas.BLUE);
        String when = Canvas.when(mail.time);
        float room = right - LEFT - c.width(when) * small - 2;
        c.bold(c.boldFit(Contacts.name(mail.name), size, room), LEFT + by, y + 3.3F, size, Canvas.INK);
        c.right(when, right + by, y + 3.9F, small, Canvas.SOFT);
        c.text(mail.shot.gone ? Canvas.say("not_loaded") : CallsPage.length(mail.shot.seconds), LEFT + by, y + 9.2F, small, Canvas.SOFT);
        if (bin) c.right(Canvas.say("days_left", Voicemail.left(mail)), right + by, y + 9.2F, small, Canvas.SOFT);
        c.sides(Canvas.X, Canvas.RIGHT);
        if (part > 0) {
            c.clip(Math.max(from, y), Math.min(Canvas.BOTTOM, y + high));
            inside(c, mail, words, y + ROW, part);
            c.clip(from, Canvas.BOTTOM);
        }
        c.rect(LEFT, y + high - 0.25F, Canvas.RIGHT - LEFT, 0.25F, Canvas.LINE);
    }

    private void inside(Canvas c, Voicemail.Mail mail, List<net.minecraft.text.OrderedText> words, float y, float part) {
        int spots = c.spots.size(), soft = fade(Canvas.SOFT, part);
        float left = Canvas.X + SIDE + 1, right = Canvas.RIGHT - SIDE - 1;
        for (int i = 0; i < words.size(); i++) c.text(words.get(i), left, y + 0.6F + i * LINE, TEXT, fade(Canvas.INK, part));
        if (!words.isEmpty()) y += words.size() * LINE + 3.5F;
        boolean there = mail.shot.file != null;
        double at = there ? phone.voices.at(voicemail.file(mail)) : 0, length = Math.max(1, mail.shot.seconds);
        if (part > 0.6F && mail == open) slider.draw(c, left, y + 2.6F, right - left, there ? part(mail) : 0, Canvas.BLUE);
        c.text(CallsPage.length((int) at), left, y + 6.4F, 0.32F, soft);
        c.right("-" + CallsPage.length((int) Math.round(Math.max(0, length - at))), right, y + 6.4F, 0.32F, soft);
        float middle = y + SLIDES + 5.2F, step = (right - left - 10) / 3, x = left + 5;
        if (!there && !mail.shot.gone) for (int i = 0; i < 3; i++) c.disc(x + (i - 1) * 2.2F, middle, 0.7F, soft);
        else button(c, mail.shot.gone ? Canvas.Mark.RELOAD : phone.voices.plays(there ? voicemail.file(mail) : null) ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, x, middle, Canvas.BLUE, part, () -> voicemail.toggle(mail));
        if (bin) button(c, Canvas.Mark.UNDO, x + 2 * step, middle, Canvas.BLUE, part, () -> {
            select(null);
            voicemail.recover(mail);
        });
        else {
            button(c, Canvas.Mark.CHAT, x + step, middle, Canvas.BLUE, part, () -> phone.talk(mail.name));
            button(c, Canvas.Mark.CALL, x + 2 * step, middle, Canvas.BLUE, part, () -> phone.call(mail.name));
        }
        button(c, Canvas.Mark.TRASH, x + 3 * step, middle, Canvas.RED, part, () -> delete(mail));
        // Whatever is still on its way in or out can't be pressed yet.
        if (mail != open || part < 0.9F) while (c.spots.size() > spots) c.spots.removeLast();
    }

    private static void button(Canvas c, Canvas.Mark mark, float x, float y, int color, float part, Runnable action) {
        boolean lit = c.lit(c.spot(x - 6, y - 6, 12, 12, action));
        c.disc(x, y, 5, fade(lit ? Canvas.GRAY : Canvas.FILL, part));
        c.mark(mark, x - 2.9F, y - 2.9F, 5.8F, fade(color, part));
    }

    // ---------------------------------------------------------------- what others hear

    private void closeSheet() {
        greets = false;
        if (records) phone.voices.drop();
        records = false;
        Media.Shot greeting = voicemail.greeting();
        if (greeting != null && phone.voices.has(voicemail.media.file(greeting.file))) phone.voices.unload();
    }

    private void record() {
        phone.speaks(App.CALLS, () -> {
            flows = 0;
            phone.voices.record(Packed.GREETING, take -> {
                boolean wanted = records;
                records = false;
                if (take != null && wanted) voicemail.greet(take);
                else if (take != null) phone.voices.delete(take.file());
            });
            records = phone.voices.recorder.on();
        }, () -> {
        });
    }

    /** What's in front of everything else in the app. */
    void over(Canvas c, float seconds) {
        sheet.go(greets, seconds * 15);
        asks.go(sure, seconds * 15);
        if (greets || sheet.part > 0) Sheets.draw(c, sheet.part, SHEET, this::closeSheet, () -> greeting(c, seconds));
        Sheets.choose(c, asks.part, "", () -> sure = false, List.of(new Sheets.Choice(Canvas.say("delete_all"), Canvas.RED, () -> {
            sure = false;
            voicemail.clear();
        })));
    }

    private void change(Runnable what) {
        what.run();
        phone.settings.changed();
    }

    private void greeting(Canvas c, float seconds) {
        Look look = phone.look();
        c.box(Canvas.MIDDLE - 4.5F, SHEET + 1.8F, 9, 0.9F, 0.45F, Canvas.FAINT);
        c.boldCentered(Canvas.say("greeting"), Canvas.MIDDLE, SHEET + 6, 0.5F, Canvas.INK);
        Rows r = new Rows(c, SHEET + 14);
        r.card(1).toggle(null, 0, Canvas.say("voicemail"), look.voicemail, () -> change(() -> look.voicemail = !look.voicemail)).end();
        if (!look.voicemail) return;
        r.gap(-1).card(2).check(Canvas.say("greeting_default"), !look.greets, () -> {
            if (records) phone.voices.stop();
            change(() -> look.greets = false);
        }).check(Canvas.say("greeting_custom"), look.greets, () -> change(() -> look.greets = true)).end();
        float y = r.y - 1, left = Rows.LEFT, right = Rows.RIGHT, high = 13, middle = y + high / 2;
        if (!look.greets) {
            var player = MinecraftClient.getInstance().player;
            String me = player == null ? "" : player.getGameProfile().name();
            var lines = c.wrap(Canvas.say("greeting_text", me), 0.4F, Rows.WIDE - 8);
            for (int i = 0; i < lines.size(); i++) c.centered(lines.get(i), Canvas.MIDDLE, y + 2 + i * 4.6F, 0.4F, Canvas.SOFT);
            return;
        }
        c.box(left, y, right - left, high, Rows.ROUND, Canvas.CARD);
        Media.Shot greeting = voicemail.greeting();
        Levels levels = records ? phone.voices.hears() : null;
        if (levels != null) {
            phone.voices.recorder.seen();
            double now = phone.voices.seconds();
            flows += seconds;
            flows += (now - flows) * Math.min(1, seconds * 6);
            VoiceBar.wave(c, levels, flows, left + 4, right - 22.6F, middle, 7, Canvas.RED);
            c.bold(CallsPage.length((int) flows), right - 21.2F, middle - 1.3F, 0.38F, Canvas.RED);
            boolean lit = c.lit(c.spot(right - 13, y, 13, high, phone.voices::stop));
            c.disc(right - 6.4F, middle, 4.5F, lit ? Canvas.mix(Canvas.RED, Canvas.WHITE, 0.2F) : Canvas.RED);
            c.box(right - 8, middle - 1.6F, 3.2F, 3.2F, 0.6F, Canvas.WHITE);
            return;
        }
        if (greeting != null) {
            java.nio.file.Path file = voicemail.media.file(greeting.file);
            boolean plays = phone.voices.plays(file);
            byte[] waves = greeting.look();
            double length = Math.max(1, greeting.seconds);
            MemosPage.press(c, plays ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, left + 6, middle, 6, Canvas.BLUE, () -> phone.voices.toggle(file, null));
            MemoWave.whole(c, second -> Packed.wave(waves, second / length), length, phone.voices.has(file) ? phone.voices.at(file) : length, left + 12, middle - 3.4F, right - left - 34, 6.8F, Canvas.BLUE, Canvas.FAINT);
            c.right(CallsPage.length(greeting.seconds), right - 12, middle - 1.3F, 0.38F, Canvas.SOFT);
        } else c.text(Canvas.say("record_greeting"), left + 4, middle - 1.5F, 0.42F, Canvas.INK);
        if (phone.voices.deaf()) c.centered(Canvas.say("no_microphone"), Canvas.MIDDLE, y + high + 2, 0.36F, Canvas.ORANGE);
        boolean lit = c.lit(c.spot(right - 13, y, 13, high, this::record));
        c.disc(right - 6.4F, middle, 4.5F, Canvas.isDark() ? 0xFFE5E5EA : 0xFFC7C7CC);
        c.disc(right - 6.4F, middle, 4, Canvas.CARD);
        c.disc(right - 6.4F, middle, 3.4F, lit ? Canvas.mix(Canvas.RED, Canvas.WHITE, 0.2F) : Canvas.RED);
    }
}
