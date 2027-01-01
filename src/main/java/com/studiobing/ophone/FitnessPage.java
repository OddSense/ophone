package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The three rings of today, any other day hour by hour, how it's been going, and the medals. */
final class FitnessPage extends Page {
    /** Followed by the medal that should be open. */
    static final String AWARD = "award:";
    static final int STEPS = 0xFFA78BFA, DISTANCE = 0xFF64D2FF;
    private static final int CARD = 0xFF1C1C1E, GRID = 0xFF3A3A3D;
    private static final float LEFT = Rows.LEFT, GAP = 3, IN = 3.6F, WEEK = 26, WEEK_HIGH = 15, GOALS = 62;
    private static float WIDE, RIGHT, HALF;

    static {
        Canvas.fit(() -> {
            WIDE = Rows.WIDE;
            RIGHT = Rows.RIGHT;
            HALF = (WIDE - GAP) / 2;
        });
    }

    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("EEEE, MMM d"), DAY = DateTimeFormatter.ofPattern("EEE, MMM d"), LONG = DateTimeFormatter.ofPattern("MMMM d, yyyy");
    private static final int GROW = 1300, PARTY = 4200;

    private enum Place { SUMMARY, DAY, AWARDS, MEDAL }

    private Place place = Place.SUMMARY, before = Place.SUMMARY;
    private final Slide slide = new Slide();
    private final Scroll day = new Scroll(), awards = new Scroll();
    private LocalDate date = LocalDate.now(), week = start(date);
    private Award medal = Award.RINGS;
    /** How far the medal is turned, how fast it still turns, and whether the finger has it. */
    private float turned, spin;
    private boolean holds, pushes, across;
    private float pushed;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean goals;
    private final Pull sheet = new Pull();
    private long since, party, drawn;
    private List<Trend> trends = List.of();

    /** @param change how much more or less it was lately, or 0 */
    private record Trend(String name, int color, String value, String unit, float change) {
    }

    FitnessPage(Phone phone) {
        super(phone, App.FITNESS);
    }

    @Override
    boolean night() {
        return true;
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void opened() {
        since = Util.getMeasuringTimeMs();
        place = Place.SUMMARY;
        slide.stop();
        goals = false;
        scroll.at = 0;
        trends = trends();
    }

    @Override
    void closed() {
        goals = false;
        party = 0;
    }

    @Override
    void start(String how) {
        if (!how.startsWith(AWARD)) return;
        for (Award one : Award.values()) if (one.name().equals(how.substring(AWARD.length()))) medal = one;
        turned = 0;
        spin = 1.1F;
        before = place = Place.MEDAL;
    }

    private void go(Place to, boolean deeper) {
        before = place;
        place = to;
        slide.go(deeper);
    }

    private void show(LocalDate day) {
        date = day;
        week = start(day);
        this.day.at = 0;
        since = Util.getMeasuringTimeMs();
        go(Place.DAY, true);
    }

    @Override
    boolean back() {
        if (party != 0) party = 0;
        else if (goals) goals = false;
        else if (place == Place.MEDAL) go(Place.AWARDS, false);
        else if (place != Place.SUMMARY) go(Place.SUMMARY, false);
        else return false;
        return true;
    }

    private static LocalDate start(LocalDate of) {
        return of.with(TemporalAdjusters.previousOrSame(WeekFields.of(Locale.getDefault()).getFirstDayOfWeek()));
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        if (goals || party != 0) return false;
        return place == Place.MEDAL ? at.y > Canvas.LIST && at.y < 108 : place == Place.DAY && at.y >= WEEK && at.y < WEEK + WEEK_HIGH;
    }

    @Override
    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        across = false;
        holds = place == Place.MEDAL;
        pushes = !holds;
        spin = 0;
    }

    @Override
    void drag(Vector2f at) {
        float by = at.x - last.x;
        last.set(at);
        if (holds) {
            turned += by / 60;
            spin = Math.clamp(by * 0.35F, -3, 3);
        } else if (across || Math.abs(at.x - start.x) > 2) {
            across = true;
            pushed += by;
            // There's nothing after this week.
            if (pushed < 0 && !week.isBefore(start(LocalDate.now()))) pushed = Math.max(pushed, -10);
        }
    }

