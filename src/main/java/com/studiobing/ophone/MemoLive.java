package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/** The red sign that something's being recorded: in the phone's island, and in a corner of the window whenever the phone can't show it. */
final class MemoLive implements Island.Live {
    static final int RED = 0xFFFF453A;
    private final Phone phone;

    MemoLive(Phone phone) {
        this.phone = phone;
    }

    private Recorder recorder() {
        return phone.memos.recorder;
    }

    @Override
    public boolean on() {
        return recorder().on();
    }

    @Override
    public App app() {
        return App.MEMOS;
    }

    @Override
    public boolean seen(@Nullable Page page) {
        return page instanceof MemosPage memos && memos.signs();
    }

    @Override
    public void lead(Canvas c, float x, float y, float size) {
        if (recorder().records()) wave(c, recorder(), x, y, size);
        else c.mark(Canvas.Mark.PAUSE, x, y, size, RED);
    }

    /** The last moments of what's heard. */
    static void wave(Canvas c, Recorder recorder, float x, float y, float size) {
        Recorder.Take take = recorder.take();
        if (take == null) return;
        MemoWave.last(c, take.levels, x, y, size, RED);
        recorder.seen();
    }

    private String time() {
        Recorder.Take take = recorder().take();
        return CallsPage.length(take == null ? 0 : (int) take.seconds());
    }

    @Override
    public void trail(Canvas c, float right, float y, float high) {
        c.boldRight(time(), right, y + 0.85F, 0.36F, RED);
        if (recorder().records()) recorder().seen();
    }

    @Override
    public float room(Canvas c) {
        return c.boldWidth(time()) * 0.36F;
    }

    @Override
    public float high() {
        return 20;
    }

    @Override
    public void large(Canvas c, float x, float y, float wide, float high) {
        Recorder recorder = recorder();
        Recorder.Take take = recorder.take();
        if (take == null) return;
        float middle = y + high / 2 + 1.5F;
        c.bold(c.boldFit(take.title, 0.46F, 34), x + 5, middle - 4, 0.46F, Canvas.WHITE);
        c.text(time(), x + 5, middle + 1.4F, 0.36F, RED);
        if (recorder.records()) wave(c, recorder, x + 14, middle + 0.9F, 3.6F);
        Island.button(c, recorder.records() ? Canvas.Mark.PAUSE : Canvas.Mark.MIC, x + wide - 21, middle, 10, 0xFF3A3A3C, Canvas.WHITE, recorder.records() ? recorder::pause : recorder::resume);
        Island.button(c, Canvas.Mark.STOP, x + wide - 9, middle, 10, 0xFFFF3B30, Canvas.WHITE, phone.memos::stop);
    }
}
