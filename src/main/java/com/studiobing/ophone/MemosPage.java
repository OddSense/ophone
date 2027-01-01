package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** The Voice Memos app: the folders, the recordings in them with one of them open, and the red button to make a new one. */
final class MemosPage extends Page {
    private enum Folder {
        ALL("all_memos", Canvas.Mark.WAVEFORM), FAVORITES("favorites", Canvas.Mark.HEART), DELETED("recently_deleted", Canvas.Mark.TRASH);

        final String key;
        final Canvas.Mark mark;

        Folder(String key, Canvas.Mark mark) {
            this.key = key;
            this.mark = mark;
        }
    }

    private static final float ROW = 14.5F, MORE = 31, SIDE = 4, LEFT = Canvas.X + SIDE, HEAD = 12, HIGH = 18, BAR = Canvas.END - HIGH - 1, REVEAL = 15;
    private static float RIGHT, WIDE;

    static {
        Canvas.fit(() -> {
            RIGHT = Canvas.RIGHT - SIDE;
            WIDE = RIGHT - LEFT;
        });
    }

    /** Where the wave of the open one is in its row, and how high. */
    private static final float WAVE = 14, TALL = 9;
    /** Where the sheets end up: the one that records, and the one for the speed. */
    private static final float RECORD = 48, SPEED = 114;
    private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("MMM d, yyyy");

    private record Row(Memos.Memo memo, float y, float high) {
    }

    private final Memos memos;
    private @Nullable Folder folder = Folder.ALL, before = Folder.ALL;
    private final Slide slide = new Slide();
    private final List<Row> rows = new ArrayList<>();
    /** The one that was open a moment ago, and how far both are open. */
    private Memos.@Nullable Memo shut;
    private float grown, shrinks;
    private Memos.@Nullable Memo renames, swiped, doomed;
    private final Field name = new Field(60);
    private float slid;
    private boolean menu, records, chooses, sure;
    private final Bloom bloom = new Bloom(), alert = new Bloom();
    private final Pull sheet = new Pull(), speeds = new Pull(), asks = new Pull();
    private final Slider slider = new Slider();
    private final MemoEditor editor;
    private long drawn, signed;
    /** How long the recording is, without the small steps in which it comes in. */
    private double flows;

    private enum Grab { NONE, LIST, ROW, WAVE, SPEED, EDITOR }

    private Grab grab = Grab.NONE;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean moved, goesOn;

