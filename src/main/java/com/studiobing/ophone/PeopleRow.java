package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Players next to each other, with their names below. When there are more of them than fit, the finger pushes them along. */
final class PeopleRow {
    static final float HIGH = 17;
    private static final float STEP = 14.2F, FACE = 10.8F, SIDE = 2.6F;
    private List<String> players = List.of();
    private float y = -100, at, end = Canvas.RIGHT;
    private final Vector2f last = new Vector2f();
    private float moved;

    /** @param end where it has to stop, with something else on the right of it */
    void draw(Canvas c, List<String> players, float y, float end, int back) {
        this.players = players;
        this.y = y;
        this.end = end;
        at = Math.clamp(at, 0, most());
        for (int i = 0; i < players.size(); i++) {
            float x = Canvas.X + SIDE + i * STEP - at;
            if (x + STEP < Canvas.X || x > end) continue;
            String player = players.get(i);
            Contacts.face(c, player, x + (STEP - FACE) / 2, y, FACE);
            if (c.mouse != null && player.equals(pick(c.mouse))) c.disc(x + STEP / 2, y + FACE / 2, FACE / 2, 0x33FFFFFF);
            c.centered(c.fit(Contacts.name(player), 0.29F, STEP - 1), x + STEP / 2, y + FACE + 1.6F, 0.29F, Canvas.SOFT);
        }
        if (at >= most() - 0.1F) return;
        // It fades away where it goes on.
        c.across(end - 5, y - 0.5F, 5, HIGH + 1, 0, back & 0xFFFFFF, back);
        if (end < Canvas.RIGHT) c.rect(end, y - 0.5F, Canvas.RIGHT - end, HIGH + 1, back);
    }

    private float most() {
        return Math.max(0, players.size() * STEP + 2 * SIDE - (end - Canvas.X));
    }

    /** It wasn't drawn this time. */
    void gone() {
        y = -100;
    }

    boolean has(Vector2f at) {
        return at.y >= y && at.y < y + HIGH;
    }

    void by(float right) {
        at = Math.clamp(at + right, 0, most());
    }

    void down(Vector2f at) {
        last.set(at);
        moved = 0;
    }

    void drag(Vector2f at) {
        by(last.x - at.x);
        moved += Math.abs(last.x - at.x);
        last.set(at);
    }

    /** Whoever the finger has picked, or null after pushing them along. */
    @Nullable String up(Vector2f at) {
        return moved > 2 ? null : pick(at);
    }

    private @Nullable String pick(Vector2f point) {
        if (!has(point) || point.x > end) return null;
        int i = (int) Math.floor((point.x - Canvas.X - SIDE + at) / STEP);
        return i < 0 || i >= players.size() ? null : players.get(i);
    }
}