    @Override
    void up(Vector2f at) {
        if (pushes && !across) {
            LocalDate one = week.plusDays(Math.clamp((int) ((at.x - LEFT) / (WIDE / 7)), 0, 6));
            if (!one.isAfter(phone.fitness.today().date)) {
                if (!one.equals(date)) since = Util.getMeasuringTimeMs();
                date = one;
            }
        } else if (pushes) turn(pushed > 14 ? -1 : pushed < -14 ? 1 : 0);
        holds = pushes = false;
    }

    /** To another week. What's there now is still on its way out. */
    private void turn(int weeks) {
        if (weeks == 0 || weeks > 0 && !week.isBefore(start(LocalDate.now()))) return;
        week = week.plusWeeks(weeks);
        pushed += weeks * Canvas.WIDTH;
    }

    private double wheeled;

    @Override
    void across(Vector2f at, double right) {
        if (place != Place.DAY || at.y < WEEK || at.y > WEEK + WEEK_HIGH || Math.abs(pushed) > 2) return;
        wheeled += right;
        if (Math.abs(wheeled) < 1) return;
        turn(wheeled > 0 ? 1 : -1);
        wheeled = 0;
    }

    @Override
    void slide(float by) {
        if (goals || party != 0) return;
        switch (place) {
            case SUMMARY -> scroll.by(by);
            case DAY -> day.by(by);
            case AWARDS -> awards.by(by);
            default -> {
            }
        }
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        return goals && down > 0 && from.y > GOALS ? Page.sheet(sheet, Canvas.BOTTOM - GOALS, open -> goals = open) : null;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        if (!pushes) pushed = Phone.toward(pushed, 0, seconds * 13);
        if (!holds) {
            turned += spin * seconds;
            // It ends up facing the player.
            spin *= (float) Math.exp(-seconds * 1.6F);
            if (Math.abs(spin) < 0.35F) turned = Phone.toward(turned, Math.round(turned), seconds * 5);
        }
        sheet.go(goals, seconds * 15);
        if (slide.moves()) slide.draw(c, () -> page(c, before), () -> page(c, place));
        else page(c, place);
        Sheets.draw(c, sheet.part, GOALS, () -> goals = false, () -> goals(c));
        if (phone.fitness.party && !phone.moves()) {
            phone.fitness.party = false;
            party = now;
        }
        if (party != 0) party(c, now - party);
    }

    private void page(Canvas c, Place what) {
        c.back(Canvas.BLACK);
        switch (what) {
            case SUMMARY -> summary(c);
            case DAY -> day(c);
            case AWARDS -> awards(c);
            case MEDAL -> medal(c);
        }
    }

    /** How far the rings are on their way in. */
    private float grown() {
        float part = Math.clamp((Util.getMeasuringTimeMs() - since - 120) / (float) GROW, 0, 1);
        return 1 - (1 - part) * (1 - part) * (1 - part);
    }

    static String number(double number) {
        return String.format("%,d", Math.round(Math.floor(number + 0.0001)));
    }

    /** A large number and a small word on the same line. Returns where that ends. */
    private static float amount(Canvas c, String number, String unit, float x, float y, float size, int color) {
        float small = size * 0.62F;
        c.bold(number, x, y, size, color);
        x += c.boldWidth(number) * size + size * 0.8F;
        c.bold(unit, x, y + 7 * (size - small), small, color);
        return x + c.boldWidth(unit) * small;
    }

    private static boolean card(Canvas c, float x, float y, float wide, float high, @Nullable Runnable action) {
        boolean lit = action != null && c.lit(c.spot(x, y, wide, high, action));
        c.box(x, y, wide, high, Rows.ROUND, lit ? 0xFF2A2A2D : CARD);
        return lit;
    }

    // ---------------------------------------------------------------- the first page

