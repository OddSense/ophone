package com.studiobing.ophone;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.DefaultAttributeRegistry;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What made that sound. It works like the real one: a blue page with a large button, circles around it while it listens, and an answer that comes up from
 * below. Everything it has recognized is on the sheet at the bottom, which goes up with the finger.
 */
final class ShazamPage extends Page {
    private static final int[] DAY = {0xFF2FA8FF, 0xFF0B7BFF, 0xFF0A5BE8}, NIGHT = {0xFF1767C4, 0xFF0C3F96, 0xFF07235C};
    /** Where the sheet starts while it's down and while it's up, and where the answer does. */
    private static final float LOW = 116, HIGH = Canvas.TOP + 4, CARD = Canvas.TOP + 3, ROW = 15, HEADING = 7.5F;
    private static final int HOLD = 550;
    /** The middle of the button and how large it is, and the same while it listens. */
    private static final float BUTTON = 63, RADIUS = 19, LISTENS = 74, WIDER = 21;

    private final Pull sheet = new Pull(), card = new Pull(), listens = new Pull();
    private final Scroll about = new Scroll();
    private final Swipe swipe = new Swipe(scroll);
    private boolean up, open;
    /** What's on the card, which stays there on its way down. */
    private Shazam.@Nullable Found shown;
    /** When the finger came down on the button, or 0. */
    private long pressed;
    private boolean onButton;
    private long last;

    ShazamPage(Phone phone) {
        super(phone, App.SHAZAM);
    }

    private Shazam shazam() {
        return phone.shazam;
    }

    @Override
    void opened() {
        last = Util.getMeasuringTimeMs();
    }

    @Override
    void closed() {
        if (shazam().state() == Shazam.State.LISTENS) shazam().stop();
        pressed = 0;
        swipe.rest();
    }

    @Override
    void start(String how) {
        if (how.equals("listen")) listen();
    }

    /** Opens the answer. */
    void show(Shazam.Found one) {
        shazam().done();
        shown = one;
        open = true;
        about.at = 0;
    }