    MemosPage(Phone phone) {
        super(phone, App.MEMOS);
        memos = phone.memos;
        editor = new MemoEditor(phone);
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void opened() {
        memos.refresh();
    }

    @Override
    void closed() {
        named();
        menu = chooses = sure = false;
        swiped = null;
        grab = Grab.NONE;
        editor.close();
        // What's being recorded goes on, and comes back as the bar at the bottom.
        records = false;
        sheet.part = 0;
    }

    @Override
    void start(String how) {
        if (!how.equals("new")) return;
        go(Folder.ALL);
        slide.stop();
        record();
    }

    private void go(@Nullable Folder to) {
        if (folder == to) return;
        named();
        before = folder;
        slide.go(to != null);
        folder = to;
        memos.open(null);
        shut = swiped = null;
        grown = shrinks = 0;
        scroll.at = 0;
    }

    private void record() {
        named();
        memos.start();
        flows = 0;
        records = memos.recorder.on();
    }

    private void finish() {
        Memos.Memo memo = memos.stop();
        records = false;
        if (memo == null) return;
        if (folder == Folder.FAVORITES) go(Folder.ALL);
        scroll.at = 0;
        select(memo);
    }

    private void select(Memos.@Nullable Memo memo) {
        named();
        if (memo == memos.open()) return;
        shut = memos.open();
        shrinks = grown;
        grown = 0;
        memos.open(memo);
    }

    /** Whether it says itself that something's being recorded. */
    boolean signs() {
        return Util.getMeasuringTimeMs() - signed < 200;
    }

    private void sign() {
        signed = Util.getMeasuringTimeMs();
        if (memos.recorder.records()) memos.recorder.seen();
    }

    @Override
    boolean back() {
        if (memos.trouble()) memos.understood();
        else if (menu) menu = false;
        else if (sure) sure = false;
        else if (chooses) chooses = false;
        else if (editor.isOpen()) editor.cancel();
        else if (records) records = false;
        else if (renames != null) renames = null;
        else if (memos.open() != null) select(null);
        else if (folder != null) go(null);
        else return false;
        swiped = null;
        return true;
    }

    // ---------------------------------------------------------------- a new name

    private void rename(Memos.Memo memo) {
        renames = memo;
        name.set(memo.title, true);
        name.focused = true;
    }

    /** Takes the new name, whatever ended writing it. */
    private void named() {
        if (renames != null) memos.rename(renames, name.text);
        renames = null;
    }

    @Override
    boolean typing() {
        return renames != null;
    }

    @Override
    void type(String text) {
        name.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (renames == null) return false;
        if (input.isEnter()) named();
        else name.key(input);
        return true;
    }

    // ---------------------------------------------------------------- the finger

    private boolean plain() {
        return !menu && !sure && !memos.trouble() && !records && !editor.isOpen() && !chooses;
    }

    @Override
    boolean touches(Vector2f at) {
        if (editor.isOpen()) return editor.touches(at);
        if (chooses) return slider.has(at);
        return plain() && folder != null && at.y >= Canvas.LIST && at.y < (bar() ? BAR : Canvas.END);
    }

    private @Nullable Row row(Vector2f at) {
        for (Row row : rows) if (at.y >= row.y && at.y < row.y + row.high) return row;
        return null;
    }

    private boolean onWave(Vector2f at) {
        Row row = row(at);
        return row != null && row.memo == memos.open() && memos.player.tape() != null && at.y > row.y + WAVE - 1 && at.y < row.y + WAVE + TALL + 1.5F;
    }

    @Override
    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        moved = false;
        if (editor.isOpen()) {
            grab = Grab.EDITOR;
            editor.down(at);
        } else if (chooses) {
            grab = Grab.SPEED;
            quick(slider.grab(at, part(memos.player.speed())));
        } else if (onWave(at)) {
            grab = Grab.WAVE;
            goesOn = memos.player.playing();
            memos.player.pause();
            seek(at);
        } else grab = Grab.LIST;
    }

    private void seek(Vector2f at) {
        Tape tape = memos.player.tape();
        if (tape != null) memos.player.seek(Math.clamp((at.x - LEFT) / WIDE, 0, 1) * tape.seconds());
    }

