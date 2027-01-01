package com.studiobing.ophone;

import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A game from a conversation on all of the glass, where the player makes their turn. It first plays what the other one did, then lets the player do theirs,
 * and goes back to the conversation once that's sent. What's begun is kept with the message right away, so a turn can't be tried twice.
 */
final class MatchView extends MessagesPage.View {
    private static final int LEAVES = 1300, PILL = 1700;
    private static final float ROW = 11, PANEL = 35;

    final Chats.Talk talk;
    final Match.Kind kind;
    /** The message with the newest turn, or null for a new game. */
    Chats.@Nullable Line line;
    /** The last turn that was sent, by either of them. */
    @Nullable Game last;
    /** The turn that's being made, or the last one if there's nothing to do. */
    Game game;
    /** Whether the player began: 0 if they did, 1 if it was the other one. */
    int me;
    private final Board board;
    private final Popup popup = new Popup();
    private final Pull end = new Pull();
    private final long[] frame = {Util.getMeasuringTimeMs()};
    /** When the player's turn went out, and when it does on its own, or 0. */
    private long sent, goes;
    private String pill = "";
    private long pillSince = -PILL;
    /** Whether it has been told how the game ended, which makes a sound. */
    private boolean told;

    MatchView(MessagesPage page, Chats.Talk talk, Match.Kind kind, Chats.@Nullable Line line) {
        super(page);
        this.talk = talk;
        this.kind = kind;
        board = switch (kind) {
            case CHESS -> new ChessBoard(this);
            case SEA -> new SeaBoard(this);
            case POOL -> new PoolBoard(this);
            case FOUR -> new FourBoard(this);
        };
        load(line);
    }

    /** Goes on from there. A message that isn't a game at all begins a new one, but those aren't in any conversation. */
    private void load(Chats.@Nullable Line from) {
        line = from;
        last = from == null ? null : MatchCard.game(from.match);
        sent = goes = 0;
        if (last == null) {
            line = null;
            me = 0;
            game = begun(1, fresh().get(key()));
            if (game == null) game = Game.first(kind);
            board.show();
            return;
        }
        me = from.mine ? last.player() : 1 - last.player();
        game = last;
        if (from.mine || last.over != 0) {
            board.show();
            if (!from.mine && from.match.begun == null && board.replay(last)) return;
            seen();
            return;
        }
        game = begun(last.turn + 1, from.match.begun);
        if (game == null) game = last.next();
        board.show();
        if (from.match.begun == null && board.replay(last)) return;
        seen();
    }

    private @Nullable Game begun(int turn, @Nullable String state) {
        return state == null || state.isEmpty() ? null : Game.read(kind, turn, state);
    }

    /** Nothing of the last turn is new anymore. */
    private void seen() {
        if (line == null || line.mine || line.match.begun != null) return;
        line.match.begun = "";
        phone.chats.touch(talk);
    }

    // ---------------------------------------------------------------- what boards ask and do

    /** Whether the player can do something now. */
    boolean turn() {
        return sent == 0 && goes == 0 && !over() && game != last && !game.done && !board.replays();
    }

    boolean over() {
        return last != null && last.over != 0;
    }

    /** Keeps what was done so far, so it's the same after closing the phone. */
    void keep() {
        if (line != null) {
            line.match.begun = game.write();
            phone.chats.touch(talk);
            return;
        }
        Map<String, String> all = fresh();
        all.put(key(), game.write());
        Kept.write(file(), all);
    }

    /** The turn is over and goes to the other one, a moment later if there's still something to see. */
    void finish(int after) {
        goes = Util.getMeasuringTimeMs() + after;
    }

    void send() {
        if (sent != 0 || !game.done) return;
        Match match = line == null ? Match.first(kind, game.write()) : line.match.next(game.write(), game.over);
        match.over = game.over;
        if (line == null) {
            Map<String, String> all = fresh();
            if (all.remove(key()) != null) Kept.write(file(), all);
        }
        goes = 0;
        sent = Util.getMeasuringTimeMs();
        last = game;
        phone.chats.play(talk, match);
        line = Chats.turn(talk, match.id);
    }

    /** A few words on top of the board. */
    void say(String text) {
        pill = text;
        pillSince = Util.getMeasuringTimeMs();
    }

    String other() {
        return ContactsLink.title(talk.player());
    }

    // New games that only have begun aren't in any message yet.

    private Path file() {
        return phone.settings.folder().resolve("messages/games.json");
    }

