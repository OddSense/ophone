package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

/** What there is to see of {@link AirDrop}: a sheet with everybody who's near, and the question whether something from somebody else may come here. */
final class DropSheet {
    private static final float HIGH = 118, FACE = 14, ROW = 27, WIDE = 58;
    private static final int COLUMNS = 3, MOST = 9;
    private final Phone phone;
    private final Pull pull = new Pull(), asks = new Pull();
    private final Consent consent;
    private List<Path> photos = List.of();
    private boolean open;
    private long opened;
    /** The question that's on its way out, so it can still be read until it's gone. */
    private AirDrop.@Nullable Offer shown;

    DropSheet(Phone phone) {
        this.phone = phone;
        consent = new Consent(phone);
    }

    void open(List<Path> photos) {
        this.photos = List.copyOf(photos);
        phone.airdrop.fresh();
        open = !photos.isEmpty();
        opened = Util.getMeasuringTimeMs();
    }

    void close() {
        open = false;
    }

    boolean isOpen() {
        return open;
    }

    private AirDrop.@Nullable Offer question() {
        return phone.battery.dead() || phone.sideways() ? null : phone.airdrop.asks();
    }

    /** Whether nothing below can be used right now. */
    boolean covers() {
        return consent.isOpen() || question() != null || open && !phone.locked();
    }

    /** Whether the finger can still go home from here. Questions have to be answered first. */
    boolean leaves() {
        return !consent.isOpen() && question() == null;
    }

    boolean back() {
        if (consent.close()) return true;
        AirDrop.Offer offer = question();
        if (offer != null) phone.airdrop.answer(offer, false);
        else if (open && !phone.locked()) open = false;
        else return false;
        return true;
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (consent.isOpen()) return consent.sheet();
        return !open || question() != null || down < 0 || from.y < Canvas.BOTTOM - HIGH ? null : Page.sheet(pull, HIGH, still -> open = still);
    }

    void draw(Canvas c, float seconds) {
        // It belongs to the photos below it.
        if (phone.page() == null || phone.page().app != App.PHOTOS && phone.page().app != App.FREEFORM || phone.shade.over == Shade.Over.APPS) open = false;
        pull.go(open && !phone.locked(), seconds * 14);
        if (pull.part > 0.004F) people(c);
        AirDrop.Offer offer = question();
        if (offer != null) shown = offer;
        asks.go(offer != null, seconds * 17);
        if (asks.part > 0.02F && shown != null) question(c, shown);
        consent.draw(c, seconds);
    }

    // ---------------------------------------------------------------- to somebody