    @Override
    void drag(Vector2f at) {
        if (!moved && at.distance(start) > 2.5F) {
            moved = true;
            Row row = row(start);
            if (grab == Grab.LIST && row != null && row.memo != memos.open() && Math.abs(at.x - start.x) > Math.abs(at.y - start.y)) {
                grab = Grab.ROW;
                if (swiped != row.memo) slid = 0;
                swiped = row.memo;
            }
        }
        switch (grab) {
            case EDITOR -> editor.drag(at);
            case SPEED -> quick(slider.to(at));
            case WAVE -> seek(at);
            case ROW -> slid = Within.of(slid + at.x - last.x, -Canvas.WIDTH, 0);
            case LIST -> {
                if (moved) slide(last.y - at.y);
            }
            default -> {
            }
        }
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        Grab was = grab;
        grab = Grab.NONE;
        switch (was) {
            case EDITOR -> editor.up();
            case SPEED -> slider.let();
            case WAVE -> {
                if (goesOn) memos.player.play();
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
            if (row != null && row.memo == swiped && at.x > Canvas.RIGHT + slid) delete(swiped);
            swiped = null;
            return;
        }
        if (renames != null) named();
        else if (row != null && row.memo != memos.open()) select(row.memo);
        else if (row != null && at.y < row.y + 8 && folder != Folder.DELETED) rename(row.memo);
        else if (row != null && at.y < row.y + WAVE - 1) select(null);
    }

    private void delete(Memos.Memo memo) {
        if (memo == null) return;
        swiped = null;
        if (folder == Folder.DELETED) {
            doomed = memo;
            sure = true;
        } else memos.delete(memo);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (menu || sure || memos.trouble()) return null;
        if (editor.isOpen()) return editor.sheet(down);
        if (chooses) return down > 0 && from.y > SPEED ? Page.sheet(speeds, Canvas.BOTTOM - SPEED, open -> chooses = open) : null;
        if (records) return down > 0 && from.y > RECORD ? Page.sheet(sheet, Canvas.BOTTOM - RECORD, open -> records = open) : null;
        // The bar at the bottom is the top of that sheet while something's recorded.
        return memos.recorder.on() && bar() && down < 0 && from.y >= BAR ? Page.sheet(sheet, Canvas.BOTTOM - RECORD, open -> records = open) : null;
    }

    @Override
    void slide(float by) {
        if (plain()) scroll.by(by);
    }

    // ---------------------------------------------------------------- everything

    @Override
    void draw(Canvas c) {
        long now = System.nanoTime();
        float seconds = Math.min((now - drawn) / 1e9F, 0.1F);
        drawn = now;
        grown = Phone.toward(grown, memos.open() == null ? 0 : 1, seconds * 15);
        shrinks = Phone.toward(shrinks, 0, seconds * 15);
        if (shrinks == 0) shut = null;
        sheet.go(records, seconds * 14);
        speeds.go(chooses, seconds * 15);
        asks.go(sure, seconds * 15);
        Recorder.Take take = memos.recorder.take();
        if (take == null) records = false;
        else {
            // It follows what has really been written, only smoothly.
            if (memos.recorder.records()) flows += seconds;
            flows += (take.seconds() - flows) * Math.min(1, seconds * 6);
        }
        slide.draw(c, () -> folder(c, before), () -> folder(c, folder));
        if (bloom.go(menu && memos.open() != null)) {
            if (menu && memos.open() != null) menu(c, memos.open());
            else bloom.leave(c);
        }
        Sheets.draw(c, speeds.part, SPEED, () -> chooses = false, () -> speed(c));
        if (speeds.part == 0) slider.gone();
        if (take != null || sheet.part > 0) Sheets.draw(c, sheet.part, RECORD, () -> records = false, () -> recording(c, take));
        editor.draw(c, seconds);
        Sheets.choose(c, asks.part, "", () -> sure = false, List.of(new Sheets.Choice(Canvas.say("delete_forever"), Canvas.RED, () -> {
            sure = false;
            if (doomed != null) memos.forget(doomed);
        })));
        if (alert.go(memos.trouble())) trouble(c);
    }

    private void folder(Canvas c, @Nullable Folder which) {
        if (which == null) folders(c);
        else list(c, which);
    }

    private List<Memos.Memo> in(Folder which) {
        return switch (which) {
            case ALL -> memos.shown();
            case FAVORITES -> memos.favorites();
            case DELETED -> memos.deleted();
        };
    }

    private void folders(Canvas c) {
        c.grouped();
        Rows r = new Rows(c, Canvas.LARGE + 2);
        r.card(Folder.values().length);
        for (Folder one : Folder.values()) r.more(one.mark, one == Folder.FAVORITES ? Canvas.PINK : one == Folder.DELETED ? 0xFF8E8E93 : Canvas.BLUE, Canvas.say(one.key), String.valueOf(in(one).size()), () -> go(one));
        r.end();
        c.large(Canvas.say("app.memos"));
        if (memos.recorder.on()) bar(c);
    }

    /** Whether the bar for recording is there. */
    private boolean bar() {
        return folder == null ? memos.recorder.on() : folder != Folder.DELETED || memos.recorder.on();
    }

    private void list(Canvas c, Folder which) {
        c.back();
        List<Memos.Memo> all = in(which);
        boolean now = which == folder;
        if (now) rows.clear();
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        float at = now ? scroll.at : 0, y = Canvas.LIST - at;
        c.bold(Canvas.say(which.key), LEFT, y + 1.5F, c.boldWidth(Canvas.say(which.key)) * 0.8F > WIDE ? 0.7F : 0.8F, Canvas.INK);
        y += HEAD;
        if (!all.isEmpty()) c.rect(LEFT, y - 0.12F, Canvas.RIGHT - LEFT, 0.24F, Canvas.LINE);
        for (Memos.Memo memo : all) {
            float open = memo == memos.open() ? grown : memo == shut ? shrinks : 0, high = ROW + MORE * open;
            if (now) rows.add(new Row(memo, y, high));
            if (y < Canvas.BOTTOM && y + high > Canvas.LIST) row(c, memo, y, high, open);
            y += high;
        }
        if (now) scroll.fit(y + at - Canvas.LIST + (bar() ? Canvas.BOTTOM - BAR + 3 : 8), Canvas.BOTTOM - Canvas.LIST);
        if (all.isEmpty()) c.lines(Canvas.say(which == Folder.FAVORITES ? "no_favorites" : "no_memos"), 80, 0.55F, Canvas.SOFT);
        c.clip();
        // The small title takes over once the large one is gone.
        c.rect(Canvas.X, Canvas.TOP, Canvas.WIDTH, Canvas.LIST - Canvas.TOP, Canvas.BACK);
        float small = Math.clamp((at - 5) / 4, 0, 1);
        if (small > 0) c.boldCentered(Canvas.say(which.key), Canvas.MIDDLE, Canvas.TOP + 3.7F, 0.5F, Math.round(255 * small) << 24 | Canvas.INK & 0xFFFFFF);
        c.titleButton(Canvas.Mark.BACK, false, () -> go(null));
        if (which != Folder.DELETED || memos.recorder.on()) bar(c);
    }

    private static String day(long time) {
        LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault());
        String when = Canvas.when(time);
        return when.contains("/") ? LONG.format(at) : when;
    }