    private void summary(Canvas c) {
        FitnessDay today = phone.fitness.today();
        c.clip(Canvas.LARGE, Canvas.BOTTOM);
        float y = Canvas.LARGE + 1 - scroll.at, first = y;
        y = rings(c, today, y) + GAP;
        chart(c, LEFT, y, "step_count", today.steps, STEPS, "", () -> show(today.date));
        chart(c, LEFT + HALF + GAP, y, "distance", today.blocks, DISTANCE, Canvas.say("fitness.blocks_unit"), () -> show(today.date));
        y += CHART + GAP;
        y = lately(c, y) + GAP;
        y = medals(c, y);
        scroll.fit(y - first + Pose.HOME + 2, Canvas.BOTTOM - Canvas.LARGE);
        c.clip();

        c.rect(Canvas.X, Canvas.TOP, Canvas.WIDTH, Canvas.LARGE - Canvas.TOP, Canvas.BLACK);
        c.bold(SHORT.format(today.date).toUpperCase(Locale.getDefault()), Canvas.X + 4, Canvas.TOP + 1.2F, 0.32F, Canvas.SOFT);
        c.bold(Canvas.say("summary"), Canvas.X + 4, Canvas.TOP + 5.2F, 0.8F, Canvas.WHITE);
        boolean lit = c.lit(c.spot(Canvas.RIGHT - 14, Canvas.TOP + 1, 12, 12, () -> phone.open(App.CONTACTS, "me")));
        phone.contacts.faces.portrait(c, phone.contacts.me(), Canvas.RIGHT - 13, Canvas.TOP + 2, 9.4F);
        if (lit) c.disc(Canvas.RIGHT - 13 + 4.7F, Canvas.TOP + 6.7F, 4.7F, 0x33FFFFFF);
    }

    private float rings(Canvas c, FitnessDay today, float y) {
        float high = 45;
        card(c, LEFT, y, WIDE, high, () -> show(today.date));
        c.bold(Canvas.say("activity_rings"), LEFT + IN, y + 3.4F, 0.44F, Canvas.WHITE);
        c.mark(Canvas.Mark.NEXT, RIGHT - 6, y + 2.8F, 4.2F, Canvas.SOFT);
        Rings.draw(c, LEFT + IN + 15, y + 9 + 16, 15, today.parts(), grown(), 0);
        float x = LEFT + 37.5F, at = y + 11;
        for (Fitness.Ring ring : Fitness.Ring.values()) {
            c.text(ring.title(), x, at, 0.38F, Canvas.WHITE);
            String text = number(today.total(ring)) + "/" + number(today.goals[ring.ordinal()]);
            float size = Math.min(0.5F, (RIGHT - 3 - x) / (c.boldWidth(text) + 0.8F + c.boldWidth(ring.unit()) * 0.62F));
            amount(c, text, ring.unit(), x, at + 4, size, ring.color());
            at += 10.6F;
        }
        return y + high;
    }

    private static final float CHART = 37;

    /** One number of the day, and in which hours it happened. */
    private void chart(Canvas c, float x, float y, String title, float[] hours, int color, String unit, @Nullable Runnable action) {
        card(c, x, y, HALF, CHART, action);
        c.bold(c.boldFit(Canvas.say(title), 0.42F, HALF - 6), x + IN, y + 3.4F, 0.42F, Canvas.WHITE);
        c.text(Canvas.say("today"), x + IN, y + 8.2F, 0.33F, Canvas.SOFT);
        String number = number(FitnessDay.sum(hours));
        float size = Math.min(0.7F, (HALF - 1.7F * IN) / (c.boldWidth(number) + (unit.isEmpty() ? 0 : 0.8F + c.boldWidth(unit) * 0.62F)));
        amount(c, number, unit, x + IN, y + 12.4F + (0.7F - size) * 5, size, color);
        bars(c, x + IN, y + 20, HALF - 2 * IN, 10.5F, hours, color, 0);
    }

    /** A bar for each hour, with a faint line every six of them. */
    private static void bars(Canvas c, float x, float y, float wide, float high, float[] hours, int color, float least) {
        float most = least, each = wide / hours.length, thick = each * 0.62F;
        for (float one : hours) most = Math.max(most, one);
        for (int i = 0; i <= 4; i++) c.rect(x + wide * i / 4 - 0.08F, y, 0.16F, high + 3.6F, GRID);
        c.rect(x, y + high, wide, 0.16F, GRID);
        for (int i = 0; i < hours.length; i++) {
            float up = most <= 0 ? 0 : hours[i] / most * (high - 0.6F), at = x + (i + 0.5F) * each - thick / 2;
            if (hours[i] <= 0) c.box(at, y + high - 0.75F, thick, 0.5F, 0.25F, Canvas.mix(color, Canvas.BLACK, 0.62F));
            else c.box(at, y + high - Math.max(thick, up) - 0.2F, thick, Math.max(thick, up), thick / 2, color);
        }
        // Next to each other they'd need more room than there is on half a card.
        for (int i = 0; i < 4; i += wide > 40 ? 1 : 2) c.text(hour(i * 6), x + wide * i / 4 + 0.6F, y + high + 1.2F, 0.24F, Canvas.SOFT);
    }

