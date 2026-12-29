package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The messages of one conversation: where each of them is, and what it looks like. What's measured is kept until something changes. */
final class Bubbles {
    static final float SIZE = 0.46F, LINE = 4.7F, ROUND = 4.2F, SIDE = 3.6F;
    private static final float WIDEST = 56, SMALL = 0.34F, PICTURE_WIDE = 43, PICTURE_HIGH = 50, AVATAR = 6.6F;
    /** After this long, a conversation says when it went on. */
    private static final long PAUSE = 60 * 60 * 1000;
    /** How long something may take before it says so. */
    private static final long SOON = 4000;
    /** How many there are at first. Older ones come once somebody wants to see them. */
    private static final int SOME = 60;
    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEEE"), DAY = DateTimeFormatter.ofPattern("EEE, MMM d"), YEAR = DateTimeFormatter.ofPattern("MMM d, yyyy");

    /** One message, from the top of everything. */
    static final class Piece {
        final Chats.Line line;
        float x, y, wide, high;
        List<OrderedText> rows = List.of();
        /** The last one before somebody else writes something. */
        boolean tail;
        @Nullable String way, day, time, sender, under;
        boolean bad;
        /** How large its letters are if it's only a few emoji, which have no bubble around them, and otherwise 0. */
        float faces;
        /** The message it answers, above it. */
        Chats.@Nullable Line about;
        String quote = "";
        float headY, quoteY;

        Piece(Chats.Line line) {
            this.line = line;
        }
    }

    private final Phone phone;
    final Chats.Talk talk;
    private final List<Piece> all = new ArrayList<>();
    private float high;
    private int shown = SOME, version = -1, count;
    private long measured;
    private Chats.@Nullable Line newest;
    /** The one that's been held, which is drawn on top of everything else. */
    Chats.@Nullable Line lifted;
    /** The one that's pushed to the right to answer it, and how far. */
    private Chats.@Nullable Line pushed;
    private float push;

    Bubbles(Phone phone, Chats.Talk talk) {
        this.phone = phone;
        this.talk = talk;
    }

    /** How long all of them are together. */
    float high() {
        return high;
    }

    /** Whether there are older ones, which it has from now on. */
    boolean older() {
        if (shown >= talk.lines.size()) return false;
        shown += SOME;
        version = -1;
        return true;
    }

    /** Has this one too, however old it is. */
    @Nullable Piece find(Chats.Line line) {
        int at = talk.lines.indexOf(line);
        if (at < 0) return null;
        if (talk.lines.size() - at > shown) {
            shown = talk.lines.size() - at + SOME / 2;
            measure();
        }
        for (Piece piece : all) if (piece.line == line) return piece;
        return null;
    }

    @Nullable Piece at(float x, float y) {
        for (Piece piece : all) if (!piece.line.note && x >= piece.x - 1 && x < piece.x + piece.wide + 1 && y >= piece.y - 0.5F && y < piece.y + piece.high + 0.5F) return piece;
        return null;
    }

    /** @return how much has been added at the end since the last time */
    float refresh() {
        long now = System.currentTimeMillis();
        // What it says about a message on its way changes with time, too.
        if (version == talk.version && count == talk.lines.size() && now - measured < 1000) return 0;
        Chats.Line before = newest;
        float was = high;
        measure();
        if (before == null || newest == before || all.stream().noneMatch(piece -> piece.line == before)) return 0;
        return Math.max(0, high - was);
    }

    // ---------------------------------------------------------------- measuring

    static boolean green(Chats.Line line) {
        return line.way == Chats.Way.TEXT;
    }