    private void people(Canvas c) {
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * pull.part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, this::close);
        float top = Canvas.BOTTOM - HIGH;
        boolean on = phone.airdrop.on();
        if (open && on && !phone.again) phone.airdrop.look();
        List<String> all = on ? phone.airdrop.people() : List.of();
        c.lower((1 - pull.part) * HIGH, () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, HIGH + 12, 8.5F, Canvas.isDark() ? 0xFF1C1C1E : 0xFFF2F2F7);
            c.spot(Canvas.X, top, Canvas.WIDTH, HIGH, () -> {
            });
            c.box(Canvas.MIDDLE - 5, top + 1.8F, 10, 1, 0.5F, Canvas.FAINT);
            c.boldCentered("AirDrop", Canvas.MIDDLE, top + 8, 0.48F, Canvas.INK);
            String done = Canvas.say("done");
            float wide = c.boldWidth(done) * 0.44F;
            boolean lit = c.lit(c.spot(Canvas.RIGHT - wide - 8, top + 4, wide + 8, 11, this::close));
            c.boldRight(done, Canvas.RIGHT - 5, top + 8.2F, 0.44F, lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.3F) : Canvas.BLUE);
            if (!on) off(c, top);
            else if (all.isEmpty()) nobody(c, top);
            else for (int i = 0; i < Math.min(MOST, all.size()); i++) {
                float room = (Canvas.WIDTH - 8) / COLUMNS;
                person(c, all.get(i), Canvas.X + 4 + room * (i % COLUMNS + 0.5F), top + 21 + ROW * (i / COLUMNS), room);
            }
        });
    }

    /** Circles that go out from the phone, as long as it's looking. */
    private void waves(Canvas c, float middle, boolean on) {
        long now = Util.getMeasuringTimeMs() - opened;
        if (on) for (int i = 0; i < 3; i++) {
            float part = (now / 2600F + i / 3F) % 1;
            c.ring(Canvas.MIDDLE, middle, 9 + 17 * part, 0.45F, 1, Math.round(0x90 * (1 - part) * Math.min(1, part * 6)) << 24 | Canvas.BLUE & 0xFFFFFF);
        }
        c.disc(Canvas.MIDDLE, middle, 9, on ? Canvas.BLUE : Canvas.isDark() ? 0xFF3A3A3C : 0xFFC7C7CC);
        c.mark(Canvas.Mark.AIRDROP, Canvas.MIDDLE - 5.4F, middle - 5.4F, 10.8F, Canvas.WHITE);
    }

    private void nobody(Canvas c, float top) {
        waves(c, top + 51, true);
        // The others need a moment to answer.
        if (Util.getMeasuringTimeMs() - opened > 1500) c.centered(Canvas.say("airdrop_nobody"), Canvas.MIDDLE, top + 86, 0.44F, Canvas.SOFT);
    }

    private void off(Canvas c, float top) {
        waves(c, top + 45, false);
        c.centered(Canvas.say("airdrop_off"), Canvas.MIDDLE, top + 62, 0.46F, Canvas.INK);
        // In airplane mode or without a battery there's more to it than one switch.
        if (!phone.look().airdrop) c.button(Canvas.say("turn_on"), Canvas.X + 14, top + 74, Canvas.WIDTH - 28, 12, Canvas.BLUE, () -> {
            phone.look().airdrop = true;
            phone.settings.changed();
        });
    }

    private void person(Canvas c, String player, float middle, float y, float room) {
        AirDrop.Gift gift = phone.airdrop.gift(player);
        float eye = y + FACE / 2;
        boolean lit = c.lit(c.spot(middle - room / 2, y - 2, room, ROW - 1, () -> give(player)));
        Contacts.face(c, player, middle - FACE / 2, y, FACE);
        if (lit) c.disc(middle, eye, FACE / 2, 0x30FFFFFF);
        AirDrop.State state = gift == null ? null : gift.state;
        if (state == AirDrop.State.WAITING) {
            float at = Util.getMeasuringTimeMs() % 1100 / 1100F;
            c.ring(middle, eye, FACE / 2 + 1.5F, 0.8F, 1, Canvas.LINE);
            c.arc(middle, eye, FACE / 2 + 1.5F, 0.8F, at, at + 0.28F, Canvas.BLUE, Canvas.BLUE);
        } else if (state == AirDrop.State.GOING || state == AirDrop.State.SENT) {
            c.ring(middle, eye, FACE / 2 + 1.5F, 0.8F, 1, Canvas.LINE);
            c.ring(middle, eye, FACE / 2 + 1.5F, 0.8F, Math.max(0.02F, phone.airdrop.part(gift)), Canvas.BLUE);
        }
        if (state == AirDrop.State.SENT) {
            c.disc(middle + 5.2F, y + FACE - 1.8F, 2.9F, Canvas.BLUE);
            c.mark(Canvas.Mark.CHECK, middle + 3.4F, y + FACE - 3.6F, 3.6F, Canvas.WHITE);
        }
        c.centered(c.fit(Contacts.name(player), 0.36F, room - 1), middle, y + FACE + 3.2F, 0.36F, Canvas.INK);
        if (state != null) c.centered(Canvas.say("airdrop_" + state.name().toLowerCase(java.util.Locale.ROOT)), middle, y + FACE + 7.4F, 0.32F,
            state == AirDrop.State.DECLINED || state == AirDrop.State.FAILED ? Canvas.RED : state == AirDrop.State.SENT ? Canvas.BLUE : Canvas.SOFT);
    }

    private void give(String player) {
        if (phone.airdrop.needsConsent(player)) consent.ask(() -> phone.airdrop.give(player, photos));
        else phone.airdrop.give(player, photos);
    }

    // ---------------------------------------------------------------- from somebody

    private void question(Canvas c, AirDrop.Offer offer) {
        float part = asks.part;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * part) << 24);
        Photos.Shown look = offer.look.look == null ? null : phone.chats.media.shown(offer.look, false);
        var lines = c.wrap(AirDrop.words(offer), 0.42F, WIDE - 10);
        float picture = offer.look.look == null ? 0 : 42, high = 13 + lines.size() * 5 + (picture > 0 ? picture + 3 : 0) + 16, x = Canvas.MIDDLE - WIDE / 2, y = 79 - high / 2, size = 1.12F - 0.12F * part;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + Canvas.MIDDLE * (1 - size), was.y() + (y + high / 2) * (1 - size), size));
        c.paint.strong(part);
        c.glass(x, y, WIDE, high, 8, Canvas.sheet());
        c.boldCentered("AirDrop", Canvas.MIDDLE, y + 5, 0.5F, Canvas.INK);
        for (int i = 0; i < lines.size(); i++) c.centered(lines.get(i), Canvas.MIDDLE, y + 11.5F + i * 5, 0.42F, Canvas.INK);
        if (picture > 0) {
            float top = y + 13 + lines.size() * 5, wide = look == null ? picture : Math.min(WIDE - 10, picture * look.width() / look.height()), tall = look == null ? picture : wide * look.height() / look.width();
            float left = Canvas.MIDDLE - wide / 2, from = top + (picture - tall) / 2;
            if (look == null) c.box(left, from, wide, tall, 3, Canvas.FILL);
            else PhotosPage.picture(c, look, left, from, wide, tall, 3);
            if (offer.kind == AirDrop.Kind.VIDEO) {
                c.disc(Canvas.MIDDLE, from + tall / 2, 5, 0x80000000);
                c.mark(Canvas.Mark.PLAY, Canvas.MIDDLE - 2.4F, from + tall / 2 - 2.6F, 5.2F, Canvas.WHITE);
            }
        }
        float half = (WIDE - 9) / 2;
        choice(c, "decline", x + 3, y + high - 14, half, Canvas.FILL, Canvas.INK, () -> phone.airdrop.answer(offer, false));
        choice(c, "accept", x + 6 + half, y + high - 14, half, Canvas.BLUE, Canvas.WHITE, () -> {
            if (phone.airdrop.answer(offer, true)) consent.ask(() -> phone.airdrop.answer(offer, true));
        });
        c.paint.shift(was);
        c.paint.strong(1);
    }

    private static void choice(Canvas c, String key, float x, float y, float wide, int color, int ink, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, 11, action));
        c.box(x, y, wide, 11, 5.5F, lit ? Canvas.mix(color, Canvas.INK, 0.12F) : color);
        c.boldCentered(Canvas.say(key), x + wide / 2, y + 4, 0.43F, ink);
    }
}