    private static String hour(int hour) {
        return Canvas.HALVES ? (hour % 12 == 0 ? 12 : hour % 12) + (hour < 12 ? " AM" : " PM") : hour < 10 ? "0" + hour : String.valueOf(hour);
    }

    private float lately(Canvas c, float y) {
        float high = trends.isEmpty() ? 18 : 34;
        card(c, LEFT, y, WIDE, high, null);
        c.bold(Canvas.say("trends"), LEFT + IN, y + 3.4F, 0.44F, Canvas.WHITE);
        if (trends.isEmpty()) c.text(Canvas.say("more_days"), LEFT + IN, y + 10, 0.38F, Canvas.SOFT);
        for (int i = 0; i < trends.size(); i++) {
            Trend one = trends.get(i);
            float x = LEFT + IN + i % 2 * (WIDE / 2 - 1), at = y + 10 + i / 2 * 11.5F;
            c.disc(x + 3.6F, at + 4, 3.6F, Canvas.mix(one.color, Canvas.BLACK, 0.78F));
            Canvas.Mark mark = Math.abs(one.change) < 0.03F ? Canvas.Mark.MINUS : one.change > 0 ? Canvas.Mark.UP : Canvas.Mark.DOWN;
            c.mark(mark, x + 3.6F - 2.1F, at + 4 - 2.1F, 4.2F, one.color);
            c.text(one.name, x + 9, at + 0.6F, 0.36F, Canvas.WHITE);
            float room = WIDE / 2 - 13, size = Math.min(0.38F, room / (c.boldWidth(one.value) + 0.8F + c.boldWidth(one.unit) * 0.62F));
            amount(c, one.value, one.unit, x + 9, at + 4.8F, size, one.color);
        }
        return y + high;
    }

    /** The last 7 days next to the 28 before them. Too few of them say nothing. */
    private List<Trend> trends() {
        Fitness fitness = phone.fitness;
        float[] now = new float[4], then = new float[4];
        int days = 0;
        LocalDate today = fitness.today().date;
        for (int i = 1; i <= 35; i++) {
            FitnessDay one = fitness.day(today.minusDays(i));
            if (one == null) continue;
            float[] to = i <= 7 ? now : then;
            to[0] += one.total(Fitness.Ring.MOVE);
            to[1] += one.total(Fitness.Ring.EXERCISE);
            to[2] += FitnessDay.sum(one.steps);
            to[3] += FitnessDay.sum(one.blocks);
            days += i <= 7 ? 100 : 1;
        }
        if (days / 100 < 2 || days % 100 < 5) return List.of();
        List<Trend> all = new ArrayList<>();
        String[] names = {Fitness.Ring.MOVE.title(), Fitness.Ring.EXERCISE.title(), Canvas.say("steps"), Canvas.say("distance")};
        String[] units = {Fitness.Ring.MOVE.unit(), Fitness.Ring.EXERCISE.unit(), "", ""};
        int[] colors = {Fitness.Ring.MOVE.color(), Fitness.Ring.EXERCISE.color(), STEPS, DISTANCE};
        for (int i = 0; i < 4; i++) {
            float a = now[i] / (days / 100), b = then[i] / (days % 100);
            all.add(new Trend(names[i], colors[i], number(a), Canvas.say("a_day", units[i]).strip(), b < 1 ? 0 : a / b - 1));
        }
        return all;
    }

    private float medals(Canvas c, float y) {
        float high = 34;
        card(c, LEFT, y, WIDE, high, () -> {
            awards.at = 0;
            go(Place.AWARDS, true);
        });
        c.bold(Canvas.say("awards"), LEFT + IN, y + 3.4F, 0.44F, Canvas.WHITE);
        c.mark(Canvas.Mark.NEXT, RIGHT - 6, y + 2.8F, 4.2F, Canvas.SOFT);
        List<Award> got = phone.fitness.earned();
        for (int i = 0; i < 3; i++) {
            float x = LEFT + WIDE * (i + 0.5F) / 3;
            Award one = i < got.size() ? got.get(i) : left(got, i - got.size());
            Medal.draw(c, one, x, y + 17.4F, 7, 0, i < got.size());
            c.centered(c.fit(one.title(), 0.31F, WIDE / 3 - 2), x, y + 27, 0.31F, Canvas.SOFT);
        }
        return y + high;
    }

