package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import net.minecraft.client.MinecraftClient;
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
        /** The place that it's about, which is a card with a map. */
        @Nullable Pin pin;
        /** Whose post from Cubit it's about, and its number, which is a card with its picture. */
        String @Nullable [] post;
        /** What there is to choose from, if it's a poll. */
        @Nullable List<Pick> picks;
        /** The stickers that somebody has put on it. */
        @Nullable List<Chats.Line> stuck;
        /** What it said before, if somebody wants to know, above it. */
        @Nullable List<List<OrderedText>> past;
        float pastY;
        /** Whether it can do again what it did when it came in, and whether it was changed. */
        boolean replays, edited;
        /** It's only going to be sent at some point. */
        Chats.@Nullable Later later;

        Piece(Chats.Line line) {
            this.line = line;
        }
    }

    /** One row of a poll, from its top. */
    record Pick(Poll.Choice choice, List<OrderedText> rows, float y, float high) {
    }

    private final Phone phone;
    final Chats.Talk talk;
    /** The effect that's going on, and what happens when somebody wants to see one again. */
    final Show show = new Show();
    /** Whether it's only to show a message, without when it was. */
    boolean bare;
    private final List<Piece> all = new ArrayList<>();
    private final Canvas.Width width = new Canvas.Width();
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
        if (width.changed()) {
            for (Chats.Line line : talk.lines) line.rows = null;
            version = -1;
        }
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
        boolean many = talk.group != null;
        LocalDate today = LocalDate.now();
        Chats.Line last = null, read = null;
        for (Chats.Line line : talk.lines.reversed()) {
            if (!line.mine || line.note || line.on != null) continue;
            if (last == null) last = line;
            if (line.state == Far.State.READ) {
                read = line;
                break;
            }
        }
        float y = 1.5F;
        Chats.Line before = null;
        @Nullable Boolean green = null;
        List<Chats.Line> lines = new ArrayList<>(talk.lines.subList(Math.max(0, count - shown), count));
        java.util.Map<Chats.Line, Chats.Later> later = new java.util.IdentityHashMap<>();
        for (Chats.Later one : talk.later) {
            if (one.line == null) one.line = new Chats.Line(true, "", one.words(), one.due);
            one.line.time = one.due;
            lines.add(one.line);
            later.put(one.line, one);
        }
        for (Chats.Line line : lines) {
            // Only the newest turn of a game is there, and a sticker is on the message it was put on.
            if (line.match != null && Chats.turn(talk, line.match.id) != line) continue;
            if (line.shot != null && line.shot.sticker && line.on != null) {
                Chats.Line below = Chats.find(talk, line.about);
                Piece on = below == null ? null : all.stream().filter(one -> one.line == below).findFirst().orElse(null);
                if (on != null) {
                    if (on.stuck == null) on.stuck = new ArrayList<>();
                    on.stuck.add(line);
                    continue;
                }
            }
            Piece piece = new Piece(line);
            piece.later = later.get(line);
            boolean pause = before == null || piece.later != null || Math.abs(line.time - before.time) > PAUSE, other = piece.later == null && !line.note && (green == null || green != green(line));
            boolean group = before != null && !pause && !other && !line.note && !before.note && before.mine == line.mine && before.from.equals(line.from);
            if (!group && !all.isEmpty()) all.getLast().tail = true;
            if (pause || other) {
                y += before == null ? 0 : 3.4F;
                piece.headY = y;
                if (other && !many && line.way != null) {
                    piece.way = Canvas.say(green(line) ? "text_message" : "phone_message");
                    y += 4;
                }
                if (piece.later != null) {
                    piece.way = Canvas.say("send_later");
                    y += 4;
                }
                when(piece, today);
                y += 6;
            } else y += group ? 0.7F : 2.4F;
            if (!line.note && piece.later == null) green = green(line);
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
            if (line.before != null && line.past) {
                piece.past = new ArrayList<>();
                piece.pastY = y;
                for (String was : line.before) {
                    List<OrderedText> rows = Letters.REGULAR.wrap(was, (WIDEST - 6.6F) / SIZE);
                    piece.past.add(rows);
                    y += rows.size() * LINE + 4.8F;
                }
            }
            if (line.taps != null && !line.taps.isEmpty()) y += 3;
            float left = many ? Canvas.X + AVATAR + 4 : Canvas.X + SIDE;
            if (line.poll != null) {
                poll(piece, line.poll);
            } else if (line.match != null) {
                piece.wide = MatchCard.WIDE;
                piece.high = MatchCard.HIGH;
            } else if (line.shot != null && line.shot.speech != null) {
                String said = line.shot.said;
                if (line.rows == null && said != null && !said.isEmpty()) line.rows = Letters.REGULAR.wrap(said, (VOICE_WIDE - 6.6F) / SAID);
                if (line.rows != null) piece.rows = line.rows.subList(0, Math.min(SAID_ROWS, line.rows.size()));
                piece.wide = VOICE_WIDE;
                piece.high = VOICE_HIGH + (piece.rows.isEmpty() ? 0 : piece.rows.size() * SAID_LINE + 1.6F);
            } else if (line.shot != null) {
                size(piece, line.shot);
                if (line.shot.sticker) {
                    piece.wide *= 0.62F;
                    piece.high *= 0.62F;
                }
            } else if ((piece.post = Feed.linked(line.text)) != null) {
                piece.wide = 40;
                piece.high = 40 * 1.2F + POST;
            } else if ((piece.pin = line.pin()) != null) {
                piece.wide = Glimpse.WIDE;
                piece.high = Glimpse.HIGH + PLACE + BUTTON;
            } else if (piece.later == null && (piece.faces = faces(line)) > 0) {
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
            piece.edited = line.before != null && !line.before.isEmpty();
            piece.replays = line.effect != null && line.effect != Effect.INK && piece.later == null;
            if (piece.edited || piece.replays) y += 5;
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

    private static final float POLL = 54, TICK = 3.1F;

    /** As wide as it gets, with its question above what there is to choose from. */
    private void poll(Piece piece, Poll poll) {
        piece.wide = POLL;
        piece.picks = new ArrayList<>();
        if (piece.line.rows == null) piece.line.rows = Letters.BOLD.wrap(poll.words(), (POLL - 8) / 0.44F);
        piece.rows = piece.line.rows;
        float y = 3.4F + piece.rows.size() * 4.9F + 1.4F;
        for (Poll.Choice one : poll.choices) {
            List<OrderedText> rows = Letters.REGULAR.wrap(one.text, (POLL - 27) / 0.4F);
            float high = Math.max(9.4F, rows.size() * 4.2F + 4.6F);
            piece.picks.add(new Pick(one, rows, y, high));
            y += high + 1.2F;
        }
        piece.high = y + 7.8F;
    }

    /** What of a poll is there, or null next to all of them. */
    Poll.@Nullable Choice pick(Piece piece, float x, float y) {
        if (piece.picks != null && x >= piece.x && x < piece.x + piece.wide) for (Pick one : piece.picks) if (y >= piece.y + one.y && y < piece.y + one.y + one.high) return one.choice;
        return null;
    }

    /** Whether that's where one more can be added to it. */
    boolean adds(Piece piece, float x, float y) {
        return piece.picks != null && piece.line.poll.choices.size() < Poll.MOST && phone.chats.votes(talk, piece.line) && y >= piece.y + piece.high - 8 && x < piece.x + 32;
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
        if (!line.mine || piece.later != null) return;
        if (line.failed()) {
            piece.bad = true;
            piece.under = Canvas.say("not_delivered");
            return;
        }
        if (!last && !read) return;
        if (line.state == null) return;
        long since = System.currentTimeMillis() - line.time;
        piece.under = switch (line.state) {
            // A photo shows itself how far it is.
            case SENDING -> since < SOON || line.shot != null && line.shot.speech == null ? null : Canvas.say("sending");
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
            Chats.Line slams = show.line();
            if (slams != null && piece.line != slams) {
                Piece down = piece(slams);
                if (down != null) y += show.shakes(piece.line, piece.y - down.y);
            }
            float by = (piece.line.mine ? -aside : 0) + (piece.line == pushed ? push : 0);
            if (aside > 0) {
                c.right(Canvas.HOUR.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(piece.line.time), ZoneId.systemDefault())), Canvas.RIGHT + 14.5F - aside, y + piece.high / 2 - 1.2F, SMALL, Canvas.SOFT);
            }
            if (piece.sender != null) c.text(piece.sender, piece.x + 3, y - 4.3F - (piece.about == null ? 0 : 8.6F), SMALL, Canvas.SOFT);
            if (talk.group != null && !piece.line.mine && piece.tail) ContactsLink.face(c, piece.line.from, Canvas.X + 2.4F, y + piece.high - AVATAR, AVATAR);
            if (piece.about != null) quote(c, piece, top + piece.quoteY, by);
            if (piece.past != null) {
                float at = top + piece.pastY;
                for (List<OrderedText> rows : piece.past) {
                    float wide = 0;
                    for (OrderedText row : rows) wide = Math.max(wide, Letters.width(row) * SIZE);
                    float high = rows.size() * LINE + 4, x = piece.line.mine ? Canvas.RIGHT - SIDE - wide - 6.6F + by : piece.x;
                    c.box(x, at, wide + 6.6F, high, ROUND, Canvas.mix(theirs(), Canvas.BACK, 0.35F));
                    for (int i = 0; i < rows.size(); i++) c.text(rows.get(i), x + 3.3F, at + 2.75F + i * LINE, SIZE, Canvas.SOFT);
                    at += high + 0.8F;
                }
            }
            // It comes down on the others, so it's drawn after them.
            if (piece.line == slams) above = () -> one(c, piece, by, top + piece.y);
            else if (piece.line != lifted) one(c, piece, by, y);
            if (piece.edited || piece.replays) below(c, piece, by, y + piece.high);
            if (piece.edited || piece.replays) y += 5;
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
        if (above != null && show.line() != null) above.run();
        above = null;
        pushed = null;
    }

    /** What's drawn on top of the others. */
    private @Nullable Runnable above;

    /** The one for a message, if it's among the ones that are there. */
    @Nullable Piece piece(Chats.Line line) {
        for (Piece piece : all) if (piece.line == line) return piece;
        return null;
    }

    /** What can be seen again about it. */
    private void below(Canvas c, Piece piece, float by, float y) {
        Chats.Line line = piece.line;
        String edited = !piece.edited ? "" : Canvas.say(line.past ? "hide_edits" : "edited"), replay = piece.replays ? Canvas.say("replay") : "";
        float one = c.boldWidth(edited) * SMALL, other = piece.replays ? c.boldWidth(replay) * SMALL + 3.4F : 0, between = one > 0 && other > 0 ? 3 : 0;
        float x = line.mine ? Canvas.RIGHT - SIDE - 0.6F + by - one - other - between : piece.x + 1;
        if (one > 0) {
            boolean lit = c.lit(c.spot(x - 1, y + 0.4F, one + 2, 5, () -> {
                line.past = !line.past;
                version = -1;
            }));
            c.bold(edited, x, y + 1.5F, SMALL, lit ? Canvas.INK : Canvas.BLUE);
        }
        if (other <= 0) return;
        x += one + between;
        boolean lit = c.lit(c.spot(x - 1, y + 0.4F, other + 2, 5, () -> show.start(line, line.effect)));
        c.mark(Canvas.Mark.RELOAD, x, y + 1.3F, 2.8F, lit ? Canvas.INK : Canvas.BLUE);
        c.bold(replay, x + 3.4F, y + 1.5F, SMALL, lit ? Canvas.INK : Canvas.BLUE);
    }

    private void head(Canvas c, Piece piece, float y) {
        if (piece.time == null || bare) return;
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
        Paint.Shift was = c.paint.shift(), moves = show.bubble(line, was, x, y, piece.wide, piece.high);
        if (moves != null) {
            show.dust(c, line, x, y, piece.wide, piece.high);
            c.paint.shift(moves);
            Show.inside(c, moves, was);
        }
        bubble(c, piece, x, y);
        if (piece.stuck != null) for (Chats.Line one : piece.stuck) sticker(c, piece, one, x, y);
        taps(c, piece, x, y);
        if (moves == null) return;
        c.paint.shift(was);
        Show.inside(c, was, was);
    }

    /** Where somebody has put it. */
    private void sticker(Canvas c, Piece piece, Chats.Line sticker, float x, float y) {
        Photos.Shown seen = phone.chats.media.shown(sticker.shot, false);
        if (seen == null || sticker.shot.hidden) return;
        Extra.Spot on = sticker.on;
        // A bubble can be another size over here, but it's never next to it.
        float middleX = x + piece.wide / 2 + Within.of(on.x(), -piece.wide / 2 - 2, piece.wide / 2 + 2), middleY = y + piece.high / 2 + Within.of(on.y(), -piece.high / 2 - 2, piece.high / 2 + 2);
        stick(c, seen, middleX, middleY, on.size(), on.turn());
    }

    static void stick(Canvas c, Photos.Shown sticker, float middleX, float middleY, float size, float turn) {
        float most = Math.max(sticker.width(), sticker.height()), wide = size * sticker.width() / most, high = size * sticker.height() / most;
        Paint.Shift was = c.paint.shift();
        double angle = Math.toRadians(turn);
        if (turn != 0) c.paint.shift(new Paint.Shift(was.x(), was.y(), was.size(), middleX, middleY, (float) Math.cos(angle), (float) Math.sin(angle)));
        PhotosPage.picture(c, sticker, middleX - wide / 2, middleY - high / 2, wide, high, 0);
        c.paint.shift(was);
    }

    private void bubble(Canvas c, Piece piece, float x, float y) {
        Chats.Line line = piece.line;
        boolean ink = line.effect == Effect.INK && piece.later == null;
        float covered = ink ? Show.covered(line.clear) : 0;
        if (piece.later != null) waits(c, piece, x, y);
        else if (line.poll != null) poll(c, piece, x, y);
        else if (line.match != null) MatchCard.draw(c, phone, talk, line, x, y);
        else if (line.shot != null && line.shot.speech != null) voice(c, piece, line.shot, x, y);
        else if (line.shot != null && line.shot.sticker && !line.shot.hidden && phone.chats.media.shown(line.shot, false) != null) PhotosPage.picture(c, phone.chats.media.shown(line.shot, false), x, y, piece.wide, piece.high, 0);
        else if (line.shot != null) {
            picture(c, piece, line.shot, x, y);
            if (covered > 0) {
                c.box(x, y, piece.wide, piece.high, 4.6F, Math.round(255 * covered) << 24 | (Canvas.isDark() ? 0x1E1E22 : 0xD8D8DE));
                Show.ink(c, x + 1, y + 1, piece.wide - 2, piece.high - 2, covered, Canvas.isDark() ? 0xFFE8E8EE : 0xFF5A5A62);
            }
        }
        else if (piece.pin != null) place(c, piece, piece.pin, x, y);
        else if (piece.post != null) post(c, piece, piece.post, x, y);
        else if (piece.faces > 0) c.text(piece.rows.getFirst(), x, y + 1.7F * piece.faces, piece.faces, Canvas.WHITE);
        else {
            boolean green = green(line);
            int upper = line.mine ? color(green, y) : theirs(), lower = line.mine ? color(green, y + piece.high) : theirs();
            if (line.mine) c.fade(x, y, piece.wide, piece.high, ROUND, upper, lower);
            else c.box(x, y, piece.wide, piece.high, ROUND, upper);
            if (piece.tail) tail(c, line.mine ? x + piece.wide : x, y + piece.high, line.mine, lower);
            int color = line.mine ? Canvas.WHITE : Canvas.INK;
            float words = show.words(line), left = x + piece.wide / 2 - (piece.wide / 2 - 3.3F) * words, above = y + piece.high / 2 - (piece.high / 2 - 2.75F) * words;
            if (covered < 1) for (int i = 0; i < piece.rows.size(); i++) c.text(piece.rows.get(i), left, above + i * LINE * words, SIZE * words, covered == 0 ? color : Math.round(255 * (1 - covered)) << 24 | color & 0xFFFFFF);
            if (covered > 0) Show.ink(c, x + 2.6F, y + 2, piece.wide - 5.2F, piece.high - 4, covered, color);
        }
    }

    private static void taps(Canvas c, Piece piece, float x, float y) {
        Chats.Line line = piece.line;
        if (line.taps == null || line.taps.isEmpty()) return;
        float badge = line.mine ? x + 0.4F : x + piece.wide - 0.4F, side = line.mine ? 1 : -1;
        // The newest is on top, and the ones before peek out from behind it.
        int at = line.taps.size();
        for (Map.Entry<String, Chats.Tap> tap : line.taps.entrySet()) Taps.badge(c, tap.getValue(), badge + side * --at * 4.2F, y - 1.3F, tap.getKey().isEmpty(), line.mine);
    }

    /** Only its outline is there until it's sent. */
    private void waits(Canvas c, Piece piece, float x, float y) {
        float wide = piece.wide, high = piece.high, r = ROUND;
        boolean green = phone.chats.green(talk);
        int color = green ? Canvas.GREEN : Canvas.BLUE;
        // Short lines all the way around, which are bent at the corners.
        float straightX = wide - 2 * r, straightY = high - 2 * r, arc = (float) Math.PI * r / 2, all = 2 * (straightX + straightY) + 4 * arc;
        int dashes = Math.max(8, Math.round(all / 2.6F));
        for (int i = 0; i < dashes; i++) {
            float[] at = new float[6];
            for (int k = 0; k < 3; k++) edge(at, 2 * k, all * (i + k * 0.29F) / dashes, x, y, wide, high, r, arc);
            c.path(at, 0.42F, false, color);
        }
        for (int i = 0; i < piece.rows.size(); i++) c.text(piece.rows.get(i), x + 3.3F, y + 2.75F + i * LINE, SIZE, color);
    }

    /** A place on the edge of a round box, this far from where its upper side starts. */
    private static void edge(float[] to, int at, float far, float x, float y, float wide, float high, float r, float arc) {
        float[] sides = {wide - 2 * r, high - 2 * r, wide - 2 * r, high - 2 * r};
        float cornerX = x + wide - r, cornerY = y + r;
        for (int side = 0; side < 4; side++) {
            double turn = Math.PI / 2 * side;
            float cos = (float) Math.cos(turn), sin = (float) Math.sin(turn);
            cornerX = side == 0 || side == 1 ? x + wide - r : x + r;
            cornerY = side == 0 || side == 3 ? y + r : y + high - r;
            if (far <= sides[side]) {
                float back = sides[side] - far;
                to[at] = cornerX - cos * back + sin * r;
                to[at + 1] = cornerY - sin * back - cos * r;
                return;
            }
            far -= sides[side];
            if (far <= arc) {
                double angle = turn - Math.PI / 2 + far / r;
                to[at] = cornerX + (float) Math.cos(angle) * r;
                to[at + 1] = cornerY + (float) Math.sin(angle) * r;
                return;
            }
            far -= arc;
        }
        to[at] = x + r;
        to[at + 1] = y;
    }

    private static String me() {
        var session = MinecraftClient.getInstance().getSession();
        return session == null ? "" : session.getUsername();
    }

    /** What everybody has chosen so far, with the ones who did. */
    private void poll(Canvas c, Piece piece, float x, float y) {
        Chats.Line line = piece.line;
        Poll poll = line.poll;
        float wide = piece.wide, high = piece.high;
        boolean can = phone.chats.votes(talk, line);
        c.box(x, y, wide, high, 4.6F, theirs());
        for (int i = 0; i < piece.rows.size(); i++) c.text(piece.rows.get(i), x + 4, y + 3.4F + i * 4.9F, 0.44F, Canvas.INK);
        int voters = poll.voters();
        for (Pick pick : piece.picks) {
            List<String> who = poll.who(pick.choice);
            boolean mine = poll.mine(pick.choice), lit = can && piece.line != lifted && c.mouse != null && c.mouse.x >= x && c.mouse.x < x + wide && c.mouse.y >= y + pick.y && c.mouse.y < y + pick.y + pick.high;
            float left = x + 2.4F, top = y + pick.y, room = wide - 4.8F, part = voters == 0 ? 0 : (float) who.size() / voters;
            c.box(left, top, room, pick.high, 3.4F, lit ? Canvas.GRAY : Canvas.FILL);
            if (part > 0) c.part(left, top, room, pick.high, 3.4F, left, top, left + room * part, top + pick.high, mine ? 0x590A84FF : Canvas.isDark() ? 0x26FFFFFF : 0x1F000000);
            float middle = top + pick.high / 2;
            if (mine) {
                c.disc(left + 5, middle, TICK - 0.3F, Canvas.BLUE);
                c.mark(Canvas.Mark.CHECK, left + 5 - 1.7F, middle - 1.7F, 3.4F, Canvas.WHITE);
            } else c.ring(left + 5, middle, TICK - 0.5F, 0.4F, 1, Canvas.SOFT);
            for (int i = 0; i < pick.rows.size(); i++) c.text(pick.rows.get(i), left + 10, middle - pick.rows.size() * 2.1F + 0.7F + i * 4.2F, 0.4F, Canvas.INK);
            if (who.isEmpty()) continue;
            String count = String.valueOf(who.size());
            float right = left + room - 2.4F - c.boldWidth(count) * 0.38F;
            c.bold(count, right, middle - 1.35F, 0.38F, Canvas.INK);
            int faces = Math.min(2, who.size());
            for (int i = 0; i < faces; i++) ContactsLink.face(c, who.get(i).isEmpty() ? me() : who.get(i), right - 5.4F - (faces - 1 - i) * 3.1F, middle - 2.2F, 4.4F);
        }
        float last = y + high - 5.4F;
        if (can && poll.choices.size() < Poll.MOST) {
            c.mark(Canvas.Mark.PLUS, x + 4, last - 0.3F, 3, Canvas.BLUE);
            c.text(Canvas.say("add_choice"), x + 8, last, 0.38F, Canvas.BLUE);
        }
        c.right(voters == 1 ? Canvas.say("one_vote") : Canvas.say("votes", voters), x + wide - 4, last, 0.36F, Canvas.SOFT);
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

    /** What's below the map of a place, and the button below that. */
    static final float PLACE = 11.4F, BUTTON = 9.6F;

    /** Whether that's the button on the card of a place. */
    static boolean button(Piece piece, float x, float y) {
        return piece.pin != null && x >= piece.x && x < piece.x + piece.wide && y >= piece.y + piece.high - BUTTON && y < piece.y + piece.high;
    }

    /** What whoever has sent it sees there, or else what this phone knows, with their face where they were, or a pin if it's some other place. */
    private void place(Canvas c, Piece piece, Pin pin, float x, float y) {
        float wide = piece.wide, high = piece.high, round = 4.6F, map = Glimpse.HIGH, middle = x + wide / 2, line = y + map;
        Photos.Shown sent = phone.chats.media.map(piece.line);
        if (sent == null) Glimpse.draw(c, phone.atlas, pin, x, y, wide, map + 2 * round, round, Glimpse.ZOOM, map / 2);
        else c.tile(PhotosPage.view(sent), Art.smooth(), Canvas.WHITE, x, y, wide, high, round, x, y, x + wide, line, 0, 0, 1, 1);
        c.part(x, y, wide, high, round, x, line, x + wide, y + high, theirs());
        if (pin.name() == null) {
            c.disc(middle, y + map / 2 + 0.4F, 5.4F, 0x40000000);
            c.disc(middle, y + map / 2, 5, Canvas.WHITE);
            ContactsLink.face(c, piece.line.from, middle - 4.3F, y + map / 2 - 4.3F, 8.6F);
        } else MapsPage.pin(c, middle, y + map / 2, 1.15F, Canvas.RED);
        c.bold(c.boldFit(pin.name() == null ? pin.at() : pin.name(), 0.4F, wide - 6), x + 3, line + 2.2F, 0.4F, Canvas.INK);
        var player = MinecraftClient.getInstance().player;
        String far = player == null || !pin.near() ? "" : Canvas.say("blocks", Math.round(Math.hypot(pin.x() + 0.5 - player.getX(), pin.z() + 0.5 - player.getZ())));
        c.text(c.fit(pin.name() == null ? pin.where() : pin.place("").at() + (pin.near() ? "" : ", " + pin.where()), 0.34F, wide - 8 - c.width(far) * 0.34F), x + 3, line + 6.8F, 0.34F, Canvas.SOFT);
        c.right(far, x + wide - 3, line + 6.8F, 0.34F, Canvas.SOFT);
        float from = y + high - BUTTON;
        boolean lit = piece.line != lifted && c.mouse != null && c.mouse.x >= x && c.mouse.x < x + wide && c.mouse.y >= from && c.mouse.y < y + high;
        if (lit) c.part(x, y, wide, high, round, x, from, x + wide, y + high, Canvas.FILL);
        c.rect(x, from - 0.12F, wide, 0.24F, Canvas.LINE);
        c.boldCentered(Canvas.say(pin.saved(phone.places) == null ? "create_waypoint" : "show_in_maps"), middle, from + BUTTON / 2 - 3.5F * 0.42F, 0.42F, Canvas.BLUE);
    }

    /** What's below the picture of a post. */
    private static final float POST = 9.6F;

    /** One from Cubit, as far as it's still there. */
    private void post(Canvas c, Piece piece, String[] about, float x, float y) {
        float wide = piece.wide, high = piece.high, round = 4.6F, line = y + high - POST, middle = x + wide / 2;
        Feed feed = phone.feed;
        if (about[2].equals("live")) {
            live(c, piece, about, x, y);
            return;
        }
        feed.want(about[1]);
        com.studiobing.ophone.far.Bit post = feed.post(about[1]);
        Photos.Shown shown = post == null || !feed.shows(post) ? null : feed.picture(post, false);
        c.box(x, y, wide, high, round, theirs());
        if (shown == null) c.icon(App.CUBIT, middle - 6.5F, y + (high - POST) / 2 - 6.5F, 13);
        else {
            float shape = (float) shown.width() / shown.height(), room = wide / (high - POST), u = shape > room ? room / shape : 1, v = shape > room ? 1 : shape / room;
            c.tile(PhotosPage.view(shown), Art.smooth(), Canvas.WHITE, x, y, wide, high, round, x, y, x + wide, line, (1 - u) / 2, (1 - v) / 2, (1 + u) / 2, (1 + v) / 2);
            if (post.shot().video()) {
                c.disc(middle, y + (high - POST) / 2, 5.2F, 0x73000000);
                c.mark(Canvas.Mark.PLAY, middle - 2.4F, y + (high - POST) / 2 - 2.8F, 5.6F, Canvas.WHITE);
            }
        }
        ContactsLink.face(c, about[0], x + 2.4F, line + 1.8F, 6);
        c.bold(c.boldFit(about[0], 0.4F, wide - 19), x + 10, line + 3.4F, 0.4F, Canvas.INK);
        if (shown != null) c.icon(App.CUBIT, x + wide - 8, line + 2, 5.6F);
    }

    /** Somebody's live, and whether it's still going on. */
    private void live(Canvas c, Piece piece, String[] about, float x, float y) {
        float wide = piece.wide, high = piece.high, round = 4.6F, line = y + high - POST, middle = x + wide / 2, size = 17;
        com.studiobing.ophone.far.Bit live = phone.feed.live(about[1]);
        boolean on = live != null && phone.feed.alive(live) && phone.feed.shows(live);
        c.box(x, y, wide, high, round, theirs());
        c.part(x, y, wide, high, round, x, y, x + wide, line, on ? 0xFF20357F : 0xFF24272F);
        ContactsLink.face(c, about[0], middle - size / 2, y + (line - y - size) / 2 - 1, size);
        String text = Canvas.say(on ? "cubit.live_tag" : "cubit.live_over");
        float room = c.boldWidth(text) * 0.34F + 4, top = y + (line - y + size) / 2 + 1.4F;
        c.box(middle - room / 2, top, room, 5, 1.6F, on ? LiveScreen.RED : 0xFF55525F);
        c.boldCentered(text, middle, top + 1.35F, 0.34F, Canvas.WHITE);
        ContactsLink.face(c, about[0], x + 2.4F, line + 1.8F, 6);
        c.bold(c.boldFit(about[0], 0.4F, wide - 19), x + 10, line + 3.4F, 0.4F, Canvas.INK);
        c.icon(App.CUBIT, x + wide - 8, line + 2, 5.6F);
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

    /** How large a voice message is, and the words below it. */
    private static final float VOICE_WIDE = 47, VOICE_HIGH = 11.4F, WAVE = 11.4F, SAID = 0.4F, SAID_LINE = 4.2F;
    private static final int SAID_ROWS = 12;

    /** Which part of the wave of a voice message is there, or -1 next to it. */
    float along(Piece piece, float x) {
        float part = (x - piece.x - WAVE) / (piece.wide - WAVE - 12.4F);
        return part < 0 || part > 1 ? -1 : part;
    }

    /** Something to listen to, with a blue dot until somebody has. */
    private void voice(Canvas c, Piece piece, Media.Shot shot, float x, float y) {
        Chats.Line line = piece.line;
        float wide = piece.wide, high = piece.high, middle = y + VOICE_HIGH / 2, button = x + 6.2F;
        boolean green = green(line), mine = line.mine;
        int upper = mine ? color(green, y) : theirs(), lower = mine ? color(green, y + high) : theirs(), ink = mine ? Canvas.WHITE : Canvas.INK;
        if (mine) c.fade(x, y, wide, high, ROUND, upper, lower);
        else c.box(x, y, wide, high, ROUND, upper);
        if (piece.tail) tail(c, mine ? x + wide : x, y + high, mine, lower);
        phone.chats.understand(talk, line);
        java.nio.file.Path file = shot.file == null ? null : phone.chats.media.file(shot.file);
        boolean loaded = phone.voices.has(file), plays = phone.voices.plays(file);
        float part = mine ? -1 : phone.chats.part(line);
        int disc = mine ? Canvas.WHITE : Canvas.BLUE, glyph = mine ? color(green, middle) : Canvas.WHITE;
        c.disc(button, middle, 3.7F, disc);
        if (part >= 0) c.ring(button, middle, 2.2F, 0.7F, part, glyph);
        else if (shot.hidden || shot.gone) c.mark(shot.gone && shot.letter == null ? Canvas.Mark.CROSS : shot.gone ? Canvas.Mark.RELOAD : Canvas.Mark.DOWNLOAD, button - 2.1F, middle - 2.1F, 4.2F, glyph);
        else if (file == null) for (int i = 0; i < 3; i++) c.disc(button + (i - 1) * 1.8F, middle, 0.55F, dot(i, glyph));
        else c.mark(plays ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, button - (plays ? 2.3F : 2.1F), middle - 2.3F, 4.6F, glyph);
        double length = Math.max(1, shot.seconds), at = loaded ? phone.voices.at(file) : 0;
        byte[] waves = shot.look();
        // Before it's played all of it has its color, and then only what was heard.
        int soft = ink & 0xFFFFFF | 0x73000000;
        MemoWave.whole(c, second -> Packed.wave(waves, second / length), length, plays || at > 0 ? Math.min(length, at) : length, x + WAVE, middle - 3.1F, wide - WAVE - 12.4F, 6.2F, ink, soft);
        c.right(CallsPage.length((int) Math.round(loaded && at > 0 ? at : length)), x + wide - 2.8F, middle - 1.3F, 0.37F, mine ? 0xE6FFFFFF : Canvas.SOFT);
        for (int i = 0; i < piece.rows.size(); i++) c.text(piece.rows.get(i), x + 3.3F, y + VOICE_HIGH - 0.6F + i * SAID_LINE, SAID, mine ? 0xE6FFFFFF : Canvas.INK);
        float beside = mine ? x - 7 : x + wide + 7;
        if (loaded && (plays || at > 0) && line != lifted) VoiceBar.speed(c, phone.voices.player, beside, middle, Canvas.FILL, Canvas.INK);
        else if (!mine && !shot.heard && !shot.hidden) c.disc(x + wide + 2.6F, middle, 1.15F, Canvas.BLUE);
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
