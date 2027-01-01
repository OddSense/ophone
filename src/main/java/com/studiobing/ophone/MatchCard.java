package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/** What a game looks like in a conversation: a small picture of how it stands, and whose turn it is. */
final class MatchCard {
    static final float WIDE = 50, HIGH = 62;
    private static final float PICTURE = 46, ROUND = 4.6F;
    /** Reading one means playing all of it again, so that's done once for each message. */
    private static final Map<Match, Optional<Game>> games = Collections.synchronizedMap(new WeakHashMap<>());

    private MatchCard() {
    }

    /** Whether that's really a game, as anything could have been sent. */
    static boolean fine(Match match) {
        return game(match) != null;
    }

    /** How it stands after that turn, or null if it isn't a game. Nobody may change what comes out of this. */
    static @Nullable Game game(Match match) {
        return games.computeIfAbsent(match, one -> Optional.ofNullable(Game.read(one))).orElse(null);
    }

    /** @param line the message with its newest turn */
    static void draw(Canvas c, Phone phone, Chats.Talk talk, Chats.Line line, float x, float y) {
        Game game = game(line.match);
        boolean dark = Canvas.isDark();
        int above = switch (line.match.kind) {
            case CHESS -> dark ? 0xFF3A4D63 : 0xFFC4D4E5;
            case SEA -> dark ? 0xFF0F3560 : 0xFF8CCBF2;
            case POOL -> dark ? 0xFF123F33 : 0xFFA9DCC6;
            case FOUR -> dark ? 0xFF3D3019 : 0xFFFFDC9A;
        };
        c.fade(x, y, WIDE, HIGH, ROUND, Canvas.mix(above, 0xFFFFFFFF, dark ? 0.05F : 0.25F), above);
        c.part(x, y, WIDE, HIGH, ROUND, x, y + PICTURE, x + WIDE, y + HIGH, dark ? 0xFF26262A : 0xFFF1F1F4);
        c.bold(line.match.kind.title(), x + 4, y + PICTURE + 2.8F, 0.44F, Canvas.INK);
        if (game == null) return;
        int me = line.mine ? game.player() : 1 - game.player();
        float middle = x + WIDE / 2, size = PICTURE - 6;
        switch (game) {
            case Chess chess -> ChessBoard.small(c, chess, me, middle - size / 2, y + 3, size);
            case Sea sea -> SeaBoard.small(c, sea, me, middle - size / 2, y + 3, size);
            case Pool pool -> PoolBoard.small(c, pool, new Board.Area(x + 2, y + 2, WIDE - 4, PICTURE - 4));
            case Four four -> FourBoard.small(c, four, x + 2.5F, y + 2, WIDE - 5, PICTURE - 4);
            default -> throw new IllegalStateException();
        }
        int result = game.over == 2 || game.over == 0 ? game.over : line.mine ? game.over : -game.over;
        boolean turn = result == 0 && !line.mine;
        c.text(Canvas.say(result != 0 ? MatchView.words(result) : turn ? "game.your_turn" : "game.waiting"), x + 4, y + PICTURE + 9, 0.38F, turn ? Canvas.BLUE : Canvas.SOFT);
    }
}