    private static Award left(List<Award> got, int skip) {
        for (Award one : Award.values()) if (!got.contains(one) && skip-- == 0) return one;
        return Award.RINGS;
    }

    // ---------------------------------------------------------------- one day

    private void day(Canvas c) {
        LocalDate today = phone.fitness.today().date;
        FitnessDay found = phone.fitness.day(date), one = found == null ? new FitnessDay(date, phone.fitness.today().goals) : found;
        float from = WEEK + WEEK_HIGH, y = from + 1 - day.at, first = y;
        c.clip(from, Canvas.BOTTOM);
        Rings.draw(c, Canvas.MIDDLE, y + 26, 25, one.parts(), grown(), 0);
        y += 55.5F;
        for (Fitness.Ring ring : Fitness.Ring.values()) {
            c.bold(ring.title(), LEFT + 1, y, 0.44F, Canvas.WHITE);
            amount(c, number(one.total(ring)) + "/" + number(one.goals[ring.ordinal()]), ring.unit(), LEFT + 1, y + 4.6F, 0.68F, ring.color());
            c.right(Math.round(one.part(ring) * 100) + "%", RIGHT - 1, y + 6.4F, 0.42F, Canvas.SOFT);
            bars(c, LEFT + 1, y + 12, WIDE - 2, 11, one.rings[ring.ordinal()], ring.color(), 0);
            y += 31;
        }
        chart(c, LEFT, y, "step_count", one.steps, STEPS, "", null);
        chart(c, LEFT + HALF + GAP, y, "distance", one.blocks, DISTANCE, Canvas.say("fitness.blocks_unit"), null);
        y += CHART + 5;

        Rows r = new Rows(c, y);
        List<String[]> facts = new ArrayList<>();
        for (Fitness.Kind kind : Fitness.Kind.values()) if (one.kinds[kind.ordinal()] >= 1) facts.add(new String[]{kind.title(), number(one.kinds[kind.ordinal()])});
        for (int i = 0; i < one.deeds.length; i++) if (one.deeds[i] >= 1) facts.add(new String[]{Canvas.say(i == Fitness.MINED ? "fitness.mined" : i == Fitness.PLACED ? "fitness.placed" : "fitness.hits"), number(one.deeds[i])});
        if (!facts.isEmpty()) {
            r.card(facts.size());
            for (String[] fact : facts) r.fact(fact[0], fact[1]);
            r.end();
        }
        if (date.equals(today)) r.card(1).act(Canvas.say("change_goals"), Fitness.Ring.EXERCISE.color(), () -> goals = true).end();
        day.fit(r.y - first + Pose.HOME, Canvas.BOTTOM - from);
        c.clip();

        c.rect(Canvas.X, Canvas.TOP, Canvas.WIDTH, from - Canvas.TOP, Canvas.BLACK);
        c.title(date.equals(today) ? Canvas.say("today") : ChronoUnit.DAYS.between(date, today) == 1 ? Canvas.say("yesterday") : DAY.format(date), phone::back);
        for (int i = -1; i <= 1; i++) if (Math.abs(i * Canvas.WIDTH + pushed) < Canvas.WIDTH) week(c, week.plusWeeks(i), i * Canvas.WIDTH + pushed, today);
        c.rect(Canvas.X, from - 0.2F, Canvas.WIDTH, 0.2F, GRID);
    }

    /** Seven small ones, to go to another day. */
    private void week(Canvas c, LocalDate from, float right, LocalDate today) {
        float each = WIDE / 7;
        for (int i = 0; i < 7; i++) {
            LocalDate one = from.plusDays(i);
            float x = LEFT + (i + 0.5F) * each + right;
            boolean here = one.equals(date), later = one.isAfter(today);
            if (x < Canvas.X - 4 || x > Canvas.RIGHT + 4) continue;
            if (here) c.disc(x, WEEK + 2.6F, 2.3F, one.equals(today) ? Fitness.Ring.MOVE.color() : Canvas.WHITE);
            c.boldCentered(DayOfWeek.from(one).getDisplayName(TextStyle.NARROW, Locale.getDefault()), x, WEEK + 1.45F, 0.33F, here ? one.equals(today) ? Canvas.WHITE : Canvas.BLACK : one.equals(today) ? Fitness.Ring.MOVE.color() : later ? 0xFF58585C : Canvas.SOFT);
            FitnessDay day = later ? null : phone.fitness.day(one);
            Rings.draw(c, x, WEEK + 9.6F, 3.9F, day == null ? new float[3] : day.parts(), here ? grown() : 1, 0);
        }
    }

