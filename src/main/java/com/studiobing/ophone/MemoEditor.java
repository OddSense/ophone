package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/** Cuts a recording: a close look at it that moves under the finger, all of it below with two yellow handles, and nothing's final before it's kept. */
final class MemoEditor {
    private static final float TOP = 14, LEFT = Canvas.X + 7, WAVE = TOP + 20, HIGH = 34, ALL = TOP + 85, TALL = 11, HANDLE = 2.6F, PLAY = TOP + 108, PILLS = Canvas.END - 15;
    private static float WIDE;

    static {
        Canvas.fit(() -> WIDE = Canvas.WIDTH - 14);
    }

    private static final int YELLOW = 0xFFFFCC00;
    /** Nothing shorter can be chosen, in seconds. */
    private static final double LEAST = 0.2;

    private enum Grab { NONE, NEAR, LINE, FROM, TO }

    private final Phone phone;
    private final Pull pull = new Pull();
    private final Deque<Tape> undo = new ArrayDeque<>();
    private Memos.@Nullable Memo memo;
    /** As it's still on the disk. */
    private @Nullable Tape kept;
    private boolean open;
    private double from, to;
    private Grab grab = Grab.NONE;
    private final Vector2f last = new Vector2f();
    private boolean goesOn;

    MemoEditor(Phone phone) {
        this.phone = phone;
    }

    private TapePlayer player() {
        return phone.memos.player;
    }

    boolean isOpen() {
        return open;
    }

    void open(Memos.Memo memo) {
        Tape tape = player().tape();
        if (tape == null) return;
        this.memo = memo;
        kept = tape;
        undo.clear();
        open = true;
        whole();
    }

    private void whole() {
        from = 0;
        to = player().tape() == null ? 0 : player().tape().seconds();
    }

    /** Everything's as it was. */
    void cancel() {
        if (!open) return;
        open = false;
        if (player().tape() != kept && phone.memos.open() == memo) player().load(kept);
    }

    /** Right away, without being seen on its way. */
    void close() {
        cancel();
        pull.part = 0;
        grab = Grab.NONE;
    }

    private void keep() {
        Tape now = player().tape();
        open = false;
        if (now != null && now != kept && memo != null) phone.memos.keep(memo, now);
    }

    private boolean chosen() {
        Tape tape = player().tape();
        return tape != null && (from > 0.02 || to < tape.seconds() - 0.02);
    }

    private void cut(boolean keep) {
        Tape tape = player().tape();
        if (tape == null || !chosen()) return;
        Tape next = keep ? tape.keep(from, to) : tape.without(from, to);
        if (next.seconds() < LEAST) return;
        double at = player().at(), then = keep ? at - from : at < from ? at : Math.max(from, at - (to - from));
        undo.push(tape);
        player().load(next);
        player().seek(then);
        whole();
    }

    private void undo() {
        if (undo.isEmpty()) return;
        player().load(undo.pop());
        whole();
    }

    // ---------------------------------------------------------------- the finger

    boolean touches(Vector2f at) {
        return pull.part > 0.98F && (at.y >= WAVE - 4 && at.y < WAVE + HIGH + 10 || at.y >= ALL - 3 && at.y < ALL + TALL + 3);
    }

    private float place(double seconds) {
        Tape tape = player().tape();
        return LEFT + WIDE * (float) (tape == null ? 0 : seconds / tape.seconds());
    }

    private double under(float x) {
        Tape tape = player().tape();
        return tape == null ? 0 : Math.clamp((x - LEFT) / WIDE, 0, 1) * tape.seconds();
    }

    void down(Vector2f at) {
        last.set(at);
        if (player().tape() == null) return;
        if (at.y < ALL - 3) grab = Grab.NEAR;
        else {
            float first = Math.abs(at.x - place(from) + HANDLE / 2), second = Math.abs(at.x - place(to) - HANDLE / 2);
            grab = Math.min(first, second) > 4.5F ? Grab.LINE : first < second ? Grab.FROM : Grab.TO;
        }
        if (grab == Grab.NEAR || grab == Grab.LINE) {
            goesOn = player().playing();
            player().pause();
        }
        if (grab == Grab.LINE) player().seek(under(at.x));
    }

    void drag(Vector2f at) {
        float by = at.x - last.x;
        last.set(at);
        Tape tape = player().tape();
        if (tape == null) return;
        double more = by / WIDE * tape.seconds(), least = Math.min(LEAST, tape.seconds());
        switch (grab) {
            case NEAR -> player().seek(player().at() - by / MemoWave.SECOND);
            case LINE -> player().seek(under(at.x));
            case FROM -> from = Within.of(from + more, 0, to - least);
            case TO -> to = Within.of(to + more, from + least, tape.seconds());
            default -> {
            }
        }
    }

    void up() {
        if ((grab == Grab.NEAR || grab == Grab.LINE) && goesOn) player().play();
        grab = Grab.NONE;
    }

    Page.@Nullable Sheet sheet(float down) {
        return down > 0 ? Page.sheet(pull, Canvas.BOTTOM - TOP, stays -> {
            if (!stays) cancel();
        }) : null;
    }