    private void listen() {
        open = up = false;
        shazam().listen(false);
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean back() {
        if (open) open = false;
        else if (shazam().state() == Shazam.State.LISTENS || shazam().missed()) shazam().stop();
        else if (up) up = false;
        else return false;
        swipe.rest();
        return true;
    }

    private boolean button(Vector2f at) {
        return !open && sheet.part < 0.1F && shazam().state() != Shazam.State.LISTENS && at.distance(Canvas.MIDDLE, BUTTON) < RADIUS + 3;
    }

    private boolean list(Vector2f at) {
        return !open && up && sheet.part > 0.98F && at.y > HIGH + 12;
    }

    @Override
    boolean touches(Vector2f at) {
        return button(at) || list(at) && swipe.touches(at);
    }

    @Override
    void down(Vector2f at) {
        onButton = button(at);
        if (onButton) pressed = Util.getMeasuringTimeMs();
        else swipe.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (!onButton) swipe.drag(at);
        else if (!button(at)) pressed = 0;
    }

    @Override
    void up(Vector2f at) {
        if (!onButton) {
            swipe.up(at);
            return;
        }
        onButton = false;
        if (pressed == 0 || !button(at)) {
            pressed = 0;
            return;
        }
        pressed = 0;
        // Once it writes everything down, the button is there to end that.
        if (shazam().state() == Shazam.State.AUTO) shazam().auto(false);
        else listen();
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (card.part > 0.5F) return down < 0 || about.at > 0 && from.y > CARD + 10 ? null : sheet(card, Canvas.BOTTOM - CARD, stays -> open = stays);
        if (from.y < top() - 1 || shazam().state() == Shazam.State.LISTENS) return null;
        return sheet(sheet, LOW - HIGH, stays -> up = stays);
    }

    @Override
    void slide(float by) {
        if (open) about.by(by);
        else if (!up && by > 0) up = true;
        else if (up && by < 0 && scroll.at == 0) up = false;
        else if (up) scroll.by(by);
    }

    @Override
    void tick() {
        // Held long enough, it goes on by itself.
        if (pressed != 0 && Util.getMeasuringTimeMs() - pressed > HOLD) {
            pressed = 0;
            shazam().auto(shazam().state() != Shazam.State.AUTO);
        }
        if (shazam().result() != null) show(shazam().result());
    }

    // ---------------------------------------------------------------- drawing

    @Override
    boolean pale() {
        return false;
    }

    @Override
    boolean paleBelow() {
        return !Canvas.isDark() && (shazam().state() != Shazam.State.LISTENS || open);
    }

    private float top() {
        return LOW + (HIGH - LOW) * sheet.part;
    }

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min(0.1F, (now - last) / 1000F);
        last = now;
        boolean listening = shazam().state() == Shazam.State.LISTENS;
        sheet.go(up, seconds * 14);
        card.go(open, seconds * 13);
        listens.go(listening, seconds * 9);
        int[] blue = Canvas.isDark() ? NIGHT : DAY;
        c.ground = blue[1];
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, blue);
        button(c, now, listens.part);
        words(c, listening);
        if (listening) c.glassMark(Canvas.Mark.CROSS, Canvas.X + 9.5F, Canvas.TOP + 6, 9.4F, shazam()::stop);
        if (listens.part < 0.98F) c.lower(listens.part * (Canvas.BOTTOM - LOW + 4), () -> list(c));
        if (card.part > 0 && shown != null) {
            c.cover();
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * card.part) << 24);
            c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, CARD - Canvas.Y, () -> open = false);
            c.lower((1 - card.part) * (Canvas.BOTTOM - CARD), () -> card(c, shown));
        }
    }

    /** The sign on its round button, with circles that go out from it for as long as it listens. */
    private void button(Canvas c, long now, float part) {
        float middle = BUTTON + (LISTENS - BUTTON) * part, radius = RADIUS + (WIDER - RADIUS) * part, beat = (float) Math.sin(now / 210.0);
        boolean auto = shazam().state() == Shazam.State.AUTO;
        c.clip(Canvas.Y, Canvas.BOTTOM + Canvas.HEIGHT);
        for (int i = 0; i < 3; i++) {
            float still = radius + 6 + i * 7.5F;
            c.disc(Canvas.MIDDLE, middle, still + beat * 0.4F * part, Math.round(22 - i * 5) << 24 | 0xFFFFFF);
        }
        float moves = Math.max(part, auto ? 0.6F : 0);
        if (moves > 0) for (int i = 0; i < 3; i++) {
            float way = (now % 2400 / 2400F + i / 3F) % 1, strong = (1 - way) * (1 - way) * moves;
            c.disc(Canvas.MIDDLE, middle, radius + way * 46, Math.round(strong * 70) << 24 | 0xFFFFFF);
        }
        c.clip();
        if (pressed != 0) radius *= 1 - 0.05F * Math.min(1, (now - pressed) / 120F);
        radius *= 1 + beat * 0.035F * moves;
        c.glow(Canvas.MIDDLE, middle + 2, radius * 1.5F, 0x33001C55);
        c.fade(Canvas.MIDDLE - radius, middle - radius, radius * 2, radius * 2, radius, 0xFF4DB8FF, 0xFF1583FF);
        c.rim(Canvas.MIDDLE - radius, middle - radius, radius * 2, radius * 2, radius, 0.7F);
        float sign = radius * 1.36F;
        c.mark(Canvas.Mark.HEARD, Canvas.MIDDLE - sign / 2, middle - sign / 2, sign, Canvas.WHITE);
    }

    private void words(Canvas c, boolean listening) {
        boolean auto = shazam().state() == Shazam.State.AUTO, missed = shazam().missed();
        float shows = 1 - sheet.part;
        if (shows < 0.05F) return;
        int white = Math.round(255 * shows) << 24 | 0xFFFFFF, soft = Math.round(190 * shows) << 24 | 0xFFFFFF;
        if (listening) {
            c.boldCentered(Canvas.say("shazam.listening"), Canvas.MIDDLE, 119, 0.62F, white);
            return;
        }
        c.boldCentered(Canvas.say(missed ? "shazam.none" : auto ? "shazam.auto_on" : "shazam.tap"), Canvas.MIDDLE, 27, 0.66F, white);
        if (!auto) c.centered(Canvas.say(missed ? "shazam.nothing" : "shazam.hold"), Canvas.MIDDLE, 34, 0.38F, soft);
    }

    // ---------------------------------------------------------------- the list

    private void list(Canvas c) {
        float top = top(), y = top + 13;
        List<Shazam.Found> all = shazam().all();
        c.box(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top + 12, 8.5F, Canvas.BACK);
        c.box(Canvas.MIDDLE - 5, top + 1.7F, 10, 1.1F, 0.55F, Canvas.FAINT);
        c.bold(Canvas.say("shazam.mine"), Canvas.X + 5, top + 5.4F, 0.56F, Canvas.INK);
        if (sheet.part < 0.5F) c.spot(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, () -> up = true);
        if (all.isEmpty()) {
            c.centered(Canvas.say("shazam.empty"), Canvas.MIDDLE, y + 6 + 24 * sheet.part, 0.42F, Canvas.SOFT);
            return;
        }
        swipe.begin(y, Canvas.BOTTOM);
        c.clip(y, Canvas.BOTTOM);
        float from = y -= scroll.at;
        long day = Long.MIN_VALUE;
        int before = c.spots.size();
        for (Shazam.Found one : all) {
            if (one.day != day) {
                day = one.day;
                if (y > top - HEADING && y < Canvas.BOTTOM) c.bold(Canvas.say("shazam.day", day), Canvas.X + 5, y + 2.6F, 0.36F, Canvas.SOFT);
                y += HEADING;
            }
            float at = y;
            swipe.row(c, one, y, ROW, () -> show(one), () -> shazam().delete(one), () -> row(c, one, at));
            y += ROW;
        }
        c.clip();
        // A sheet that's still down is one large button.
        if (sheet.part < 0.5F) while (c.spots.size() > before) c.spots.removeLast();
        scroll.fit(y - from + 4, Canvas.BOTTOM - HIGH - 13);
        if (sheet.part < 0.02F) scroll.at = 0;
    }

    private void row(Canvas c, Shazam.Found one, float y) {
        float picture = 11.5F, x = Canvas.X + 5, text = x + picture + 3.4F;
        c.box(x, y + 1.6F, picture, picture, 2.8F, Canvas.CARD == Canvas.BACK ? Canvas.GROUND : Canvas.CARD);
        picture(c, phone, one, x + 0.8F, y + 2.4F, picture - 1.6F);
        String when = Canvas.when(one.time);
        float room = Canvas.RIGHT - 5 - text - c.width(when) * 0.33F - 2.5F;
        c.right(when, Canvas.RIGHT - 5, y + 4, 0.33F, Canvas.SOFT);
        Going.name(c, one.name, text, y + 3.6F, 0.42F, 0.37F, room, Canvas.INK);
        String under = one.music() ? one.artist : one.doing;
        if (one.danger != Noise.Danger.HARMLESS && !one.music()) c.disc(text + 1.1F, y + 10.3F, 0.95F, one.danger.color);
        float more = one.danger != Noise.Danger.HARMLESS && !one.music() ? 3.2F : 0;
        c.text(c.fit(under.isEmpty() ? one.danger.title() : under, 0.36F, Canvas.RIGHT - 5 - text - more), text + more, y + 9, 0.36F, Canvas.SOFT);
        c.rect(text, y + ROW - 0.12F, Canvas.RIGHT - text, 0.24F, Canvas.LINE);
    }

    /** What made it: the mob's face, the block, the cover, or the sign of what kind of sound it was. */
    static void picture(Canvas c, Phone phone, Shazam.Found one, float x, float y, float size) {
        if (one.music()) {
            cover(c, phone, one, x - 0.6F, y - 0.6F, size + 1.2F, 2.4F);
            return;
        }
        if (one.mob != null && Creatures.draw(c, one.mob, x, y, size, false)) return;
        if (one.item != null && Registries.ITEM.containsId(Identifier.ofVanilla(one.item))) {
            c.item(Registries.ITEM.get(Identifier.ofVanilla(one.item)).getDefaultStack(), x, y, size);
        } else c.mark(sign(one), x + size * 0.1F, y + size * 0.1F, size * 0.8F, Shazam.BLUE);
    }

    private static Canvas.Mark sign(Shazam.Found one) {
        return one.danger == Noise.Danger.CAREFUL ? Canvas.Mark.PERSON : Canvas.Mark.EAR;
    }

    private static void cover(Canvas c, Phone phone, Shazam.Found one, float x, float y, float size, float radius) {
        Music.Song song = phone.shazam.own(one.song);
        if (song != null) c.picture(song.album().cover(), x, y, size, size, radius);
        else {
            c.fade(x, y, size, size, radius, 0xFF4DB8FF, 0xFF1583FF);
            c.mark(Canvas.Mark.NOTE, x + size * 0.22F, y + size * 0.22F, size * 0.56F, Canvas.WHITE);
        }
    }

    // ---------------------------------------------------------------- the answer

    private void card(Canvas c, Shazam.Found one) {
        float art = Math.min(58, Canvas.WIDTH * 0.72F), end = Canvas.BOTTOM + 12;
        c.box(Canvas.X, CARD, Canvas.WIDTH, end - CARD, 8.5F, Canvas.GROUND);
        c.spot(Canvas.X, CARD, Canvas.WIDTH, Canvas.BOTTOM - CARD, () -> {
        });
        c.clip(CARD, Canvas.BOTTOM);
        float y = CARD - about.at;
        int[] blue = Canvas.isDark() ? NIGHT : DAY;
        // Its picture on the same blue, as round at the top as the card.
        c.box(Canvas.X, y, Canvas.WIDTH, 20, 8.5F, blue[0]);
        c.fade(Canvas.X, y + 9, Canvas.WIDTH, art - 9, 0, blue[0], blue[1]);
        c.glow(Canvas.MIDDLE, y + art / 2 + 2, art * 0.62F, 0x40FFFFFF);
        if (one.music()) cover(c, phone, one, Canvas.MIDDLE - art * 0.36F, y + art * 0.14F, art * 0.72F, 4);
        else if (one.mob == null || !Creatures.draw(c, one.mob, Canvas.MIDDLE - art * 0.46F, y + art * 0.05F, art * 0.92F, true)) thing(c, one, y, art);
        y += art + 5;
        float x = Canvas.X + 5, room = Canvas.WIDTH - 10, far = Shazam.far(one);
        if (far >= 0) {
            arrow(c, Canvas.RIGHT - 12, y + 6.2F, 7, Shazam.turn(one), one.danger.color);
            room -= 18;
        }
        float size = Within.of(room / Math.max(1, c.boldWidth(one.name)), 0.52F, 0.74F);
        Going.name(c, one.name, x, y, size, size * 0.8F, room, Canvas.INK);
        String doing = one.music() ? one.artist : one.doing;
        if (doing != null && !doing.isEmpty()) for (var line : c.wrap(doing, 0.44F, room)) {
            c.text(line, x, y + 7.4F, 0.44F, Canvas.SOFT);
            y += 4.8F;
        }
        y += 11.5F;
        Rows r = new Rows(c, y);
        String where = Shazam.where(one), health = one.mob == null ? null : health(one.mob);
        int facts = 1 + (one.music() ? 0 : 1) + (where.isEmpty() ? 0 : 1) + (health == null ? 0 : 1);
        r.card(facts);
        if (!one.music()) danger(r, one.danger);
        if (!where.isEmpty()) r.fact(Canvas.say("shazam.where"), where);
        if (health != null) r.fact(Canvas.say("shazam.health"), health);
        r.fact(Canvas.say("shazam.heard"), ago(one));
        r.end();
        String fact = fact(one);
        if (fact != null) {
            r.gap(-3.4F).foot(fact);
            r.gap(1.5F);
        }
        Music.Song song = shazam().own(one.song);
        boolean site = one.music() && song == null;
        int buttons = (one.placed() ? 1 : 0) + (site ? 0 : 1);
        if (buttons > 0) {
            r.card(buttons);
            if (song != null) r.more(Canvas.Mark.NOTE, 0xFFFF2D55, Canvas.say("shazam.jukebox"), "", () -> play(song));
            if (one.placed()) r.more(Canvas.Mark.MAP, 0xFF34C759, Canvas.say("shazam.map"), "", () -> phone.place(new Places.Place(one.name, one.world, one.x, one.z, one.y)));
            if (!one.music()) r.more(Canvas.Mark.BOOK, 0xFF5E5CE6, Canvas.say("shazam.wiki"), "", () -> phone.browse(Glance.page(wiki(one))));
            r.end();
        }
        r.card(1).act(Canvas.say("shazam.delete"), Canvas.RED, () -> {
            shazam().delete(one);
            open = false;
        }).end();
        about.fit(r.y + about.at - CARD, Canvas.BOTTOM - CARD);
        c.clip();
        c.glassMark(Canvas.Mark.CROSS, Canvas.X + 9.5F, CARD + 8.5F, 9.4F, () -> open = false);
    }

    private void play(Music.Song song) {
        phone.music.play(song.album().songs(), song.album().songs().indexOf(song));
        phone.music.open(phone);
    }

    private static void thing(Canvas c, Shazam.Found one, float y, float art) {
        float size = art * 0.62F;
        if (one.item != null && Registries.ITEM.containsId(Identifier.ofVanilla(one.item)))
            c.item(Registries.ITEM.get(Identifier.ofVanilla(one.item)).getDefaultStack(), Canvas.MIDDLE - size / 2, y + (art - size) / 2 + 1, size);
        else c.mark(sign(one), Canvas.MIDDLE - size * 0.42F, y + (art - size * 0.84F) / 2 + 1, size * 0.84F, Canvas.WHITE);
    }

    /** Whether to run. It has the color of it in front. */
    private static void danger(Rows r, Noise.Danger danger) {
        float y = r.y;
        r.fact(Canvas.say("shazam.danger"), danger.title());
        float wide = Math.min(r.c.width(danger.title()) * 0.4F, 38);
        r.c.disc(Rows.RIGHT - 3.6F - wide - 2.4F, y + Rows.ROW / 2 + 0.1F, 1.15F, danger.color);
    }

    /** Shows the way as seen from where the player looks right now, so it turns with them. */
    private static void arrow(Canvas c, float x, float y, float radius, float turn, int color) {
        c.disc(x, y, radius, Canvas.CARD);
        c.ring(x, y, radius - 0.5F, 0.7F, 1, color & 0xFFFFFF | 0x59000000);
        double way = Math.toRadians(turn);
        float sin = (float) Math.sin(way), cos = (float) Math.cos(way), size = radius * 0.62F;
        // Both halves of the usual sign for a direction, as only shapes without dents can be drawn at once.
        for (int side : new int[]{-1, 1}) {
            float[] xs = {0, side * 0.74F, 0}, ys = {-1, 0.86F, 0.48F}, px = new float[3], py = new float[3];
            for (int i = 0; i < 3; i++) {
                int from = side < 0 ? 2 - i : i;
                px[i] = x + (xs[from] * cos - ys[from] * sin) * size;
                py[i] = y + (xs[from] * sin + ys[from] * cos) * size;
            }
            c.shape(px, py, color);
        }
    }

    private static String ago(Shazam.Found one) {
        long seconds = Math.max(0, System.currentTimeMillis() - one.time) / 1000;
        return seconds < 5 ? Canvas.say("now") : seconds < 60 ? Canvas.say("shazam.seconds", seconds) : seconds < 3600 ? Canvas.say(seconds < 120 ? "shazam.minute" : "shazam.minutes", seconds / 60) : Canvas.when(one.time);
    }

    private static String wiki(Shazam.Found one) {
        return one.mob != null ? Noise.word("entity", one.mob) : one.name;
    }

    /** How many hearts one has, by the game's own numbers. */
    @SuppressWarnings("unchecked")
    private static @Nullable String health(String mob) {
        Identifier id = Identifier.tryParse(mob);
        if (id == null || !Noise.lives(mob)) return null;
        var has = DefaultAttributeRegistry.get((EntityType<? extends net.minecraft.entity.LivingEntity>) Registries.ENTITY_TYPE.get(id));
        // Some are made anew for each of them, like a horse's or a slime's.
        if (has == null || !has.has(EntityAttributes.MAX_HEALTH) || mob.matches("slime|magma_cube|.*horse|donkey|mule|.*llama")) return null;
        double hearts = has.getBaseValue(EntityAttributes.MAX_HEALTH) / 2;
        return Canvas.say(hearts == 1 ? "shazam.heart" : "shazam.hearts", hearts == Math.rint(hearts) ? String.valueOf((int) hearts) : String.valueOf(hearts));
    }

    /** One thing that's good to know about it. */
    private static @Nullable String fact(Shazam.Found one) {
        String what = one.mob != null ? one.mob : one.item, key = "ophone.noise.fact." + what;
        return one.music() || what == null || !I18n.hasTranslation(key) ? null : I18n.translate(key);
    }
}
