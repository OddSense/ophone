package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Siri with eyes: a picture that somebody can ask questions about. It's the same for the camera and for a photo. What's in the picture is up to
 * the one who shows it. A touch picks something in it, and without one, it's about what's in the middle.
 */
final class Glance implements Siri.Eyes {
    /** Whoever shows the picture. */
    interface View {
        /** Everything that's in it right now. */
        @Nullable Scene scene();

        /** Where it is on the glass: left, top, width and height. */
        float[] place();

        /** Where something is in it now, from 0 to 1: left, top, right and bottom. Null if it can't be seen anymore. */
        float @Nullable [] frame(Thing one);

        /** What's at a place of it. */
        @Nullable Thing at(float u, float v);

        /** The finger's needed, to write or to press something. */
        default void finger() {
        }
    }

    private static final int GLASS = 0xB81C1C22, SOFT = 0xB0EBEBF5, KEY = 0xC01F1F21, LIT = 0xD03A3A3E;
    /** The keys, as large as on a real one, and what's drawn on them. */
    static final float RING = 7.15F, SMALL = 4.3F, ASIDE = 10.1F;
    private static final float TEXT = 0.46F, STEP = 4.9F, ROW = 5.4F, UNDER = 3.2F;
    private static final int LEAVES = 4000, MOST = 120;

    private final Phone phone;
    private final View view;
    final Field field = new Field(MOST);
    private @Nullable Thing picked, middle;
    /** What the last answer was about, until the next one. */
    private Insight.@Nullable Answer said;
    private boolean writes;
    /** When what was picked was seen last. */
    private long left;
    private final Pull card = new Pull(), around = new Pull();
    private float[] frame = {0, 0, 0, 0};
    private boolean framed;

    Glance(Phone phone, View view) {
        this.phone = phone;
        this.view = view;
        field.accent = Canvas.YELLOW;
    }

    // ---------------------------------------------------------------- asking

    /** Siri's eyes from now on. */
    void open() {
        phone.siri.look(this);
    }

    /** It isn't looking anymore, but goes on where it was later. */
    void rest() {
        phone.siri.leave(this);
    }

    void close() {
        rest();
        picked = middle = null;
        said = null;
        writes = false;
        field.set("", false);
        framed = false;
    }

    /** With the microphone, or not anymore. */
    void talk() {
        open();
        writes = false;
        if (phone.siri.hears()) phone.siri.stop();
        else {
            said = null;
            middle = null;
            phone.siri.ask();
            if (phone.siri.covers()) view.finger();
        }
    }

    /** With letters. */
    void write() {
        open();
        phone.siri.stop();
        said = null;
        view.finger();
        writes = true;
        field.focused = true;
        field.set("", false);
    }

    /** What somebody else has written about it: the wiki about a thing, and the address book about a player. */
    void look() {
        Thing one = picked != null ? picked : said != null && said.about() != null ? said.about() : view.at(0.5F, 0.5F);
        if (one == null) {
            talk();
            return;
        }
        phone.siri.stop();
        view.finger();
        if (one.kind == Thing.Kind.PLAYER) phone.contact(one.name);
        else phone.browse(page(one));
    }

    static String page(Thing one) {
        return page(one.name);
    }

    static String page(String name) {
        return "https://minecraft.wiki/w/Special:Search?go=Go&search=" + URLEncoder.encode(name, StandardCharsets.UTF_8);
    }

    private void send() {
        String question = field.text.strip();
        if (question.isEmpty()) return;
        writes = false;
        field.focused = false;
        phone.siri.write(question);
    }

    @Override
    public Insight.@Nullable Answer see(String question) {
        Scene scene = view.scene();
        if (scene == null) return null;
        said = question.isEmpty() ? Insight.all(scene) : Insight.answer(scene, now(scene), question);
        return said;
    }

    @Override
    public void seen(Insight.@Nullable Answer answer) {
        said = answer;
    }

    @Override
    public String told(String question, boolean outside) {
        Scene scene = view.scene();
        return scene == null ? question : Insight.told(scene, now(scene), question, outside);
    }

    /** What was picked, with what's known about it now. */
    private @Nullable Thing now(Scene scene) {
        if (picked == null) return null;
        for (Thing one : scene.things) if (same(one, picked)) return one;
        return picked.kind == Thing.Kind.BLOCK || scene.photo ? picked : null;
    }

    private static boolean same(Thing one, Thing other) {
        return one == other || one.kind == other.kind && (one.kind == Thing.Kind.BLOCK ? one.x == other.x && one.y == other.y && one.z == other.z : one.uuid != null && one.uuid.equals(other.uuid));
    }

