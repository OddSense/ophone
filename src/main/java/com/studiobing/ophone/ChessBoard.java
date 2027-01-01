package com.studiobing.ophone;

import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The board of {@link Chess}, with the own pieces always at the bottom. A move can be taken back until it's sent. */
final class ChessBoard extends Board {
    static final String PIECES = "chesspieces";
    private static final int GLIDE = 260, WAIT = 650, GONE = 200;
    private static final float TAKEN = 6.5F, BUTTONS = 14;
    private static final int[] WORTH = {0, 1, 3, 3, 5, 9, 0};

    /** A piece on its way to a square, from a place counted in squares. */
    private record Glide(int square, float fromX, float fromY, long since) {
    }

    private final List<Glide> glides = new ArrayList<>();
    /** What was just taken, where, and when. */
    private int gone, goneAt;
    private long goneSince;
    /** The position before the move that's played again, and when that began. */
    private @Nullable Chess before;
    private long began;
    private int picked = -1;
    private boolean held, fresh;
    private final Vector2f finger = new Vector2f();
    /** A pawn at the end of the board that could turn into several things. */
    private @Nullable List<Chess.Move> choices;
    private final Bloom bloom = new Bloom();
    private float x, y, cell = 1;

    ChessBoard(MatchView view) {
        super(view);
        Art.ahead(PIECES);
    }

    private Chess game() {
        return (Chess) view.game;
    }

    /** What's shown now, which is the last turn while that's played again, also if the player has already begun theirs. */
    private Chess shown() {
        return before != null ? before : replaying ? (Chess) view.last : game();
    }

    private boolean replaying;

    @Override
    void show() {
        before = null;
        replaying = false;
        glides.clear();
        picked = -1;
        choices = null;
    }

    @Override
    boolean replay(Game last) {
        Chess chess = (Chess) last;
        if (chess.gave || chess.moves.isEmpty()) return false;
        show();
        before = chess.back();
        replaying = true;
        began = Util.getMeasuringTimeMs();
        return true;
    }

    @Override
    boolean replays() {
        return replaying;
    }

    @Override
    void skip() {
        show();
    }

    private void time() {
        if (!replaying) return;
        long now = Util.getMeasuringTimeMs(), since = now - began;
        if (before != null && since >= WAIT) {
            Chess was = before;
            before = null;
            glide(was, ((Chess) view.last).moves.getLast(), null);
        }
        if (since >= WAIT + GLIDE + 250) replaying = false;
    }

    // ---------------------------------------------------------------- moving

    private float column(int square) {
        return view.me == 0 ? square % 8 : 7 - square % 8;
    }

    private float row(int square) {
        return view.me == 0 ? 7 - square / 8 : square / 8;
    }

    private int square(Vector2f at) {
        float column = (at.x - x) / cell, row = (at.y - y) / cell;
        if (column < 0 || row < 0 || column >= 8 || row >= 8) return -1;
        return view.me == 0 ? (7 - (int) row) * 8 + (int) column : (int) row * 8 + 7 - (int) column;
    }

    /** @param was the position before it
     *  @param from where the piece comes from, in squares, or null if it's from where it stood */
    private void glide(Chess was, Chess.Move move, @Nullable Vector2f from) {
        long now = Util.getMeasuringTimeMs();
        glides.clear();
        glides.add(new Glide(move.to(), from == null ? column(move.from()) : from.x, from == null ? row(move.from()) : from.y, now));
        if (Math.abs(was.board[move.from()]) == Chess.KING && Math.abs(move.to() - move.from()) == 2) {
            boolean kings = move.to() > move.from();
            int rook = kings ? move.to() + 1 : move.to() - 2;
            glides.add(new Glide(kings ? move.to() - 1 : move.to() + 1, column(rook), row(rook), now));
        }
        gone = was.taken(move);
        goneAt = gone != 0 && was.board[move.to()] == 0 ? move.to() + (was.white ? -8 : 8) : move.to();
        goneSince = now;
        Notices.sound(SoundEvents.BLOCK_WOOD_PLACE, gone != 0 ? 1 : 1.4F, 0.35F);
    }

    private void play(Chess.Move move, @Nullable Vector2f from) {
        Chess was = game().copy();
        game().play(move);
        picked = -1;
        choices = null;
        glide(was, move, from);
    }

    private void undo() {
        if (view.game == view.last || !view.game.done) return;
        Chess.Move move = game().moves.getLast();
        view.game = view.last == null ? new Chess() : view.last.next();
        show();
        glides.add(new Glide(move.from(), column(move.to()), row(move.to()), Util.getMeasuringTimeMs()));
        gone = 0;
    }

    /** Somebody wants to go there, which is a question if it's a pawn at the end. */
    private boolean go(int to, @Nullable Vector2f from) {
        List<Chess.Move> all = game().legal().stream().filter(move -> move.from() == picked && move.to() == to).toList();
        if (all.isEmpty()) return false;
        if (all.size() == 1) play(all.getFirst(), from);
        else choices = all;
        return true;
    }

    @Override
    boolean back() {
        if (choices == null) return false;
        choices = null;
        picked = -1;
        return true;
    }

