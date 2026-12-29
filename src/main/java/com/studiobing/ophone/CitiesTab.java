package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** What time it is in other cities, and in Minecraft. */
final class CitiesTab extends ClockTab {
    private static final float ROW = 18.5F, LINE = 8.6F, HEADING = 7;
    private static final DateTimeFormatter HALF = DateTimeFormatter.ofPattern("a");
    private final Swipe swipe = new Swipe(scroll);
    private boolean edits;
    /** How far the rows have made room for the buttons to change them. */
    private float room;
    /** A row that's on its way to another place, and how far its middle is from the finger. */
    private @Nullable String moved;
    private float movedY, off;

    private final Tray tray = new Tray();
    private final Field search = new Field(30);
    private final Page.Scroll list = new Page.Scroll();
    private boolean letters;

    CitiesTab(Phone phone) {
        super(phone);
        search.accent = Canvas.ORANGE;
    }

    @Override
    void rest() {
        edits = false;
        moved = null;
        swipe.rest();
        tray.gone();
        search.focused = false;
    }

    @Override
    boolean back() {
        if (tray.isOpen()) tray.close();
        else if (edits) edits = false;
        else return false;
        search.focused = false;
        swipe.rest();
        return true;
    }

    // ---------------------------------------------------------------- the finger

    /** The three lines at the end of a row, which move it. */
    private @Nullable String grip(Vector2f at) {
        if (!edits || at.x < Canvas.RIGHT - 14 || at.y < Head.UNDER || at.y > END) return null;
        int row = (int) Math.floor((at.y - Head.LIST + scroll.at) / ROW);
        return row < 0 || row >= clock.cities().size() ? null : clock.cities().get(row);
    }

    private boolean onLetters(Vector2f at) {
        return tray.rests() && search.text.isBlank() && at.x > Canvas.RIGHT - 7 && at.y > Tray.LIST + 11;
    }

    @Override
    boolean touches(Vector2f at) {
        return tray.shows() ? onLetters(at) : grip(at) != null || swipe.touches(at);
    }

    @Override
    void down(Vector2f at) {
        letters = onLetters(at);
        moved = tray.shows() ? null : grip(at);
        if (letters) letter(at);
        else if (moved != null) {
            movedY = Head.LIST - scroll.at + clock.cities().indexOf(moved) * ROW;
            off = at.y - movedY;
        } else swipe.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (letters) letter(at);
        else if (moved != null) {
            movedY = Math.clamp(at.y - off, Head.UNDER, END - ROW);
            int to = Math.clamp(Math.round((movedY - Head.LIST + scroll.at) / ROW), 0, clock.cities().size() - 1);
            if (to != clock.cities().indexOf(moved)) clock.move(moved, to);
        } else swipe.drag(at);
    }

    @Override
    void up(Vector2f at) {
        if (moved == null && !letters) swipe.up(at);
        moved = null;
        letters = false;
    }