    // ---------------------------------------------------------------- goals

    private void goals(Canvas c) {
        float y = GOALS + 6;
        c.boldCentered(Canvas.say("change_goals"), Canvas.MIDDLE, y, 0.5F, Canvas.INK);
        c.glassMark(Canvas.Mark.CHECK, Canvas.RIGHT - 8.4F, y + 1.6F, 9, () -> goals = false);
        y += 11;
        for (Fitness.Ring ring : Fitness.Ring.values()) {
            int goal = phone.fitness.goal(ring);
            c.box(LEFT, y, WIDE, 20, Rows.ROUND, Canvas.CARD);
            c.boldCentered(ring.title(), Canvas.MIDDLE, y + 2.8F, 0.38F, Canvas.WHITE);
            c.boldCentered(number(goal), Canvas.MIDDLE, y + 7.2F, 0.9F, ring.color());
            c.boldCentered(ring.unit(), Canvas.MIDDLE, y + 15, 0.3F, ring.color());
            change(c, ring, Canvas.Mark.MINUS, LEFT + 9.5F, y + 10, goal > ring.least, -ring.step);
            change(c, ring, Canvas.Mark.PLUS, RIGHT - 9.5F, y + 10, goal < ring.most, ring.step);
            y += 22.6F;
        }
    }

    private void change(Canvas c, Fitness.Ring ring, Canvas.Mark mark, float x, float y, boolean may, int by) {
        boolean lit = may && c.lit(c.spot(x - 7, y - 8, 14, 16, () -> phone.fitness.goal(ring, phone.fitness.goal(ring) + by)));
        int color = may ? ring.color() : 0xFF6E6E73;
        c.disc(x, y, 5, Canvas.mix(color, Canvas.BLACK, lit ? 0.6F : 0.76F));
        c.mark(mark, x - 2.8F, y - 2.8F, 5.6F, color);
    }

    // ---------------------------------------------------------------- medals

    private void awards(Canvas c) {
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        Award[] all = Award.values();
        float y = Canvas.LIST + 3 - awards.at, first = y, high = 29;
        for (int i = 0; i < all.length; i++) {
            Award one = all[i];
            float x = LEFT + WIDE * (i % 3 + 0.5F) / 3, at = y + i / 3 * high;
            if (at + high < Canvas.LIST || at > Canvas.BOTTOM) continue;
            boolean got = phone.fitness.earned(one) != null, lit = c.lit(c.spot(x - WIDE / 6, at, WIDE / 3, high, () -> {
                medal = one;
                turned = 0;
                spin = 0.9F;
                go(Place.MEDAL, true);
            }));
            Medal.draw(c, one, x, at + 9.6F, lit ? 8.8F : 8.4F, 0, got);
            c.under(one.title(), x, at + 20, 0.33F, WIDE / 3 - 2, got ? Canvas.WHITE : Canvas.SOFT);
        }
        awards.fit(y - first + (all.length + 2) / 3 * high + 3 + Pose.HOME, Canvas.BOTTOM - Canvas.LIST);
        c.clip();
        c.rect(Canvas.X, Canvas.TOP, Canvas.WIDTH, Canvas.LIST - Canvas.TOP, Canvas.BLACK);
        c.title(Canvas.say("awards"), phone::back);
    }

    private void medal(Canvas c) {
        LocalDate day = phone.fitness.earned(medal);
        boolean got = day != null;
        float y = 66;
        if (got) c.art(Art.GLOW, Canvas.MIDDLE - 46, y - 46, 92, 92, 0, 0x30000000 | medal.above & 0xFFFFFF);
        Medal.draw(c, medal, Canvas.MIDDLE, y, 26, turned, got);
        c.boldCentered(medal.title(), Canvas.MIDDLE, 104, 0.7F, Canvas.WHITE);
        float at = c.lines(medal.about(), 113, 0.42F, Canvas.SOFT) + 2;
        if (got) c.centered(LONG.format(day), Canvas.MIDDLE, at, 0.4F, Canvas.SOFT);
        else if (medal.grows()) {
            float part = (float) Math.clamp(medal.part(phone.fitness), 0, 1), wide = 40, x = Canvas.MIDDLE - wide / 2;
            c.box(x, at + 1, wide, 2, 1, 0xFF2C2C2F);
            if (part > 0.01F) c.box(x, at + 1, Math.max(2, wide * part), 2, 1, medal.above);
            c.centered((int) (part * 100) + "%", Canvas.MIDDLE, at + 5.4F, 0.38F, Canvas.SOFT);
        }
        c.titleButton(Canvas.Mark.BACK, false, phone::back);
    }