    private void measure() {
        version = talk.version;
        count = talk.lines.size();
        measured = System.currentTimeMillis();
        newest = talk.lines.isEmpty() ? null : talk.lines.getLast();
        all.clear();
        boolean many = talk.many();
        LocalDate today = LocalDate.now();
        Chats.Line last = null, read = null;
        for (Chats.Line line : talk.lines.reversed()) {
            if (!line.mine || line.note) continue;
            if (last == null) last = line;
            if (line.state == Far.State.READ) {
                read = line;
                break;
            }
        }
        float y = 1.5F;
        Chats.Line before = null;
        @Nullable Boolean green = null;
        for (Chats.Line line : talk.lines.subList(Math.max(0, count - shown), count)) {
            Piece piece = new Piece(line);
            boolean later = before == null || Math.abs(line.time - before.time) > PAUSE, other = !line.note && (green == null || green != green(line));
            boolean group = before != null && !later && !other && !line.note && !before.note && before.mine == line.mine && before.from.equals(line.from);
            if (!group && !all.isEmpty()) all.getLast().tail = true;
            if (later || other) {
                y += before == null ? 0 : 3.4F;
                piece.headY = y;
                if (other && !many && line.way != null) {
                    piece.way = Canvas.say(green(line) ? "text_message" : "phone_message");
                    y += 4;
                }
                when(piece, today);
                y += 6;
            } else y += group ? 0.7F : 2.4F;
            if (!line.note) green = green(line);
            if (line.note) {
                piece.rows = rows(line, 58 / 0.36F);
                piece.y = y;
                piece.high = piece.rows.size() * 4 + 1;
                y += piece.high;
                all.add(piece);
                before = line;
                continue;
            }
            if (many && !line.mine && !group) {
                piece.sender = ContactsLink.title(line.from);
                y += 4.6F;
            }
            if (line.about != null) {
                piece.about = talk.line(line.about);
                if (piece.about != null) {
                    piece.quote = Canvas.fit(Letters.REGULAR, Chats.words(piece.about), 0.38F, 40, "...");
                    piece.quoteY = y;
                    y += 8.6F;
                }
            }
            if (line.taps != null && !line.taps.isEmpty()) y += 3;
            float left = many ? Canvas.X + AVATAR + 4 : Canvas.X + SIDE;
            if (line.shot != null) {
                size(piece, line.shot);
            } else if ((piece.faces = faces(line)) > 0) {
                piece.rows = rows(line, 1000);
                piece.wide = Letters.width(piece.rows.getFirst()) * piece.faces;
                piece.high = 10.6F * piece.faces;
            } else {
                piece.rows = rows(line, (WIDEST - 6.6F - (many && !line.mine ? 5 : 0)) / SIZE);
                for (OrderedText row : piece.rows) piece.wide = Math.max(piece.wide, Letters.width(row) * SIZE);
                piece.wide = Math.max(piece.wide + 6.6F, 2 * ROUND);
                piece.high = piece.rows.size() * LINE + 4;
            }
            piece.x = line.mine ? Canvas.RIGHT - SIDE - piece.wide : left;
            piece.y = y;
            y += piece.high;
            say(piece, line == last, line == read);
            if (piece.under != null) y += 5;
            // The exclamation mark next to it.
            if (piece.bad) piece.x -= 7.5F;
            all.add(piece);
            before = line;
        }
        if (!all.isEmpty()) all.getLast().tail = true;
        high = y + 1.5F;
    }

    /** Up to three of them are larger, and one on its own the most. */
    private static float faces(Chats.Line line) {
        return switch (Emoji.alone(line.text)) {
            case 1 -> SIZE * 3.2F;
            case 2 -> SIZE * 2.7F;
            case 3 -> SIZE * 2.2F;
            default -> 0;
        };
    }

    private static List<OrderedText> rows(Chats.Line line, float room) {
        if (line.rows == null) line.rows = Letters.REGULAR.wrap(line.text, room);
        return line.rows;
    }

    /** As large as there's room for, but never as thin as a line. */
    private static void size(Piece piece, Media.Shot shot) {
        float shape = shot.wide <= 0 || shot.high <= 0 ? 0.75F : Math.clamp((float) shot.wide / shot.high, 0.45F, 2.4F);
        piece.wide = Math.min(PICTURE_WIDE, PICTURE_HIGH * shape);
        piece.high = piece.wide / shape;
    }