    @Override
    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return tray.sheet(from, down, from.y > Tray.LIST + 10 && list.at > 0);
    }

    @Override
    void slide(float by) {
        (tray.shows() ? list : scroll).by(by);
    }

    @Override
    boolean typing() {
        return tray.isOpen() && search.focused;
    }

    @Override
    void type(String text) {
        search.type(text);
        list.at = 0;
    }

    @Override
    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (!input.isEnter()) search.key(input);
        else {
            // The only one left is the one that's meant.
            List<Cities.City> found = found();
            if (found.size() == 1) add(found.getFirst().name());
            else search.focused = false;
        }
        list.at = 0;
        return true;
    }

    // ---------------------------------------------------------------- the list

    @Override
    void draw(Canvas c, float seconds) {
        room = Phone.toward(room, edits ? 1 : 0, seconds * 16);
        List<String> all = clock.cities();
        float y = Head.LIST - scroll.at;
        c.clip(Head.UNDER, Canvas.BOTTOM);
        swipe.begin(Head.UNDER, END);
        Head.large(c, Canvas.say("clock.world"), scroll.at);
        ZonedDateTime now = ZonedDateTime.now();
        if (!all.isEmpty()) c.rect(Canvas.X + 4, y, Canvas.WIDTH - 4, 0.25F, Canvas.LINE);
        for (String name : List.copyOf(all)) {
            float top = y;
            if (!name.equals(moved)) swipe.row(c, name, top, ROW, null, () -> clock.remove(name), () -> row(c, name, now, top));
            y += ROW;
        }
        if (moved != null) {
            c.box(Canvas.X, movedY, Canvas.WIDTH, ROW, 0, Canvas.CARD);
            row(c, moved, now, movedY);
        }
        fit(y + scroll.at - Canvas.TOP);
        c.clip();
        if (all.isEmpty()) nothing(c, "no_cities");
        Head.over(c, Canvas.say("clock.world"), scroll.at, Canvas.BACK);
        if (!all.isEmpty() || edits) Pieces.word(c, Canvas.say(edits ? "done" : "edit"), Canvas.X + 3.3F, Pieces.LINE, edits ? Canvas.ORANGE : Canvas.INK, () -> {
            edits = !edits;
            swipe.rest();
        });
        c.titleButton(Canvas.Mark.PLUS, true, () -> {
            tray.open();
            search.set("", false);
            search.focused = false;
            list.at = 0;
        });
    }

    private void row(Canvas c, String name, ZonedDateTime now, float y) {
        boolean world = name.equals(Clock.WORLD);
        var game = MinecraftClient.getInstance().world;
        Cities.City city = world ? null : Cities.of(name);
        String title = world ? Canvas.say("minecraft") : name, above, time, half = "";
        if (city != null) {
            ZonedDateTime there = now.withZoneSameInstant(city.zone());
            above = away(now, there);
            time = Canvas.TIME.format(there);
            if (Canvas.HALVES) half = HALF.format(there);
        } else if (game == null) {
            above = time = "–";
        } else {
            long ticks = game.getTimeOfDay();
            int minute = Clock.minute(ticks);
            LocalTime there = LocalTime.of(minute / 60, minute % 60);
            above = Canvas.say("day", Math.floorDiv(ticks, 24_000L) + 1);
            time = Canvas.TIME.format(there);
            if (Canvas.HALVES) half = HALF.format(there);
        }
        float left = Canvas.X + 4 + room * 8.5F, right = Canvas.RIGHT - 4, large = 1.12F, small = 0.54F, base = y + 14.2F;
        if (room > 0.02F) {
            Pieces.minus(c, Canvas.X - 5 + room * 12, y + ROW / 2, () -> swipe.show(name));
            int color = Math.round(255 * room) << 24 | Canvas.FAINT & 0xFFFFFF;
            for (int i = -1; i <= 1; i++) c.box(Canvas.RIGHT - 10.4F, y + ROW / 2 + i * 1.6F - 0.25F, 6, 0.5F, 0.25F, color);
        }
        // While the list is being changed, there's only room for the names.
        int ink = Math.round(255 * (1 - room)) << 24 | Canvas.INK & 0xFFFFFF;
        float wide = half.isEmpty() ? 0 : c.width(half) * small + 0.8F, start = right - wide - Letters.LIGHT.width(time) * large;
        if (room < 0.98F) {
            c.text(Letters.LIGHT.of(time), start, base - 7 * large, large, ink);
            c.text(half, right - wide + 0.8F, base - 7 * small, small, ink);
        }
        float end = room > 0.5F ? Canvas.RIGHT - 13 : start - 2;
        c.text(c.fit(above, 0.36F, end - left), left, y + 3.4F, 0.36F, Canvas.SOFT);
        float size = Math.clamp((end - left) / Math.max(1, c.width(title)), 0.45F, 0.56F);
        c.text(c.fit(title, size, end - left), left, base - 7 * size, size, Canvas.INK);
        c.rect(Canvas.X + 4, y + ROW - 0.12F, Canvas.WIDTH - 4, 0.25F, Canvas.LINE);
    }

    /** "Today, +8HRS", which is how an iPhone writes it. */
    static String away(ZonedDateTime here, ZonedDateTime there) {
        long days = ChronoUnit.DAYS.between(here.toLocalDate(), there.toLocalDate());
        int minutes = (there.getOffset().getTotalSeconds() - here.getOffset().getTotalSeconds()) / 60, hours = Math.abs(minutes) / 60, rest = Math.abs(minutes) % 60;
        String number = (minutes < 0 ? "-" : "+") + hours + (rest == 0 ? "" : ":" + Clock.two(rest));
        return Canvas.say(days == 0 ? "today" : days < 0 ? "yesterday" : "tomorrow") + ", " + Canvas.say(hours == 1 && rest == 0 ? "clock.hour_away" : "clock.hours_away", number);
    }

    // ---------------------------------------------------------------- choosing one

    private List<Cities.City> found() {
        return search.text.isBlank() ? Cities.all() : Cities.all().stream().filter(city -> city.has(search.text)).toList();
    }

    private void add(String name) {
        clock.add(name);
        search.focused = false;
        tray.close();
    }

    @Override
    void above(Canvas c, float seconds) {
        if (!tray.shows()) return;
        tray.draw(c, seconds, () -> {
            float from = Tray.LIST + 11;
            List<Cities.City> all = found();
            c.clip(from, Canvas.BOTTOM);
            float y = from - list.at, start = y;
            boolean looks = !search.text.isBlank();
            if (!looks || Cities.plain(Canvas.say("minecraft")).startsWith(Cities.plain(search.text.strip()))) y = line(c, Canvas.say("minecraft"), "", Clock.WORLD, y);
            char letter = 0;
            for (Cities.City city : all) {
                if (!looks && Cities.letter(city) != letter) {
                    letter = Cities.letter(city);
                    if (y < Canvas.BOTTOM && y + HEADING > from) c.bold(String.valueOf(letter), Canvas.X + 4, y + 2.4F, 0.4F, Canvas.SOFT);
                    y += HEADING;
                }
                y = line(c, city.name(), city.country(), city.name(), y);
            }
            list.fit(y - start + Pose.HOME + 2, Canvas.BOTTOM - from);
            c.clip();
            if (y == start) c.lines(Canvas.say("no_results"), 82, 0.55F, Canvas.SOFT);
            tray.bar(c, Canvas.say("choose_city"), Canvas.Mark.CROSS, null, false, 0, null);
            c.rect(Canvas.X, Tray.LIST - 0.1F, Canvas.WIDTH, 11, Canvas.GROUND);
            float x = Canvas.X + 4, wide = Canvas.WIDTH - 8;
            c.spot(x, Tray.LIST - 0.5F, wide, 9.5F, () -> search.focused = true);
            c.box(x, Tray.LIST - 0.5F, wide, 9.5F, 4.75F, Canvas.FILL);
            c.mark(Canvas.Mark.SEARCH, x + 3, Tray.LIST + 1.7F, 5, Canvas.SOFT);
            search.draw(c, x + 6, Tray.LIST - 0.5F, wide - 8, 9.5F, Canvas.say("search"), 0);
            if (!looks) letters(c);
        });
    }

    private float line(Canvas c, String name, String more, String city, float y) {
        if (y > Canvas.BOTTOM || y + LINE < Tray.LIST) return y + LINE;
        boolean has = clock.cities().contains(city);
        c.row(Canvas.X, y, Canvas.WIDTH - 7, LINE, () -> add(city));
        float size = 0.44F, x = Canvas.X + 4, room = Canvas.WIDTH - 18, wide = c.width(name) * size;
        c.text(c.fit(name, size, room), x, y + LINE / 2 - 3.5F * size, size, Canvas.INK);
        if (!more.isEmpty() && wide < room - 8) c.text(c.fit(", " + more, size, room - wide), x + wide, y + LINE / 2 - 3.5F * size, size, Canvas.SOFT);
        if (has) c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 13, y + LINE / 2 - 2.2F, 4.4F, Canvas.ORANGE);
        c.rect(x, y + LINE - 0.12F, Canvas.WIDTH - 12, 0.24F, Canvas.LINE);
        return y + LINE;
    }

    private static final float FIRST = Tray.LIST + 17, STEP = (Canvas.END - 4 - FIRST) / 26;

    /** All letters on the right, to jump there. */
    private static void letters(Canvas c) {
        for (char one = 'A'; one <= 'Z'; one++) c.boldCentered(String.valueOf(one), Canvas.RIGHT - 3.6F, FIRST + (one - 'A') * STEP, 0.27F, Canvas.ORANGE);
    }

    private void letter(Vector2f at) {
        char wanted = (char) ('A' + Math.clamp((int) ((at.y - FIRST) / STEP), 0, 25)), before = 0;
        float y = LINE;
        for (Cities.City city : Cities.all()) {
            char letter = Cities.letter(city);
            if (letter > wanted) break;
            if (letter != before) {
                if (letter == wanted) break;
                y += HEADING;
                before = letter;
            }
            y += LINE;
        }
        list.at = Math.clamp(y, 0, list.most);
    }
}