    // ---------------------------------------------------------------- the one moment

    /** All three are closed: they turn, light up, and let go of a few sparks. */
    private void party(Canvas c, long time) {
        float part = time / (float) PARTY;
        if (part >= 1) {
            party = 0;
            return;
        }
        float in = Math.min(1, time / 350F), out = Math.clamp((PARTY - time) / 450F, 0, 1), there = Math.min(in, out);
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> party = 0);
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(255 * there) << 24);
        if (there < 0.6F) return;
        float x = Canvas.MIDDLE, y = 72, spun = Math.clamp((time - 300) / 2300F, 0, 1);
        spun = 1 - (1 - spun) * (1 - spun) * (1 - spun);
        float glow = (float) Math.sin(Math.PI * Math.clamp((time - 500) / 2600F, 0, 1)), size = 27 + 2.4F * glow;
        Fitness.Ring[] all = Fitness.Ring.values();
        for (int i = 0; i < 3; i++) {
            float far = size * (2.3F - i * 0.45F);
            c.art(Art.GLOW, x - far, y - far, 2 * far, 2 * far, 0, Math.round(0x66 * glow) << 24 | all[i].to & 0xFFFFFF);
        }
        c.disc(x, y, size, Canvas.BLACK);
        for (int i = 0; i < 54; i++) {
            // Each on its own way, and always the same one.
            float start = 700 + i * 37 % 900, life = Math.clamp((time - start) / 1500F, 0, 1);
            if (life <= 0 || life >= 1) continue;
            double angle = i * 2.39996 + spun;
            float far = size * 0.95F + (1 - (1 - life) * (1 - life)) * (14 + i * 31 % 17), dot = (0.35F + i % 4 * 0.14F) * (1 - life);
            c.disc(x + (float) Math.sin(angle) * far, y - (float) Math.cos(angle) * far, dot, Math.round(255 * (1 - life)) << 24 | all[i % 3].to & 0xFFFFFF);
        }
        // Every one of them all the way around, however far over it they are.
        Rings.draw(c, x, y, size, new float[]{0.999F + 0.0009F, 0.999F, 0.999F}, 1, spun * 3 + 0.001F);
        float words = Math.clamp((time - 1500) / 500F, 0, 1) * out;
        if (words > 0.05F) c.boldCentered(Canvas.say("rings_closed"), Canvas.MIDDLE, 116, 0.66F, Math.round(255 * words) << 24 | 0xFFFFFF);
    }

    // ---------------------------------------------------------------- on the home screen

    static void widget(Canvas c, Phone phone, boolean large, float x, float y, float wide, float high, float round) {
        FitnessDay today = phone.fitness.today();
        c.fade(x, y, wide, high, round, 0xFF1E1E21, 0xFF0E0E10);
        float radius = high / 2 - 3.2F;
        Rings.draw(c, x + (large ? high / 2 + 0.6F : wide / 2), y + high / 2, large ? radius : Math.min(radius, wide / 2 - 3.2F), today.parts());
        if (large) {
            float at = y + high / 2 - 11.7F, left = x + high + 2.4F, room = x + wide - 2.5F - left;
            for (Fitness.Ring ring : Fitness.Ring.values()) {
                c.bold(ring.title(), left, at, 0.32F, Canvas.WHITE);
                String text = number(today.total(ring)) + "/" + number(today.goals[ring.ordinal()]);
                amount(c, text, ring.unit(), left, at + 3.2F, Math.min(0.44F, room / (c.boldWidth(text) + 0.8F + c.boldWidth(ring.unit()) * 0.62F)), ring.color());
                at += 8.6F;
            }
        }
        c.rim(x, y, wide, high, round, 0.6F);
    }
}