    private String key() {
        return talk.player() + " " + kind.id();
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> fresh() {
        Map<String, String> all = Kept.read(file(), HashMap.class);
        return all == null ? new HashMap<>() : all;
    }

    // ---------------------------------------------------------------- time

    @Override
    void tick() {
        long now = Util.getMeasuringTimeMs();
        if (goes != 0 && now >= goes) send();
        // Somebody who has lost or won has something to look at.
        if (sent != 0 && (game.over != 0 || now - sent > LEAVES)) {
            sent = 0;
            if (game.over == 0) {
                page.close(this);
                return;
            }
        }
        if (board.replays() || goes != 0 || sent != 0) return;
        seen();
        Chats.Line newest = line == null ? null : Chats.turn(talk, line.match.id);
        if (newest != null && newest != line && newest.match.turn > line.match.turn) {
            told = false;
            end.part = 0;
            load(newest);
        }
        if (over() && !told) {
            told = true;
            if (result() == 1) Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.3F, 0.4F);
            else Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.7F, 0.3F);
        }
    }

    /** For the player: 1 if they've won, -1 if they've lost, and 2 if nobody has. */
    private int result() {
        return last.over == 2 ? 2 : last.player() == me ? last.over : -last.over;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean back() {
        return popup.close() || board.back();
    }

    @Override
    boolean touches(Vector2f at) {
        return !popup.isOpen() && at.y >= Canvas.LIST && (board.replays() ? !over(at) : board.touches(at));
    }

    /** Whether that's on what's at the end of a game. */
    private boolean over(Vector2f at) {
        return end.part > 0.5F && at.y > Canvas.END - PANEL;
    }

    @Override
    void down(Vector2f at) {
        if (board.replays()) board.skip();
        else board.down(at);
    }

    @Override
    void drag(Vector2f at) {
        board.drag(at);
    }

    @Override
    void up(Vector2f at) {
        board.up(at);
    }

    @Override
    void wheel(Vector2f at, double down) {
        board.wheel(at, down);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        float seconds = MessagesPage.seconds(frame);
        boolean ended = over() && !board.replays();
        end.go(ended, seconds * 9);
        c.back(Canvas.isDark() ? Canvas.BACK : 0xFFF4F5F9);
        boolean wide = Canvas.WIDTH > 150;
        float top = Canvas.LIST + 1.5F, below = Canvas.END - 1;
        if (wide) {
            float side = 58, x = Canvas.RIGHT - side - 5;
            Board.Area beside = new Board.Area(x, top + 2 * ROW + 7, side, below - top - 2 * ROW - 7 - (PANEL + 2) * Board.ease(end.part));
            board.draw(c, seconds, new Board.Area(Canvas.X + 5, top, Canvas.WIDTH - side - 15, below - top), beside);
            player(c, 1 - me, x, top, side);
            player(c, me, x, top + ROW + 2, side);
            if (end.part > 0.01F) end(c, x, below - PANEL, side);
        } else {
            float y = top + ROW + 2.5F, edge = Canvas.X + 2;
            board.draw(c, seconds, new Board.Area(edge, y, Canvas.WIDTH - 4, below - y - (PANEL + 1) * Board.ease(end.part)), null);
            // The other one has more room, as "Me" is always short.
            float all = Math.min(Canvas.WIDTH - 5, 110), left = Canvas.MIDDLE - all / 2, mine = all * 0.47F;
            player(c, me, left, top, mine);
            player(c, 1 - me, left + mine + 1.5F, top, all - mine - 1.5F);
            if (end.part > 0.01F) end(c, Canvas.MIDDLE - Math.min(Canvas.WIDTH - 6, 90) / 2F, below - PANEL, Math.min(Canvas.WIDTH - 6, 90));
        }
        pill(c, wide ? Canvas.X + 5 + (Canvas.WIDTH - 73) / 2F : Canvas.MIDDLE, top + (wide ? 4 : ROW + 6));
        title(c);
        popup.draw(c, seconds, true);
    }

    private void title(Canvas c) {
        c.glassMark(Canvas.Mark.BACK, Canvas.X + 8, Canvas.TOP + 5.6F, 9.4F, phone::back);
        c.boldCentered(kind.title(), Canvas.MIDDLE, Canvas.TOP + 2, 0.46F, Canvas.INK);
        c.centered(c.fit(status(), 0.35F, Canvas.WIDTH - 36), Canvas.MIDDLE, Canvas.TOP + 7.2F, 0.35F, Canvas.SOFT);
        List<Popup.Choice> all = choices();
        if (!all.isEmpty()) c.glassMark(Canvas.Mark.MORE, Canvas.RIGHT - 8, Canvas.TOP + 5.6F, 9.4F, () -> popup.open(Canvas.RIGHT - 3.3F, Canvas.TOP + 11.5F, false, choices()));
    }

    private String status() {
        if (board.replays()) return Canvas.say("game.turn_of", last.player() == me ? Canvas.say("me") : other());
        if (over()) return Canvas.say(words(result()));
        if (sent != 0 || goes != 0 || game == last) return Canvas.say("game.waiting_for", other());
        String more = board.status();
        return more == null ? Canvas.say("game.your_turn") : more;
    }

    static String words(int result) {
        return result == 1 ? "game.won" : result == -1 ? "game.lost" : "game.draw";
    }

    private List<Popup.Choice> choices() {
        List<Popup.Choice> all = new ArrayList<>();
        if (board.replays() || sent != 0 || goes != 0) return all;
        if (last != null && !last.gave && !(last instanceof Sea sea && sea.turn == 1)) all.add(new Popup.Choice(Canvas.Mark.HISTORY, "game.watch", () -> board.replay(last)));
        if (!over() && game != last && last != null) all.add(new Popup.Choice(Canvas.Mark.FLAG, "game.resign", true, () -> page.ask(Ask.sure(Canvas.say("game.resign_sure"), Canvas.say("game.resign_then", other()), Canvas.say("game.resign"), () -> {
            if (sent != 0 || goes != 0 || over()) return;
            // A move that could still be taken back doesn't count.
            if (game.done) game = last.next();
            game.giveUp();
            board.show();
            send();
        }))));
        return all;
    }

    /** Who that is, and whether it's their turn. */
    private void player(Canvas c, int player, float x, float y, float wide) {
        boolean own = player == me, turn = !over() && (board.replays() ? last.player() == player : (game != last) == own && (sent == 0 || !own) || sent != 0 && !own);
        c.glass(x, y, wide, ROW, ROW / 2, Canvas.bar(false));
        if (turn) c.band(x, y, wide, ROW, ROW / 2, 0.6F, Canvas.BLUE);
        ContactsLink.face(c, own ? phone.calls.name() : talk.player(), x + 1.7F, y + 1.7F, ROW - 3.4F);
        float badge = board.badge(c, player, x + wide - 2.8F, y + ROW / 2), size = 0.42F;
        c.bold(c.boldFit(own ? Canvas.say("me") : other(), size, wide - ROW - 3 - badge), x + ROW, y + ROW / 2 - 3.5F * size, size, Canvas.INK);
    }

    private void pill(Canvas c, float middle, float y) {
        float since = Util.getMeasuringTimeMs() - pillSince, part = Math.min(since / 160, (PILL - since) / 260);
        if (part <= 0) return;
        float shown = Board.ease(part), size = 0.42F, wide = c.boldWidth(pill) * size + 9, high = 9;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(was.larger(middle, y + high / 2, 0.7F + 0.3F * shown));
        c.glass(middle - wide / 2, y, wide, high, high / 2, Canvas.sheet());
        c.boldCentered(pill, middle, y + high / 2 - 3.5F * size, size, Canvas.INK);
        c.paint.shift(was);
    }

    /** How it ended, with the way into the next one. */
    private void end(Canvas c, float x, float y, float wide) {
        float down = (1 - Board.ease(end.part)) * (PANEL + 6), middle = x + wide / 2;
        y += down;
        int result = result();
        c.glass(x, y, wide, PANEL, 7.5F, Canvas.sheet());
        c.boldCentered(Canvas.say(words(result)), middle, y + 4, 0.72F, Canvas.INK);
        c.centered(c.fit(last.gave ? Canvas.say("game.resigned", last.player() == me ? Canvas.say("me") : other()) : board.why(), 0.38F, wide - 8), middle, y + 12.5F, 0.38F, Canvas.SOFT);
        pressed(c, Canvas.say("game.new"), middle - 21, y + 20.5F, 42, 11, Canvas.BLUE, () -> page.play(talk, kind, null));
    }

    /** A button of clear glass, which only its words give a color. */
    static void pressed(Canvas c, String text, float x, float y, float wide, float high, int color, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, high, action));
        c.glass(x, y, wide, high, high / 2, Canvas.bar(lit));
        float size = 0.46F;
        c.boldCentered(c.boldFit(text, size, wide - 5), x + wide / 2, y + high / 2 - 3.5F * size, size, color);
    }
}