    // ---------------------------------------------------------------- the finger

    /** @return whether something's picked now, and not just let go of */
    boolean tap(Vector2f at) {
        if (writes && field.text.isBlank()) writes = field.focused = false;
        float[] place = view.place();
        Thing one = view.at((at.x - place[0]) / place[2], (at.y - place[1]) / place[3]);
        // An answer about something else would only be in the way.
        if (phone.siri.state() == Siri.State.ANSWERS) phone.siri.stop();
        said = null;
        if (one == null || picked != null && same(one, picked)) {
            picked = null;
            return false;
        }
        picked = one;
        left = Util.getMeasuringTimeMs();
        return true;
    }

    boolean writes() {
        return writes;
    }

    /** One step back: what's written, the answer, and what was picked. */
    boolean back() {
        if (writes) writes = field.focused = false;
        else if (phone.siri.on()) phone.siri.stop();
        else if (picked != null) picked = null;
        else return false;
        return true;
    }

    void key(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) send();
        else field.key(input);
    }

    // ---------------------------------------------------------------- drawing

    /** The frame around what it's about, and what Siri says. @param end where the card has to end */
    void draw(Canvas c, float end, float seconds) {
        long now = Util.getMeasuringTimeMs();
        Siri siri = phone.siri;
        boolean on = siri.on() && siri.eyes() == this && !siri.covers(), answers = on && siri.state() == Siri.State.ANSWERS;
        if (!siri.on()) said = null;
        // Without anything picked, it shows what "that" is while it's listening.
        if (picked == null && (writes || on && siri.state() == Siri.State.LISTENS)) middle = view.at(0.5F, 0.5F);
        else if (!on) middle = null;
        Thing about = answers && said != null && said.about() != null ? said.about() : picked != null ? picked : answers ? null : middle;
        float[] to = about == null ? null : view.frame(about);
        if (picked != null && about == picked) {
            if (to != null) left = now;
            else if (now - left > LEAVES) picked = null;
        }
        around.go(to != null, seconds * 16);
        if (to != null) {
            for (int i = 0; i < 4; i++) frame[i] = framed ? Phone.toward(frame[i], to[i], seconds * 24) : to[i];
            framed = true;
        } else if (around.part < 0.02F) framed = false;
        if (framed && around.part > 0.02F) frame(c, around.part, about == null ? "" : Insight.label(about));
        String words = on && siri.state() == Siri.State.LISTENS ? siri.heard() : "";
        card.go(answers || !words.isEmpty() || on && siri.state() == Siri.State.THINKS, seconds * 14);
        if (!on || card.part < 0.02F) return;
        if (answers) answer(c, end, card.part);
        else line(c, siri.state() == Siri.State.LISTENS ? words : siri.words(), end, siri.state() == Siri.State.THINKS);
    }

    /** Four round corners, like the ones that the camera puts around a face. */
    private void frame(Canvas c, float part, String name) {
        float[] place = view.place();
        float x = place[0] + Within.of(frame[0], 0.02F, 0.94F) * place[2], y = place[1] + Within.of(frame[1], 0.015F, 0.95F) * place[3], right = place[0] + Within.of(frame[2], 0.06F, 0.98F) * place[2], bottom = place[1] + Within.of(frame[3], 0.05F, 0.985F) * place[3];
        float grown = 1.2F + (1 - part) * 5;
        x -= grown;
        y -= grown;
        right += grown;
        bottom += grown;
        float least = 7, wide = Math.max(least, right - x), high = Math.max(least, bottom - y), middle = (x + right) / 2, center = (y + bottom) / 2;
        x = Math.max(place[0] + 0.7F, middle - wide / 2);
        right = Math.min(place[0] + place[2] - 0.7F, middle + wide / 2);
        y = Math.max(place[1] + 0.7F, center - high / 2);
        bottom = Math.min(place[1] + place[3] - 0.7F, center + high / 2);
        float round = Math.min(3.2F, Math.min(right - x, bottom - y) * 0.3F), arm = Math.min(3.2F, Math.min(right - x, bottom - y) / 2 - round - 0.3F);
        for (int soft = 3; soft >= 0; soft--) {
            // Some light in Siri's colors around a white line.
            float thick = soft == 0 ? 0.62F : 0.62F + soft * 0.75F;
            int alpha = Math.round(part * (soft == 0 ? 255 : 34));
            for (int i = 0; i < 4; i++) {
                boolean east = i == 1 || i == 2, south = i >= 2;
                float cx = east ? right - round : x + round, cy = south ? bottom - round : y + round;
                int color = alpha << 24 | (soft == 0 ? 0xFFFFFF : new int[]{0x19E3FF, 0x8A3DFF, 0xFF2D87, 0x3D6BFF}[i]);
                float from = new float[]{0.75F, 0, 0.25F, 0.5F}[i];
                c.arc(cx, cy, round, thick, from, from + 0.25F, color, color);
                if (arm <= 0.2F) continue;
                c.line(cx, south ? bottom : y, cx + (east ? -arm : arm), south ? bottom : y, thick, color);
                c.line(east ? right : x, cy, east ? right : x, cy + (south ? -arm : arm), thick, color);
            }
        }
        if (name.isEmpty() || part < 0.5F) return;
        float size = 0.38F, room = Math.min(place[2] - 6, 44);
        String text = c.boldFit(name, size, room);
        float long0 = c.boldWidth(text) * size + 5, tx = Within.of((x + right) / 2 - long0 / 2, place[0] + 1.5F, place[0] + place[2] - long0 - 1.5F), ty = y - 7.6F < place[1] + 0.5F ? Math.min(bottom + 1.6F, place[1] + place[3] - 7) : y - 7.6F;
        c.box(tx, ty, long0, 6, 3, Math.round(part * 0xC0) << 24 | 0x141418);
        c.rim(tx, ty, long0, 6, 3, 0.5F * part);
        c.boldCentered(text, tx + long0 / 2, ty + 1.65F, size, Math.round(part * 255) << 24 | 0xFFFFFF);
    }

    /** What somebody's saying right now. */
    private void line(Canvas c, String text, float end, boolean thinks) {
        if (text.isEmpty()) return;
        float[] place = view.place();
        float room = Math.min(place[2] - 16, 90);
        var lines = Letters.SEMIBOLD.wrap(text, room / 0.48F);
        int first = Math.max(0, lines.size() - 4);
        float wide = 0, high = (lines.size() - first) * 5 + 5.2F, y = end - high, middle = place[0] + place[2] / 2;
        for (int i = first; i < lines.size(); i++) wide = Math.max(wide, Letters.width(lines.get(i)) * 0.48F);
        c.glass(middle - wide / 2 - 5, y, wide + 10, high, Math.min(7, high / 2), GLASS);
        for (int i = first; i < lines.size(); i++) c.centered(lines.get(i), middle, y + 3 + (i - first) * 5, 0.48F, thinks ? 0xB0FFFFFF : Canvas.WHITE);
    }

    /** Where the last answer was: left, top, width and height. */
    private float[] at = {0, 0, 0, 0};

    float[] shown() {
        return at;
    }

    /** The middle of something on the glass, or null if it isn't there. */
    float @Nullable [] place(Thing one) {
        float[] in = view.frame(one), place = view.place();
        return in == null ? null : new float[]{place[0] + (in[0] + in[2]) / 2 * place[2], place[1] + (in[1] + in[3]) / 2 * place[3]};
    }

    private static float high(Insight.Row row) {
        return row.under() == null ? ROW : ROW + UNDER;
    }

    private void answer(Canvas c, float end, float part) {
        Siri siri = phone.siri;
        float[] place = view.place();
        float wide = Math.min(place[2] - 6, 96), x = place[0] + (place[2] - wide) / 2, in = wide - 9, most = end - place[1] - 4;
        List<Insight.Row> rows = said == null ? List.of() : said.rows();
        String text = siri.text(), from = siri.from(), asked = siri.asked();
        boolean large = text.length() < 34 && rows.isEmpty();
        float size = large ? 0.58F : TEXT, step = large ? 6.2F : STEP, above = asked.isEmpty() ? 4 : 9.6F, below = from != null ? 10.4F : 3;
        var lines = (rows.isEmpty() ? large ? Letters.SEMIBOLD : Letters.REGULAR : Letters.SEMIBOLD).wrap(text, in / size);
        int shown = Math.min(lines.size(), Math.max(2, (int) ((most - above - below) / step)));
        float all = 0, room = most - above - below - shown * step - 1.5F;
        int count = 0;
        while (count < rows.size() && all + high(rows.get(count)) <= room) all += high(rows.get(count++));
        float high = above + shown * step + (count > 0 ? all + 1.8F : 0) + below, y = end - high + (1 - part) * 6;
        this.at = new float[]{x, y, wide, high};
        Runnable more = siri.more();
        boolean lit = c.lit(c.spot(x, y, wide, high, more == null ? () -> {
        } : more)) && more != null;
        c.glass(x, y, wide, high, 7, lit ? 0xC82A2A32 : GLASS);
        if (!asked.isEmpty()) c.text(c.fit(asked, 0.36F, in), x + 4.5F, y + 3.8F, 0.36F, SOFT);
        float at = y + above;
        for (int i = 0; i < shown; i++) c.text(lines.get(i), x + 4.5F, at + i * step, size, Canvas.WHITE);
        at += shown * step + 1.2F;
        for (int i = 0; i < count; i++) {
            Insight.Row row = rows.get(i);
            c.rect(x + 4.5F, at - 0.1F, in, 0.18F, 0x26FFFFFF);
            float name = x + 4.5F, value = c.width(row.value()) * 0.4F;
            if (row.color() != 0) {
                // Dark ones need an edge to be seen.
                c.disc(name + 1.35F, at + 2.75F, 1.55F, 0x59FFFFFF);
                c.disc(name + 1.35F, at + 2.75F, 1.35F, row.color());
                name += 4.2F;
            }
            c.text(c.fit(row.name(), 0.4F, x + 4.5F + in - name - (value > 0 ? value + 2 : 0)), name, at + 1.35F, 0.4F, Canvas.WHITE);
            if (value > 0) c.right(row.value(), x + 4.5F + in, at + 1.35F, 0.4F, SOFT);
            if (row.under() != null) c.text(c.fit(row.under(), 0.33F, in), name, at + 4.8F, 0.33F, SOFT);
            at += high(row);
        }
        if (from == null) return;
        c.rect(x + 4.5F, at + 0.3F, in, 0.18F, 0x26FFFFFF);
        c.icon(App.GOOGLE, x + 4.5F, at + 1.8F, 4.4F);
        c.text(c.fit(from, 0.36F, in - 11), x + 10.4F, at + 2.6F, 0.36F, SOFT);
        c.mark(Canvas.Mark.NEXT, x + wide - 7.3F, at + 2.4F, 3.4F, SOFT);
    }

    // ---------------------------------------------------------------- the keys

    private static void pane(Canvas c, float x, float y, float radius, boolean lit) {
        c.disc(x, y, radius, lit ? LIT : KEY);
        c.rim(x - radius, y - radius, radius * 2, radius * 2, radius, 0.6F);
    }

    /** To write, to talk, and to look it up. Something to write in takes their place. */
    void keys(Canvas c, float y) {
        if (writes) {
            line(c, y);
            return;
        }
        Siri siri = phone.siri;
        boolean busy = siri.on() && siri.eyes() == this && !siri.covers();
        float middle = Canvas.MIDDLE, near = Canvas.WIDTH > 100 ? middle - 26 : Canvas.X + ASIDE, far = 2 * middle - near;
        boolean lit = c.lit(c.spot(near - SMALL - 1, y - SMALL - 1, 2 * SMALL + 2, 2 * SMALL + 2, this::write));
        pane(c, near, y, SMALL, lit);
        c.mark(Canvas.Mark.ASK, near - 2.9F, y - 2.9F, 5.8F, Canvas.WHITE);
        lit = c.lit(c.spot(far - SMALL - 1, y - SMALL - 1, 2 * SMALL + 2, 2 * SMALL + 2, this::look));
        pane(c, far, y, SMALL, lit);
        c.mark(Canvas.Mark.LOOK_UP, far - 3.2F, y - 3.2F, 6.4F, Canvas.WHITE);
        lit = c.lit(c.spot(middle - RING - 1, y - RING - 1, 2 * RING + 2, 2 * RING + 2, this::talk));
        // While it's there, it's Siri itself.
        if (busy) siri.orb(c, middle, y, RING * 0.94F, 1);
        else {
            pane(c, middle, y, RING, lit);
            c.mark(Canvas.Mark.SIRI_RING, middle - 6.6F, y - 6.6F, 13.2F, Canvas.WHITE);
        }
    }

    private void line(Canvas c, float y) {
        float wide = Math.min(Canvas.WIDTH - 8, 100), x = Canvas.MIDDLE - wide / 2, high = 10;
        c.spot(x, y - high / 2, wide, high, () -> field.focused = true);
        c.box(x, y - high / 2, wide, high, high / 2, KEY);
        field.draw(c, x, y - high / 2, wide - 9.5F, high, Canvas.say("sees.ask"), 0);
        c.rim(x, y - high / 2, wide, high, high / 2, 0.6F);
        boolean any = !field.text.isBlank(), lit = c.lit(c.spot(x + wide - 10, y - high / 2, 10, high, this::send));
        c.disc(x + wide - 5, y, 3.8F, any ? lit ? 0xFFFFE066 : 0xFFFFD60A : 0xFF3A3A3C);
        c.mark(Canvas.Mark.SEND, x + wide - 7.2F, y - 2.2F, 4.4F, any ? Canvas.BLACK : 0xFF98989F);
    }
}
