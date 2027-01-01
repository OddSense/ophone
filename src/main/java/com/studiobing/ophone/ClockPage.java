package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/** The Clock app: cities, alarms, the stopwatch, and timers, each on a tab of its own. What goes on without it is in {@link Clock}. */
final class ClockPage extends Page {
    /** The bar with the tabs. */
    static final float BAR = Canvas.BOTTOM - 17, HIGH = 12.6F;
    private static float LEFT, WIDE;

    static {
        Canvas.fit(() -> {
            WIDE = Math.min(Canvas.WIDTH - 7, Canvas.TABS);
            LEFT = Canvas.MIDDLE - WIDE / 2;
        });
    }

    private static final String[] NAMES = {"clock.world", "clock.alarms", "clock.stopwatch", "clock.timers"};
    private static final Canvas.Mark[] MARKS = {Canvas.Mark.GLOBE, Canvas.Mark.ALARM, Canvas.Mark.STOPWATCH, Canvas.Mark.TIMER};
    private static final int WORLD = 0, ALARMS = 1, STOPWATCH = 2, TIMERS = 3;

    private final ClockTab[] tabs;
    private int tab = WORLD;
    /** Where the light behind the tab is, on its way to the one that's open. */
    private float light;
    private long drawn;

    ClockPage(Phone phone) {
        super(phone, App.CLOCK);
        tabs = new ClockTab[]{new CitiesTab(phone), new AlarmsTab(phone), new WatchTab(phone), new TimersTab(phone)};
    }

    private ClockTab now() {
        return tabs[tab];
    }

    private void to(int other) {
        if (other == tab) now().scroll.at = 0;
        else now().rest();
        tab = other;
    }

    @Override
    void start(String how) {
        to(switch (how) {
            case "alarm" -> ALARMS;
            case "stopwatch" -> STOPWATCH;
            case "timer" -> TIMERS;
            default -> tab;
        });
        light = tab;
    }

    @Override
    void closed() {
        now().rest();
    }

    @Override
    boolean back() {
        return now().back();
    }

    // ---------------------------------------------------------------- everything that happens is for the tab

    @Override
    boolean touches(Vector2f at) {
        return now().touches(at);
    }

    @Override
    void down(Vector2f at) {
        now().down(at);
    }

    @Override
    void drag(Vector2f at) {
        now().drag(at);
    }

    @Override
    void up(Vector2f at) {
        now().up(at);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        return now().sheet(from, down);
    }

    @Override
    void wheel(Vector2f at, double down) {
        now().wheel(at, down);
    }

    @Override
    void across(Vector2f at, double right) {
        now().across(right);
    }

    @Override
    void slide(float by) {
        now().slide(by);
    }

    @Override
    boolean typing() {
        return now().typing();
    }

    @Override
    void type(String text) {
        now().type(text);
    }

    @Override
    boolean key(KeyInput input) {
        return now().key(input);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long time = Util.getMeasuringTimeMs();
        float seconds = Math.min((time - drawn) / 1000F, 0.1F);
        drawn = time;
        c.accent = Canvas.ORANGE;
        c.back();
        now().draw(c, seconds);
        bar(c, seconds);
        now().above(c, seconds);
    }

    private void bar(Canvas c, float seconds) {
        Head.below(c, BAR - 6, Canvas.BACK);
        // A finger next to it doesn't press what's below.
        c.spot(Canvas.X, BAR, Canvas.WIDTH, Canvas.BOTTOM - BAR, () -> {
        });
        light = Phone.toward(light, tab, seconds * 16);
        float each = (WIDE - 1.6F) / NAMES.length;
        c.glass(LEFT, BAR, WIDE, HIGH, HIGH / 2, Canvas.bar(false));
        c.box(LEFT + 0.8F + light * each, BAR + 0.8F, each, HIGH - 1.6F, HIGH / 2 - 0.8F, (Canvas.isDark() ? 0x2E000000 : 0x17000000) | Canvas.INK & 0xFFFFFF);
        for (int i = 0; i < NAMES.length; i++) {
            int one = i, color = i == tab ? Canvas.ORANGE : Canvas.INK;
            float middle = LEFT + 0.8F + (i + 0.5F) * each;
            boolean lit = c.lit(c.spot(middle - each / 2, BAR, each, HIGH, () -> to(one)));
            if (lit && i != tab) c.box(middle - each / 2, BAR + 0.8F, each, HIGH - 1.6F, HIGH / 2 - 0.8F, 0x12000000 | Canvas.INK & 0xFFFFFF);
            c.mark(MARKS[i], middle - 2.8F, BAR + 1.7F, 5.6F, color);
            String name = Canvas.say(NAMES[i]);
            float size = Math.min(0.26F, (each - 2.6F) / c.boldWidth(name));
            c.boldCentered(name, middle, BAR + 8.5F, size, color);
        }
    }
}