    private static void when(Piece piece, LocalDate today) {
        LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(piece.line.time), ZoneId.systemDefault());
        long ago = ChronoUnit.DAYS.between(at.toLocalDate(), today);
        piece.day = ago <= 0 ? Canvas.say("today") : ago == 1 ? Canvas.say("yesterday") : ago < 7 ? WEEKDAY.format(at) : at.getYear() == today.getYear() ? DAY.format(at) : YEAR.format(at);
        piece.time = Canvas.HOUR.format(at);
    }

    /** What's below it: whether it has gone wrong, or how far the last one has come. */
    private void say(Piece piece, boolean last, boolean read) {
        Chats.Line line = piece.line;
        if (!line.mine) return;
        if (line.failed()) {
            piece.bad = true;
            piece.under = Canvas.say("not_delivered");
            return;
        }
        if (!last && !read) return;
        if (talk.everyone()) {
            if (line.left == 0) piece.under = Canvas.say("delivered");
            return;
        }
        if (line.state == null) return;
        long since = System.currentTimeMillis() - line.time;
        piece.under = switch (line.state) {
            // A photo shows itself how far it is.
            case SENDING -> since < SOON || line.shot != null ? null : Canvas.say("sending");
            case WAITING -> since < SOON ? null : Canvas.say("sent_later");
            case SENT -> Canvas.say("sent");
            case ARRIVED -> Canvas.say("delivered");
            case READ -> line.read == 0 ? Canvas.say("read") : Canvas.say("read_at", Canvas.when(line.read));
            case LOST -> null;
        };
    }

    // ---------------------------------------------------------------- drawing

    /** On an iPhone the color depends on where on the glass it is. */
    static int color(boolean green, float y) {
        float part = Math.clamp((y - Canvas.Y) / Canvas.HEIGHT, 0, 1);
        return green ? Canvas.mix(0xFF62DE7C, 0xFF2FC255, part) : Canvas.mix(0xFF4DAAFF, 0xFF0A7BFF, part);
    }

    static int theirs() {
        return Canvas.isDark() ? 0xFF26262A : 0xFFE9E9EB;
    }

    /** @return where the arrow next to it goes */
    float push(Piece piece, float by) {
        pushed = piece.line;
        // The ones on the right would soon be off the glass.
        push = piece.line.mine ? by * 0.35F : by;
        return piece.x + push - 6;
    }

    /** @param top where all of them start on the glass, and what of it can be seen
     *  @param aside how far they've been pushed to see their times */
    void draw(Canvas c, float top, float from, float to, float aside) {
        for (Piece piece : all) {
            float y = top + piece.y;
            if (y + piece.high + 8 < from) continue;
            if (piece.headY > 0 && top + piece.headY > to || piece.headY == 0 && y - 14 > to) break;
            head(c, piece, top + piece.headY);
            if (piece.line.note) {
                for (int i = 0; i < piece.rows.size(); i++) c.centered(piece.rows.get(i), Canvas.MIDDLE, y + i * 4, 0.36F, Canvas.SOFT);
                continue;
            }
            float by = (piece.line.mine ? -aside : 0) + (piece.line == pushed ? push : 0);
            if (aside > 0) {
                c.right(Canvas.HOUR.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(piece.line.time), ZoneId.systemDefault())), Canvas.RIGHT + 14.5F - aside, y + piece.high / 2 - 1.2F, SMALL, Canvas.SOFT);
            }
            if (piece.sender != null) c.text(piece.sender, piece.x + 3, y - 4.3F - (piece.about == null ? 0 : 8.6F), SMALL, Canvas.SOFT);
            if (talk.many() && !piece.line.mine && piece.tail) ContactsLink.face(c, piece.line.from, Canvas.X + 2.4F, y + piece.high - AVATAR, AVATAR);
            if (piece.about != null) quote(c, piece, top + piece.quoteY, by);
            if (piece.line != lifted) one(c, piece, by, y);
            if (piece.under != null) {
                int color = piece.bad ? Canvas.RED : Canvas.SOFT;
                c.boldRight(piece.under, Canvas.RIGHT - SIDE - 0.6F + by, y + piece.high + 1.5F, SMALL, color);
            }
            if (piece.bad) {
                float x = Canvas.RIGHT - SIDE - 2.6F + by, middle = y + piece.high / 2;
                c.disc(x, middle, 2.7F, Canvas.RED);
                c.boldCentered("!", x, middle - 2, 0.55F, Canvas.WHITE);
            }
        }
        pushed = null;
    }

    private void head(Canvas c, Piece piece, float y) {
        if (piece.time == null) return;
        if (piece.way != null) {
            c.boldCentered(piece.way, Canvas.MIDDLE, y + 0.6F, SMALL, Canvas.SOFT);
            y += 4;
        }
        float day = c.boldWidth(piece.day) * SMALL, wide = day + 1.2F + c.width(piece.time) * SMALL, x = Canvas.MIDDLE - wide / 2;
        c.bold(piece.day, x, y + 0.6F, SMALL, Canvas.SOFT);
        c.text(piece.time, x + day + 1.2F, y + 0.6F, SMALL, Canvas.SOFT);
    }

    /** The bubble itself, wherever it is right now. */
    void one(Canvas c, Piece piece, float by, float y) {
        Chats.Line line = piece.line;
        float x = piece.x + by;
        if (line.shot != null) picture(c, piece, line.shot, x, y);
        else if (piece.faces > 0) c.text(piece.rows.getFirst(), x, y + 1.7F * piece.faces, piece.faces, Canvas.WHITE);
        else {
            boolean green = green(line);
            int upper = line.mine ? color(green, y) : theirs(), lower = line.mine ? color(green, y + piece.high) : theirs();
            if (line.mine) c.fade(x, y, piece.wide, piece.high, ROUND, upper, lower);
            else c.box(x, y, piece.wide, piece.high, ROUND, upper);
            if (piece.tail) tail(c, line.mine ? x + piece.wide : x, y + piece.high, line.mine, lower);
            for (int i = 0; i < piece.rows.size(); i++) c.text(piece.rows.get(i), x + 3.3F, y + 2.75F + i * LINE, SIZE, line.mine ? Canvas.WHITE : Canvas.INK);
        }
        if (line.taps == null || line.taps.isEmpty()) return;
        float badge = line.mine ? x + 0.4F : x + piece.wide - 0.4F, side = line.mine ? 1 : -1;
        // The newest is on top, and the ones before peek out from behind it.
        int at = line.taps.size();
        for (Map.Entry<String, Chats.Tap> tap : line.taps.entrySet()) Taps.badge(c, tap.getValue(), badge + side * --at * 4.2F, y - 1.3F, tap.getKey().isEmpty(), line.mine);
    }

    /** Where the curves of a tail go, from its corner, for the one on the right. They have dents, so it's drawn in slices that overlap. */
    private static final int SLICES = 6;
    private static final float[] OUT_X = new float[SLICES + 1], OUT_Y = new float[SLICES + 1], IN_X = new float[SLICES + 1], IN_Y = new float[SLICES + 1];

    static {
        for (int i = 0; i <= SLICES; i++) {
            float t = (float) i / SLICES, s = 1 - t;
            OUT_X[i] = 2 * s * t * -0.05F + t * t * 1.75F;
            OUT_Y[i] = s * s * -4.4F + 2 * s * t * -0.9F + t * t * -0.05F;
            IN_X[i] = s * s * -2.9F + 2 * s * t * -0.6F + t * t * 1.75F;
            IN_Y[i] = s * s * -0.35F + 2 * s * t * -0.75F + t * t * 0.02F;
        }
    }

    static void tail(Canvas c, float x, float y, boolean right, int color) {
        float side = right ? 1 : -1;
        for (int i = 0; i < SLICES; i++) {
            // A little of the one before, so there's no gap between them.
            int from = Math.max(0, i - 1), to = i + 1;
            float[] xs = {x + side * OUT_X[from], x + side * OUT_X[to], x + side * IN_X[to], x + side * IN_X[from]}, ys = {y + OUT_Y[from], y + OUT_Y[to], y + IN_Y[to], y + IN_Y[from]};
            if (!right) {
                xs = new float[]{xs[3], xs[2], xs[1], xs[0]};
                ys = new float[]{ys[3], ys[2], ys[1], ys[0]};
            }
            c.shape(xs, ys, color);
        }
    }

    private void quote(Canvas c, Piece piece, float y, float by) {
        float wide = c.width(piece.quote) * 0.38F + 5, high = 6.6F, x = piece.line.mine ? Canvas.RIGHT - SIDE - wide + by : piece.x;
        int edge = Canvas.isDark() ? 0xFF3A3A3E : 0xFFD6D6DA;
        c.box(x, y, wide, high, high / 2, edge);
        c.box(x + 0.3F, y + 0.3F, wide - 0.6F, high - 0.6F, high / 2 - 0.3F, Canvas.BACK);
        c.text(piece.quote, x + 2.5F, y + 2, 0.38F, Canvas.SOFT);
    }

    private void picture(Canvas c, Piece piece, Media.Shot shot, float x, float y) {
        float wide = piece.wide, high = piece.high, round = 4.6F, middleX = x + wide / 2, middleY = y + high / 2;
        Photos.Shown seen = phone.chats.media.shown(shot, false);
        c.box(x, y, wide, high, round, theirs());
        if (seen != null && !shot.hidden) PhotosPage.picture(c, seen, x, y, wide, high, round);
        float part = phone.chats.part(piece.line);
        if (shot.hidden) {
            c.mark(Canvas.Mark.EYE_OFF, middleX - 4, middleY - 6, 8, Canvas.SOFT);
            c.boldCentered(Canvas.say(shot.video ? "show_video" : "show_photo"), middleX, middleY + 4, 0.38F, Canvas.SOFT);
        } else if (part >= 0 || shot.file == null && !shot.gone) {
            c.disc(middleX, middleY, 5.4F, 0x8C000000);
            if (part >= 0) c.ring(middleX, middleY, 3.4F, 0.8F, part, Canvas.WHITE);
            else for (int i = 0; i < 3; i++) c.disc(middleX + (i - 1) * 2.4F, middleY, 0.7F, dot(i, Canvas.WHITE));
        } else if (shot.gone) {
            c.disc(middleX, middleY, 5.4F, 0x8C000000);
            c.mark(shot.letter == null ? Canvas.Mark.IMAGE : Canvas.Mark.RELOAD, middleX - 3, middleY - 3, 6, Canvas.WHITE);
        } else if (shot.video) {
            c.disc(middleX, middleY, 5.6F, 0x73000000);
            c.mark(Canvas.Mark.PLAY, middleX - 2.7F, middleY - 3, 6, Canvas.WHITE);
        }
        if (!shot.video || shot.seconds <= 0) return;
        String length = shot.seconds / 60 + ":" + (shot.seconds % 60 < 10 ? "0" : "") + shot.seconds % 60;
        c.text(length, x + 3.2F, y + high - 5.2F, 0.38F, 0x80000000);
        c.text(length, x + 3, y + high - 5.4F, 0.38F, Canvas.WHITE);
    }

    private static int dot(int at, int color) {
        double wave = Math.sin(Util.getMeasuringTimeMs() / 210.0 - at * 0.9);
        return Canvas.mix(color, color & 0xFFFFFF, 0.35F - 0.3F * (float) wave);
    }

    /** Somebody's writing something. */
    static final float DOTS = 9.4F;

    void dots(Canvas c, float y) {
        float x = Canvas.X + SIDE;
        c.box(x, y, 14, DOTS - 0.8F, ROUND, theirs());
        c.disc(x + 1.7F, y + DOTS - 2, 1.4F, theirs());
        c.disc(x - 0.6F, y + DOTS - 0.1F, 0.7F, theirs());
        for (int i = 0; i < 3; i++) c.disc(x + 3.9F + i * 3.1F, y + (DOTS - 0.8F) / 2, 1.05F, dot(i, Canvas.isDark() ? 0xFFB4B4BA : 0xFF85858B));
    }
}