    private void row(Canvas c, Memos.Memo memo, float y, float high, float open) {
        float title = 0.45F, small = 0.37F, by = memo == swiped ? slid : 0;
        boolean gone = memo.deleted > 0, lit = plain() && grab == Grab.NONE && open == 0 && swiped == null && c.mouse != null && c.mouse.y >= Math.max(y, Canvas.LIST) && c.mouse.y < y + high && (!bar() || c.mouse.y < BAR);
        if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, high, Canvas.isDark() ? 0xFF1C1C1E : 0xFFEFEFF2);
        if (by < 0) {
            c.rect(Canvas.RIGHT + by, y, -by, high, Canvas.RED);
            float size = 6.4F, x = Math.max(Canvas.RIGHT + by + (Math.min(-by, REVEAL) - size) / 2, Canvas.RIGHT + by);
            if (-by > size) c.mark(Canvas.Mark.TRASH, x, y + (high - size) / 2, size, Canvas.WHITE);
        }
        c.sides(Canvas.X, Canvas.RIGHT + by);
        float x = LEFT + by, room = WIDE - (open > 0 && !gone ? 12 : 0) - (memo.favorite ? 6 : 0);
        if (memo == renames) write(c, x, y + 1.9F, WIDE - 12);
        else {
            String text = c.boldFit(memo.title, title, room);
            c.bold(text, x, y + 3.2F, title, Canvas.INK);
            if (memo.favorite) c.mark(Canvas.Mark.HEART, x + c.boldWidth(text) * title + 1.8F, y + 3.1F, 3.5F, Canvas.PINK);
        }
        c.text(day(memo.made), x, y + 8.8F, small, Canvas.SOFT);
        if (open < 1) c.right(gone ? Canvas.say("days_left", Memos.left(memo)) : CallsPage.length((int) Math.round(memo.seconds)), RIGHT + by, y + 8.8F, small, fade(Canvas.SOFT, 1 - open));
        c.sides(Canvas.X, Canvas.RIGHT);
        if (open > 0) {
            c.clip(Math.max(Canvas.LIST, y), Math.min(Canvas.BOTTOM, y + high));
            inside(c, memo, y, open);
            c.clip(Canvas.LIST, Canvas.BOTTOM);
        }
        c.rect(LEFT, y + high - 0.12F, Canvas.RIGHT - LEFT, 0.24F, Canvas.LINE);
    }

    private static int fade(int color, float part) {
        return Math.round((color >>> 24) * Math.clamp(part, 0, 1)) << 24 | color & 0xFFFFFF;
    }

    /** The title, while it's written. */
    private void write(Canvas c, float x, float y, float wide) {
        c.box(x - 1.5F, y - 0.6F, wide + 1.5F, 6.4F, 2, Canvas.FILL);
        name.draw(c, x - 4, y - 0.6F, wide + 4, 6.4F, "", 0);
    }

    /** Its wave to look through and everything to play it. */
    private void inside(Canvas c, Memos.Memo memo, float y, float open) {
        TapePlayer player = memos.player;
        boolean here = memo == memos.open(), gone = memo.deleted > 0;
        Tape tape = here ? player.tape() : null;
        double length = tape == null ? memo.seconds : tape.seconds(), at = here ? player.at() : 0;
        int blue = fade(Canvas.BLUE, open), ink = fade(Canvas.INK, open), soft = fade(Canvas.SOFT, open);
        float top = y + WAVE, middle = y + 36.4F;
        MemoWave.whole(c, tape == null ? seconds -> 0 : tape::loud, length, at, LEFT, top, WIDE, TALL, blue, fade(Canvas.FAINT, open));
        c.text(CallsPage.length((int) at), LEFT, top + TALL + 2.2F, 0.32F, soft);
        c.right("-" + CallsPage.length((int) Math.round(Math.max(0, length - at))), RIGHT, top + TALL + 2.2F, 0.32F, soft);
        // Whatever is still on its way in or out can't be pressed yet.
        int spots = c.spots.size();
        MemoWave.jump(c, false, Canvas.MIDDLE - 14, middle, 8, ink, () -> player.seek(player.at() - TapePlayer.JUMP));
        press(c, player.playing() && here ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, Canvas.MIDDLE, middle, 9.4F, ink, player::toggle);
        MemoWave.jump(c, true, Canvas.MIDDLE + 14, middle, 8, ink, () -> player.seek(player.at() + TapePlayer.JUMP));
        if (gone) {
            press(c, Canvas.Mark.UNDO, LEFT + 3, middle, 6.2F, blue, () -> memos.recover(memo));
            press(c, Canvas.Mark.TRASH, RIGHT - 3, middle, 6.2F, fade(Canvas.RED, open), () -> delete(memo));
        } else {
            press(c, Canvas.Mark.SPEED, LEFT + 3, middle, 6.2F, blue, () -> chooses = true);
            press(c, Canvas.Mark.TRASH, RIGHT - 3, middle, 6.2F, blue, () -> delete(memo));
            boolean lit = c.lit(c.spot(RIGHT - 9, y + 1, 11, 10, () -> menu = true));
            c.disc(RIGHT - 3, y + 5.4F, 3.1F, fade(lit ? Canvas.GRAY : Canvas.FILL, open));
            c.mark(Canvas.Mark.MORE, RIGHT - 5.1F, y + 3.3F, 4.2F, blue);
        }
        if (!here || open < 0.9F) while (c.spots.size() > spots) c.spots.removeLast();
    }

    /** A symbol that's a button on its own. */
    static void press(Canvas c, Canvas.Mark mark, float x, float y, float size, int color, Runnable action) {
        boolean lit = c.lit(c.spot(x - 5, y - 5, 10, 10, action));
        c.mark(mark, x - size / 2, y - size / 2, size, lit ? Canvas.mix(color, Canvas.SOFT, 0.5F) : color);
    }

    // ---------------------------------------------------------------- the red button

    private void bar(Canvas c) {
        int back = (folder == null ? Canvas.GROUND : Canvas.BACK) & 0xFFFFFF;
        c.fade(Canvas.X, BAR - 10, Canvas.WIDTH, Canvas.BOTTOM - BAR + 10, 0, back, 0xB8000000 | back, 0xF0000000 | back);
        c.spot(Canvas.X, BAR, Canvas.WIDTH, Canvas.END - BAR, () -> {
        });
        float middle = BAR + HIGH / 2;
        c.glass(LEFT, BAR, WIDE, HIGH, HIGH / 2, Canvas.bar(false));
        Recorder.Take take = memos.recorder.take();
        if (take == null) {
            boolean lit = c.lit(c.spot(Canvas.MIDDLE - 9, BAR, 18, HIGH, this::record));
            c.disc(Canvas.MIDDLE, middle, 7.2F, Canvas.isDark() ? 0xFFE5E5EA : 0xFFC7C7CC);
            c.disc(Canvas.MIDDLE, middle, 6.45F, Canvas.isDark() ? 0xFF1E1E22 : Canvas.WHITE);
            c.disc(Canvas.MIDDLE, middle, 5.7F, lit ? Canvas.mix(Canvas.RED, Canvas.WHITE, 0.2F) : Canvas.RED);
            return;
        }
        if (sheet.part > 0.5F) return;
        // Small, while somebody looks at something else.
        c.spot(LEFT, BAR, WIDE, HIGH, () -> records = true);
        boolean on = memos.recorder.records();
        if (on) MemoWave.last(c, take.levels, LEFT + 5, middle - 3, 6, MemoLive.RED);
        else c.mark(Canvas.Mark.PAUSE, LEFT + 4.6F, middle - 3, 6, MemoLive.RED);
        c.bold(c.boldFit(take.title, 0.42F, 26), LEFT + 14, middle - 4.1F, 0.42F, Canvas.INK);
        c.text(CallsPage.length((int) flows), LEFT + 14, middle + 0.9F, 0.37F, MemoLive.RED);
        Island.button(c, on ? Canvas.Mark.PAUSE : Canvas.Mark.MIC, RIGHT - 21, middle, 10.5F, Canvas.FILL, Canvas.INK, on ? memos.recorder::pause : memos.recorder::resume);
        Island.button(c, Canvas.Mark.STOP, RIGHT - 8.6F, middle, 10.5F, Canvas.RED, Canvas.WHITE, this::finish);
        sign();
    }

    private void recording(Canvas c, Recorder.@Nullable Take take) {
        c.box(Canvas.MIDDLE - 4.5F, RECORD + 1.8F, 9, 0.9F, 0.45F, Canvas.FAINT);
        if (take == null) return;
        boolean on = memos.recorder.records();
        c.boldCentered(c.boldFit(take.title, 0.52F, WIDE), Canvas.MIDDLE, RECORD + 7.5F, 0.52F, Canvas.INK);
        c.centered(Canvas.say(on ? "recording" : "paused"), Canvas.MIDDLE, RECORD + 13.6F, 0.37F, on ? Canvas.RED : Canvas.SOFT);
        float wave = RECORD + 24, high = 26;
        MemoWave.near(c, seconds -> take.levels.at((int) (seconds * Levels.RATE)), flows, flows, wave, high, 0, Double.MAX_VALUE, on ? Canvas.RED : Canvas.mix(Canvas.RED, Canvas.SOFT, 0.5F), 0);
        c.rect(Canvas.MIDDLE, wave + high / 2 - 0.12F, Canvas.WIDTH / 2F, 0.24F, Canvas.LINE);
        MemoWave.ruler(c, flows, wave + high + 4, Canvas.FAINT);
        MemoWave.line(c, Canvas.MIDDLE, wave - 2, high + 4, Canvas.BLUE);
        MemoWave.clock(c, flows, Canvas.MIDDLE, RECORD + 67.5F, 0.92F, Canvas.INK);
        if (take.silent()) c.centered(Canvas.say("no_microphone_sound"), Canvas.MIDDLE, RECORD + 77.5F, 0.37F, Canvas.ORANGE);
        float middle = Canvas.END - 11;
        if (on) {
            boolean lit = c.lit(c.spot(Canvas.MIDDLE - 9, middle - 9, 18, 18, memos.recorder::pause));
            c.disc(Canvas.MIDDLE, middle, 8.2F, Canvas.mix(Canvas.CARD, Canvas.RED, lit ? 0.34F : 0.2F));
            c.mark(Canvas.Mark.PAUSE, Canvas.MIDDLE - 4.6F, middle - 4.6F, 9.2F, Canvas.RED);
        } else {
            boolean lit = c.lit(c.spot(Canvas.MIDDLE - 12, middle - 6, 24, 12, memos.recorder::resume));
            c.box(Canvas.MIDDLE - 12, middle - 5.5F, 24, 11, 5.5F, Canvas.mix(Canvas.CARD, Canvas.RED, lit ? 0.34F : 0.2F));
            c.boldCentered(Canvas.say("resume"), Canvas.MIDDLE, middle - 1.6F, 0.45F, Canvas.RED);
        }
        c.button(Canvas.say("done"), RIGHT - 16, middle - 5.5F, 16, 11, Canvas.BLUE, this::finish);
        if (sheet.part > 0.5F) sign();
    }

    // ---------------------------------------------------------------- what can be done with one

    private void menu(Canvas c, Memos.Memo memo) {
        Row row = rows.stream().filter(one -> one.memo == memo).findFirst().orElse(null);
        if (row == null) {
            menu = false;
            return;
        }
        float wide = 47, line = 11.5F, high = 5 * line, x = RIGHT - wide, y = Within.of(row.y + 10, Canvas.LIST, Canvas.END - high - 2);
        boolean favorite = memo.favorite;
        bloom.draw(c, Bloom.Plate.disc(RIGHT - 3, row.y + 5.4F, 6.2F), new Bloom.Plate(x, y, wide, high, 6), Canvas.sheet(), false, () -> menu = false, on -> {
            choice(on, Canvas.Mark.PENCIL, "rename", x, y, wide, line, Canvas.INK, () -> rename(memo));
            choice(on, favorite ? Canvas.Mark.HEART : Canvas.Mark.HEART_OUT, favorite ? "unfavorite" : "favorite", x, y + line, wide, line, Canvas.INK, () -> memos.favorite(memo));
            choice(on, Canvas.Mark.CUT, "edit_recording", x, y + 2 * line, wide, line, Canvas.INK, () -> editor.open(memo));
            choice(on, Canvas.Mark.FOLDER, "show_in_folder", x, y + 3 * line, wide, line, Canvas.INK, () -> memos.show(memo));
            choice(on, Canvas.Mark.TRASH, "delete", x, y + 4 * line, wide, line, Canvas.RED, () -> delete(memo));
        });
    }

    private void choice(Canvas c, Canvas.Mark mark, String key, float x, float y, float wide, float high, int color, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, high, () -> {
            menu = false;
            action.run();
        }));
        if (lit) c.box(x + 1.5F, y + 1, wide - 3, high - 2, 4, Canvas.GRAY);
        c.mark(mark, x + 3.6F, y + high / 2 - 2.7F, 5.4F, color);
        c.text(Canvas.say(key), x + 12, y + high / 2 - 1.55F, 0.43F, color);
    }

    private static float part(float speed) {
        return (speed - TapePlayer.SLOWEST) / (TapePlayer.FASTEST - TapePlayer.SLOWEST);
    }

    /** In quarters, which is as fine as anybody hears. */
    private void quick(float part) {
        memos.player.speed(Math.round((TapePlayer.SLOWEST + part * (TapePlayer.FASTEST - TapePlayer.SLOWEST)) * 4) / 4F);
    }

    static String times(float speed) {
        return (speed == Math.round(speed) ? String.valueOf(Math.round(speed)) : String.valueOf(speed)) + "×";
    }

    private void speed(Canvas c) {
        // The finger is for the slider, so only what's next to it is covered.
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, SPEED - Canvas.Y, () -> chooses = false);
        c.box(Canvas.MIDDLE - 4.5F, SPEED + 1.8F, 9, 0.9F, 0.45F, Canvas.FAINT);
        c.boldCentered(Canvas.say("playback_speed"), Canvas.MIDDLE, SPEED + 6.5F, 0.48F, Canvas.INK);
        c.boldCentered(times(memos.player.speed()), Canvas.MIDDLE, SPEED + 13.5F, 0.6F, Canvas.BLUE);
        slider.draw(c, LEFT + 9, SPEED + 26, WIDE - 18, part(memos.player.speed()), Canvas.BLUE);
        c.text(times(TapePlayer.SLOWEST), LEFT, SPEED + 24.7F, 0.36F, Canvas.SOFT);
        c.right(times(TapePlayer.FASTEST), RIGHT, SPEED + 24.7F, 0.36F, Canvas.SOFT);
    }

    /** Nothing can be recorded, in the middle of everything as an iPhone says it. */
    private void trouble(Canvas c) {
        float wide = 56, high = 37, x = Canvas.MIDDLE - wide / 2, y = 62;
        alert.alert(c, new Bloom.Plate(x, y, wide, high, 8), Canvas.sheet(), 0x59, null, on -> {
            on.mark(Canvas.Mark.MIC_OFF, Canvas.MIDDLE - 3.5F, y + 4, 7, Canvas.INK);
            on.boldCentered(Canvas.say("no_microphone"), Canvas.MIDDLE, y + 14.6F, Math.min(0.44F, (wide - 8) / on.boldWidth(Canvas.say("no_microphone"))), Canvas.INK);
            on.button(Canvas.say("ok"), x + 5, y + high - 14.5F, wide - 10, 10.5F, Canvas.BLUE, memos::understood);
        });
    }
}