    // ---------------------------------------------------------------- what it looks like

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 14);
        Sheets.draw(c, pull.part, TOP, () -> {
        }, () -> inside(c));
    }

    private void inside(Canvas c) {
        // The finger is for the pictures of the sound.
        c.cover();
        Tape tape = player().tape();
        c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8.4F, TOP + 8, 9.4F, this::cancel);
        if (memo != null) c.boldCentered(c.boldFit(memo.title, 0.48F, 42), Canvas.MIDDLE, TOP + 6.4F, 0.48F, Canvas.INK);
        if (tape == null) return;
        if (tape != kept) {
            boolean lit = c.lit(c.spot(Canvas.RIGHT - 14, TOP + 2.5F, 11, 11, this::keep));
            c.disc(Canvas.RIGHT - 8.4F, TOP + 8, 4.7F, lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.2F) : Canvas.BLUE);
            c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 11.1F, TOP + 5.3F, 5.4F, Canvas.WHITE);
        }
        double at = player().at(), length = tape.seconds();
        MemoWave.near(c, tape::loud, length, at, WAVE, HIGH, from, to, Canvas.INK, Canvas.FAINT);
        MemoWave.ruler(c, at, WAVE + HIGH + 4, Canvas.FAINT);
        if (chosen()) for (double edge : new double[]{from, to}) {
            float x = Canvas.MIDDLE + (float) ((edge - at) * MemoWave.SECOND);
            if (x > Canvas.X && x < Canvas.RIGHT) c.rect(x - 0.3F, WAVE - 1, 0.6F, HIGH + 2, YELLOW);
        }
        MemoWave.line(c, Canvas.MIDDLE, WAVE - 2, HIGH + 4, Canvas.BLUE);
        MemoWave.clock(c, at, Canvas.MIDDLE, TOP + 70, 0.8F, Canvas.INK);
        all(c, tape, at, length);

        MemoWave.jump(c, false, Canvas.MIDDLE - 15, PLAY, 8.4F, Canvas.INK, () -> player().seek(player().at() - TapePlayer.JUMP));
        MemosPage.press(c, player().playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, Canvas.MIDDLE, PLAY, 10.5F, Canvas.INK, player()::toggle);
        MemoWave.jump(c, true, Canvas.MIDDLE + 15, PLAY, 8.4F, Canvas.INK, () -> player().seek(player().at() + TapePlayer.JUMP));
        if (!undo.isEmpty()) MemosPage.press(c, Canvas.Mark.UNDO, LEFT + 3, PLAY, 6.4F, Canvas.BLUE, this::undo);

        float half = (WIDE - 4) / 2;
        pill(c, "trim", LEFT, half, YELLOW, Canvas.BLACK, () -> cut(true));
        pill(c, "delete", LEFT + half + 4, half, Canvas.RED, Canvas.WHITE, () -> cut(false));
    }

    /** Gray as long as there's nothing to cut. */
    private void pill(Canvas c, String key, float x, float wide, int color, int ink, Runnable action) {
        boolean can = chosen(), lit = can && c.lit(c.spot(x, PILLS, wide, 12, action));
        c.box(x, PILLS, wide, 12, 6, !can ? Canvas.CARD : lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        c.boldCentered(Canvas.say(key), x + wide / 2, PILLS + 4.35F, 0.46F, can ? ink : Canvas.FAINT);
    }

    /** All of it between two handles, like a video that's trimmed. */
    private void all(Canvas c, Tape tape, double at, double length) {
        float first = place(from), second = place(to);
        boolean chosen = chosen();
        int frame = chosen ? YELLOW : Canvas.isDark() ? 0xFF636368 : 0xFFAEAEB2;
        c.box(LEFT - HANDLE, ALL, WIDE + 2 * HANDLE, TALL, 2.4F, Canvas.CARD);
        c.box(first - HANDLE, ALL, second - first + 2 * HANDLE, TALL, 2.4F, frame);
        c.rect(first, ALL + 0.8F, second - first, TALL - 1.6F, Canvas.CARD);
        MemoWave.whole(c, tape::loud, length, length, LEFT + 0.6F, ALL + 1.6F, WIDE - 1.2F, TALL - 3.2F, Canvas.SOFT, Canvas.SOFT);
        // What isn't chosen is paler, and the handles are on top of everything.
        float x = LEFT - HANDLE, wide = WIDE + 2 * HANDLE;
        c.part(x, ALL, wide, TALL, 2.4F, x, ALL, first - HANDLE, ALL + TALL, Canvas.CARD & 0xFFFFFF | 0xA0000000);
        c.part(x, ALL, wide, TALL, 2.4F, second + HANDLE, ALL, x + wide, ALL + TALL, Canvas.CARD & 0xFFFFFF | 0xA0000000);
        float around = second - first + 2 * HANDLE;
        c.part(first - HANDLE, ALL, around, TALL, 2.4F, first - HANDLE, ALL, first, ALL + TALL, frame);
        c.part(first - HANDLE, ALL, around, TALL, 2.4F, second, ALL, second + HANDLE, ALL + TALL, frame);
        int ink = chosen ? Canvas.BLACK : Canvas.WHITE;
        for (float middle : new float[]{first - HANDLE / 2, second + HANDLE / 2}) c.box(middle - 0.25F, ALL + TALL / 2 - 1.6F, 0.5F, 3.2F, 0.25F, ink);
        float line = place(at);
        c.box(line - 0.35F, ALL - 1, 0.7F, TALL + 2, 0.35F, Canvas.BLUE);
    }
}