    @Override
    boolean touches(Vector2f at) {
        return choices == null && view.turn() && square(at) >= 0;
    }

    @Override
    void down(Vector2f at) {
        int square = square(at);
        finger.set(at);
        held = false;
        if (square < 0 || !view.turn()) return;
        int piece = game().board[square];
        if (piece != 0 && piece > 0 == game().white) {
            fresh = picked != square;
            picked = square;
            held = true;
        } else if (picked >= 0 && !go(square, null)) picked = -1;
    }

    @Override
    void drag(Vector2f at) {
        finger.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (!held) return;
        held = false;
        int square = square(at);
        // The same square is only a click, and a second one lets go of it.
        if (square == picked) picked = fresh ? picked : -1;
        else if (square < 0 || !go(square, new Vector2f((at.x - x) / cell - 0.5F, (at.y - y) / cell - 0.5F))) picked = -1;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    @Nullable String status() {
        return view.turn() && game().check() >= 0 ? Canvas.say("game.check") : null;
    }

    @Override
    String why() {
        Chess.End end = ((Chess) view.last).end;
        return end == null ? "" : Canvas.say("game.chess." + end.name().toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    float badge(Canvas c, int player, float right, float middle) {
        c.disc(right - 2, middle, 2, 0xFF8A8D99);
        c.disc(right - 2, middle, 1.7F, player == 0 ? 0xFFFFFFFF : 0xFF3C3F4B);
        return 4.5F;
    }

    @Override
    void draw(Canvas c, float seconds, Area room, @Nullable Area side) {
        time();
        float below = side == null && !view.over() ? BUTTONS : 0, size = Math.min(room.wide(), room.high() - 2 * TAKEN - below);
        cell = size / 8;
        x = room.x() + (room.wide() - size) / 2;
        // A little above the middle looks like the middle.
        y = room.y() + TAKEN + Math.max(0, room.high() - size - 2 * TAKEN - below) * 0.3F;
        Chess game = shown();
        taken(c, game, 1 - view.me, x, y - TAKEN + 0.6F);
        taken(c, game, view.me, x, y + size + 0.5F);
        draw(c, game);
        boolean can = view.game != view.last && view.game.done && !replaying && !view.over();
        if (can) {
            float wide = 34, high = 11, all = wide + high + 2, left = side == null ? Canvas.MIDDLE - all / 2 : side.x() + (side.wide() - all) / 2, top = side == null ? y + size + TAKEN + 1.5F : side.y() + 4;
            c.glassMark(Canvas.Mark.UNDO, left + high / 2, top + high / 2, high, this::undo);
            MatchView.pressed(c, Canvas.say("game.send"), left + high + 2, top, wide, high, Canvas.BLUE, view::send);
        }
        if (bloom.go(choices != null)) {
            if (choices != null) choose(c, size);
            else bloom.leave(c);
        }
    }

    /** What one of them has taken, and by how much that's more. */
    private void taken(Canvas c, Chess game, int player, float x, float y) {
        int more = 0;
        for (int piece : game.board) more += piece > 0 == (player == 0) ? WORTH[Math.abs(piece)] : -WORTH[Math.abs(piece)];
        List<Integer> all = game.taken(player == 1);
        float size = 5.4F, wide = all.isEmpty() ? 0 : size + 1.2F;
        for (int i = 1; i < all.size(); i++) wide += all.get(i).equals(all.get(i - 1)) ? 2.4F : 4;
        // Dark pieces couldn't be seen on a dark page.
        if (wide > 0) c.box(x, y, wide, size + 0.4F, 2, Canvas.isDark() ? 0xFF55708C : 0xFFC9D7E6);
        float at = x + 0.6F;
        for (int i = 0; i < all.size(); i++) {
            if (i > 0) at += all.get(i).equals(all.get(i - 1)) ? 2.4F : 4;
            piece(c, player == 1 ? all.get(i) : -all.get(i), at, y + 0.2F, size, 0xFF);
        }
        if (more > 0) c.text("+" + more, x + (wide == 0 ? 0.5F : wide + 1.2F), y + 1.7F, 0.34F, Canvas.SOFT);
    }

    private void draw(Canvas c, Chess game) {
        long now = Util.getMeasuringTimeMs();
        squares(c, x, y, cell);
        Chess.Move last = game.moves.isEmpty() ? null : game.moves.getLast();
        if (last != null) {
            light(c, last.from(), 0x70FFD426);
            light(c, last.to(), 0x80FFD426);
        }
        int check = before == null ? game.check() : -1;
        if (check >= 0) c.glow(x + (column(check) + 0.5F) * cell, y + (row(check) + 0.5F) * cell, cell * 0.95F, 0xFFFF2D20);
        List<Chess.Move> ways = picked >= 0 && view.turn() ? game.legal().stream().filter(move -> move.from() == picked).toList() : List.of();
        if (picked >= 0) light(c, picked, 0x8033A0FF);
        float fade = 1 - (now - goneSince) / (float) GONE;
        if (gone != 0 && fade > 0 && before == null) piece(c, gone, x + column(goneAt) * cell, y + row(goneAt) * cell, cell, Math.round(255 * fade));
        boolean carries = held && picked >= 0 && choices == null;
        for (int i = 0; i < 64; i++) {
            int square = i;
            if (game.board[i] == 0 || carries && i == picked || before == null && glides.stream().anyMatch(one -> one.square == square)) continue;
            piece(c, game.board[i], x + column(i) * cell, y + row(i) * cell, cell, 0xFF);
        }
        for (Chess.Move way : ways) {
            float atX = x + (column(way.to()) + 0.5F) * cell, atY = y + (row(way.to()) + 0.5F) * cell;
            if (game.taken(way) == 0) c.disc(atX, atY, cell * 0.16F, 0x60103A66);
            else c.band(atX - cell * 0.46F, atY - cell * 0.46F, cell * 0.92F, cell * 0.92F, cell * 0.46F, cell * 0.1F, 0x70103A66);
        }
        if (before == null) for (Glide one : glides) {
            float part = ease((now - one.since) / (float) GLIDE);
            piece(c, game.board[one.square], x + (one.fromX + (column(one.square) - one.fromX) * part) * cell, y + (one.fromY + (row(one.square) - one.fromY) * part) * cell, cell, 0xFF);
        }
        if (carries) {
            int square = square(finger);
            if (square >= 0 && ways.stream().anyMatch(way -> way.to() == square)) light(c, square, 0x6633A0FF);
            float large = cell * 1.45F;
            piece(c, game.board[picked], finger.x - large / 2, finger.y - large * 0.62F, large, 0xFF);
        }
    }

    private void light(Canvas c, int square, int color) {
        float atX = x + column(square) * cell, atY = y + row(square) * cell;
        c.part(x, y, 8 * cell, 8 * cell, 2.2F, atX, atY, atX + cell, atY + cell, color);
    }

    /** What a pawn can turn into. */
    private void choose(Canvas c, float size) {
        c.cover();
        c.spot(Canvas.X, Canvas.LIST, Canvas.WIDTH, Canvas.END - Canvas.LIST, this::back);
        float one = Math.max(cell * 1.3F, 12), wide = 4 * one + 4, left = x + (size - wide) / 2, top = y + size / 2 - one / 2 - 2;
        List<Chess.Move> all = List.copyOf(choices);
        int to = all.getFirst().to();
        boolean white = game().white;
        // Out of the square it has reached.
        bloom.draw(c, new Bloom.Plate(x + column(to) * cell, y + row(to) * cell, cell, cell, 2), new Bloom.Plate(left, top, wide, one + 4, 6), Canvas.sheet(), false, null, on -> {
            for (int i = 0; i < 4; i++) {
                Chess.Move move = all.get(i);
                float atX = left + 2 + i * one;
                if (on.lit(on.spot(atX, top + 2, one, one, () -> play(move, null)))) on.box(atX + 0.3F, top + 2.3F, one - 0.6F, one - 0.6F, 4, Canvas.GRAY);
                piece(on, white ? move.into() : -move.into(), atX + 1, top + 3, one - 2, 0xFF);
            }
        });
    }

    // ---------------------------------------------------------------- also for the small picture

    static void squares(Canvas c, float x, float y, float cell) {
        boolean dark = Canvas.isDark();
        float size = 8 * cell, round = Math.min(2.2F, cell * 0.4F);
        c.box(x, y, size, size, round, dark ? 0xFF5F7E9E : 0xFF8DADCB);
        int light = dark ? 0xFFB9C7D6 : 0xFFE7EDF4;
        for (int i = 0; i < 64; i++) if ((i % 8 + i / 8) % 2 == 0) c.part(x, y, size, size, round, x + i % 8 * cell, y + i / 8 * cell, x + (i % 8 + 1) * cell, y + (i / 8 + 1) * cell, light);
        if (!dark) c.band(x, y, size, size, round, 0.25F, 0x30204060);
    }

    static void piece(Canvas c, int piece, float x, float y, float size, int alpha) {
        float from = (Chess.KING - Math.abs(piece)) / 6F, row = piece > 0 ? 0 : 0.5F;
        c.tile(Art.view(PIECES), Art.smooth(), alpha << 24 | 0xFFFFFF, x, y, size, size, 0, x, y, x + size, y + size, from, row, from + 1 / 6F, row + 0.5F);
    }

    static void small(Canvas c, Chess game, int me, float x, float y, float size) {
        float cell = size / 8;
        squares(c, x, y, cell);
        if (!game.moves.isEmpty()) for (int at : new int[]{game.moves.getLast().from(), game.moves.getLast().to()}) {
            float atX = x + (me == 0 ? at % 8 : 7 - at % 8) * cell, atY = y + (me == 0 ? 7 - at / 8 : at / 8) * cell;
            c.part(x, y, size, size, Math.min(2.2F, cell * 0.4F), atX, atY, atX + cell, atY + cell, 0x80FFD426);
        }
        for (int i = 0; i < 64; i++) if (game.board[i] != 0) piece(c, game.board[i], x + (me == 0 ? i % 8 : 7 - i % 8) * cell, y + (me == 0 ? 7 - i / 8 : i / 8) * cell, cell, 0xFF);
    }
}
