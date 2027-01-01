package com.studiobing.ophone;

import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Block Blast, a game from the App Store: shapes go from the hand onto the board, and what's cleared turns into confetti. The rules are in {@link Blocks}. */
final class BlocksPage extends Page {
    /** Light, middle, and dark for each color. */
    private static final int[][] COLORS = {null, {0xFFFF8A80, 0xFFF4473F, 0xFFB51F25}, {0xFFFFC266, 0xFFFF9318, 0xFFC25F00}, {0xFFFFEC8A, 0xFFFFCE1F, 0xFFC99400}, {0xFF9BEF8B, 0xFF3FCB4C, 0xFF1C8A33},
        {0xFF8FE9FF, 0xFF25BFEA, 0xFF0A7FA8}, {0xFF93B1FF, 0xFF4672F6, 0xFF2443B4}, {0xFFDFA3FF, 0xFFAA52EE, 0xFF6E25AE}};
    private static final float CELL = 7.75F, BOARD = CELL * Blocks.SIZE, TOP = 43, HAND = 126, SMALL = 3.7F, LIFT = 11;
    private static float LEFT;

    static {
        Canvas.fit(() -> LEFT = Canvas.MIDDLE - BOARD / 2);
    }

    private static final int CLEAR = 420, OVER = 900;

    /** A piece of confetti. */
    private static final class Piece {
        float x, y, right, down, turn, turns, size;
        int color;
        long since;
    }

    private record Cleared(int color, float x, float y, long at) {
    }

    private record Word(String text, float x, float y, float size, int color, long since) {
    }

    private final Path file;
    private final Random random = new Random();
    private final Blocks game;
    private boolean playing, menu;
    private final Bloom pause = new Bloom();
    private int held = -1;
    private final Vector2f finger = new Vector2f(), from = new Vector2f();
    /** How large the held one is on its way up, and where the others come from. */
    private float grown, shownScore;
    private final float[] arrive = new float[Blocks.HAND];
    private final List<Piece> pieces = new ArrayList<>();
    private final List<Cleared> cleared = new ArrayList<>();
    private final List<Word> words = new ArrayList<>();
    private int[] popped = new int[Blocks.SIZE * Blocks.SIZE];
    private long ended, drawn, shook = -1000;
    private int bestBefore;

    BlocksPage(Phone phone) {
        super(phone, App.BLOCKS);
        file = phone.settings.folder().resolve("blocks.json");
        game = Blocks.read(file, random);
        shownScore = game.score;
        bestBefore = game.best;
    }

    Blocks game() {
        return game;
    }

    @Override
    boolean night() {
        return true;
    }

    @Override
    boolean back() {
        if (menu) menu = false;
        else if (playing) playing = false;
        else return false;
        return true;
    }

    @Override
    void closed() {
        held = -1;
        Kept.write(file, game);
    }

    private void again() {
        bestBefore = game.best;
        game.start();
        shownScore = 0;
        playing = true;
        menu = false;
        ended = 0;
        cleared.clear();
        words.clear();
        for (int i = 0; i < arrive.length; i++) arrive[i] = -i * 0.25F;
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.2F, 0.4F);
    }

    // ---------------------------------------------------------------- the finger

    static float handX(int i) {
        return Canvas.MIDDLE + (i - 1) * 22.5F;
    }

    static float handY() {
        return HAND;
    }

    /** Where the finger has to let go so the held shape ends up there. */
    static Vector2f target(Blocks.Shape shape, int x, int y) {
        return new Vector2f(LEFT + (x + shape.wide() / 2F) * CELL, TOP + (y + shape.high()) * CELL + LIFT);
    }

    @Override
    boolean touches(Vector2f at) {
        return playing && !menu && !game.over && at.y > HAND - 14 && at.y < Canvas.END - 2 && pick(at) >= 0;
    }

    private int pick(Vector2f at) {
        for (int i = 0; i < Blocks.HAND; i++) if (game.hand[i] != null && Math.abs(at.x - handX(i)) < 11.2F) return i;
        return -1;
    }

    @Override
    void down(Vector2f at) {
        held = pick(at);
        finger.set(at);
        from.set(at);
        grown = 0;
        Notices.sound(SoundEvents.BLOCK_WOOL_HIT, 1.6F, 0.3F);
    }

    @Override
    void drag(Vector2f at) {
        finger.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (held < 0) return;
        finger.set(at);
        int[] place = place();
        int which = held;
        held = -1;
        if (place == null) {
            // Back into the hand.
            arrive[which] = 0.55F;
            Notices.sound(SoundEvents.BLOCK_WOOL_PLACE, 0.8F, 0.3F);
            return;
        }
        put(which, place[0], place[1]);
    }

    /** The top left cell that the held one would go to, or null if it can't. */
    private int @Nullable [] place() {
        Blocks.Shape shape = game.hand[held];
        if (shape == null) return null;
        float x = (finger.x - shape.wide() * CELL / 2 - LEFT) / CELL, y = (finger.y - LIFT - shape.high() * CELL - TOP) / CELL;
        int[] best = null;
        float near = 1.1F;
        // The closest place it fits, if that's not more than about one cell away.
        for (int j = (int) Math.floor(y); j <= Math.ceil(y); j++) for (int i = (int) Math.floor(x); i <= Math.ceil(x); i++) {
            float far = (float) Math.hypot(i - x, j - y);
            if (far >= near || !game.fits(shape, i, j)) continue;
            near = far;
            best = new int[]{i, j};
        }
        return best;
    }

    private void put(int which, int x, int y) {
        Blocks.Shape shape = game.hand[which];
        int[] before = game.board.clone();
        long now = Util.getMeasuringTimeMs();
        boolean last = java.util.Arrays.stream(game.hand).filter(java.util.Objects::nonNull).count() == 1;
        Blocks.Result result = game.place(which, x, y);
        for (int j = 0; j < shape.high(); j++) for (int i = 0; i < shape.wide(); i++) if (shape.cells()[j][i]) {
            before[(y + j) * Blocks.SIZE + x + i] = shape.color;
            popped[(y + j) * Blocks.SIZE + x + i] = (int) (now % 1_000_000);
        }
        if (last) for (int i = 0; i < arrive.length; i++) arrive[i] = -i * 0.3F;
        Notices.sound(SoundEvents.BLOCK_WOOD_PLACE, 1.3F, 0.5F);
        float middleX = LEFT + (x + shape.wide() / 2F) * CELL, middleY = TOP + (y + shape.high() / 2F) * CELL;
        if (result.lines() > 0) {
            boolean[] seen = new boolean[before.length];
            for (int row : result.rows()) for (int i = 0; i < Blocks.SIZE; i++) clear(before, seen, i, row, now + Math.round(Math.abs(i - x) * 26F));
            for (int column : result.columns()) for (int i = 0; i < Blocks.SIZE; i++) clear(before, seen, column, i, now + Math.round(Math.abs(i - y) * 26F));
            shook = now;
            // One step higher each time it goes on.
            float pitch = (float) Math.pow(2, Math.min(result.combo() - 1, 12) / 12F);
            Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.8F * pitch, 0.6F);
            Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.0F * pitch, 0.35F);
            if (result.lines() > 1) Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.2F * pitch, 0.35F);
            words.clear();
            String text = result.empty() ? Canvas.say("blocks.empty") : result.lines() > 1 ? Canvas.say("blocks.lines", result.lines()) : result.combo() > 1 ? Canvas.say("blocks.combo", result.combo()) : null;
            float shownX = Within.of(middleX, LEFT + 16, LEFT + BOARD - 16);
            if (text != null) words.add(new Word(text, Canvas.MIDDLE, TOP + BOARD / 2 - 6, result.empty() ? 1.15F : 1, COLORS[shape.color][0], now));
            words.add(new Word("+" + result.points(), shownX, Within.of(middleY, TOP + 6, TOP + BOARD - 8) + (text != null && Math.abs(middleY - TOP - BOARD / 2) < 10 ? 12 : 0), 0.7F, 0xFFFFFFFF, now));
        }
        if (game.over) {
            ended = now;
            Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F, 0.6F);
            Kept.write(file, game);
        }
    }

    private void clear(int[] before, boolean[] seen, int x, int y, long at) {
        int cell = y * Blocks.SIZE + x;
        if (seen[cell]) return;
        seen[cell] = true;
        float left = LEFT + x * CELL, top = TOP + y * CELL;
        cleared.add(new Cleared(before[cell], left, top, at));
        for (int i = 0; i < 3; i++) {
            Piece piece = new Piece();
            piece.x = left + CELL * random.nextFloat();
            piece.y = top + CELL * random.nextFloat();
            piece.right = (random.nextFloat() - 0.5F) * 46;
            piece.down = -18 - random.nextFloat() * 34;
            piece.turn = random.nextFloat() * 6;
            piece.turns = (random.nextFloat() - 0.5F) * 16;
            piece.size = 0.9F + random.nextFloat() * 1.3F;
            piece.color = COLORS[random.nextInt(4) == 0 ? 1 + random.nextInt(Blocks.COLORS) : before[cell]][random.nextInt(2)];
            piece.since = at;
            pieces.add(piece);
        }
    }

    // ---------------------------------------------------------------- drawing

    @Override
    boolean back(Canvas c) {
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0xFF3A2A86, 0xFF241A5E, 0xFF140F38);
        return true;
    }

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        if (!backed) back(c);
        if (!playing) {
            start(c, now);
            return;
        }
        shownScore = Phone.toward(shownScore, game.score, seconds * 9);
        if (Math.abs(shownScore - game.score) < 1) shownScore = game.score;

        c.mark(Canvas.Mark.TROPHY, Canvas.X + 5, 20.2F, 5.4F, 0xFFFFCE1F);
        c.bold(number(game.best), Canvas.X + 11.6F, 21.2F, 0.46F, 0xFFFFE08A);
        c.glassMark(Canvas.Mark.PAUSE, Canvas.RIGHT - 9, 23, 9.4F, () -> menu = true);
        String score = number(Math.round(shownScore));
        float size = Math.min(1.7F, 40 / Math.max(1, c.boldWidth(score)));
        c.boldCentered(score, Canvas.MIDDLE, 35 - size * 6.6F, size, Canvas.WHITE);

        board(c, now);
        // Gray from the bottom up when it's over.
        hand(c, now, seconds);
        confetti(c, now, seconds);
        words(c, now);
        if (game.over && now - ended > OVER) over(c, Math.min(1, (now - ended - OVER) / 250F));
        else if (pause.go(menu)) menu(c);
    }

    private static String number(int number) {
        return String.format(java.util.Locale.US, "%,d", number);
    }

    private void board(Canvas c, long now) {
        // A little shake when something's cleared.
        float shake = Math.max(0, 1 - (now - shook) / 260F), off = (float) Math.sin((now - shook) / 18F) * shake * 0.7F;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + off * was.size(), was.y(), was.size()));
        c.box(LEFT - 1.6F, TOP - 1.6F, BOARD + 3.2F, BOARD + 3.2F, 3.4F, 0xFF120D33);
        c.rim(LEFT - 1.6F, TOP - 1.6F, BOARD + 3.2F, BOARD + 3.2F, 3.4F, 0.5F);
        int[] place = held < 0 ? null : place();
        Blocks.Shape shape = held < 0 ? null : game.hand[held];
        Blocks.Result look = place == null ? null : game.look(shape, place[0], place[1]);
        for (int y = 0; y < Blocks.SIZE; y++) for (int x = 0; x < Blocks.SIZE; x++) {
            float left = LEFT + x * CELL, top = TOP + y * CELL;
            int cell = game.board[y * Blocks.SIZE + x];
            boolean here = place != null && y >= place[1] && y < place[1] + shape.high() && x >= place[0] && x < place[0] + shape.wide() && shape.cells()[y - place[1]][x - place[0]];
            boolean full = look != null && (look.rows().contains(y) || look.columns().contains(x));
            if (cell == 0) {
                c.box(left + 0.3F, top + 0.3F, CELL - 0.6F, CELL - 0.6F, 1.1F, 0xFF231A52);
                if (here) block(c, shape.color, left, top, CELL, full ? 0.85F : 0.45F, false);
                continue;
            }
            float since = ((now % 1_000_000) - popped[y * Blocks.SIZE + x]) / 160F, grow = since < 0 || since > 1 ? 1 : 1 + 0.16F * (float) Math.sin(Math.PI * since);
            boolean gray = game.over && now - ended > (Blocks.SIZE - y) * 70L;
            // What would go away has the color of what makes it go.
            block(c, gray ? 0 : full ? shape.color : cell, left - CELL * (grow - 1) / 2, top - CELL * (grow - 1) / 2, CELL * grow, 1, full);
        }
        for (var each = cleared.iterator(); each.hasNext(); ) {
            Cleared one = each.next();
            float part = (now - one.at) / (float) CLEAR;
            if (part >= 1) {
                each.remove();
                continue;
            }
            float grow = part < 0 ? 1 : part < 0.25F ? 1 + part * 0.7F : 1.175F * (1 - (part - 0.25F) / 0.75F);
            block(c, one.color, one.x + CELL * (1 - grow) / 2, one.y + CELL * (1 - grow) / 2, CELL * grow, 1, part >= 0);
        }
        c.paint.shift(was);
    }

    /** One block, like a candy: lighter on top, darker below, and a bright edge. */
    private static void block(Canvas c, int color, float x, float y, float size, float strong, boolean bright) {
        if (size < 0.4F) return;
        int[] colors = color == 0 ? new int[]{0xFF7B7892, 0xFF5B5874, 0xFF3F3D57} : COLORS[color];
        float gap = size * 0.03F, round = size * 0.2F, inside = size - 2 * gap;
        int alpha = Math.round(255 * strong) << 24;
        c.box(x + gap, y + gap, inside, inside, round, colors[2] & 0xFFFFFF | alpha);
        c.fade(x + gap, y + gap, inside, inside * 0.9F, round, colors[0] & 0xFFFFFF | alpha, colors[1] & 0xFFFFFF | alpha);
        float edge = size * 0.15F;
        c.fade(x + edge, y + edge, size - 2 * edge, size * 0.62F, round * 0.7F, colors[1] & 0xFFFFFF | alpha, Canvas.mix(colors[1], colors[0], 0.35F) & 0xFFFFFF | alpha);
        if (bright) c.box(x + gap, y + gap, inside, inside, round, 0x40FFFFFF);
    }

    private static void shape(Canvas c, Blocks.Shape shape, float middleX, float middleY, float cell, float strong) {
        float left = middleX - shape.wide() * cell / 2, top = middleY - shape.high() * cell / 2;
        for (int y = 0; y < shape.high(); y++) for (int x = 0; x < shape.wide(); x++) if (shape.cells()[y][x]) block(c, shape.color, left + x * cell, top + y * cell, cell, strong, false);
    }

    private void hand(Canvas c, long now, float seconds) {
        for (int i = 0; i < Blocks.HAND; i++) {
            arrive[i] = Math.min(1, arrive[i] + seconds * 4);
            Blocks.Shape shape = game.hand[i];
            if (shape == null || i == held) continue;
            float part = Math.max(0, arrive[i]), bounce = 1 + 0.16F * (float) Math.sin(Math.PI * part) * part;
            if (part == 0) continue;
            shape(c, shape, handX(i), HAND + 2, SMALL * part * bounce, game.over || game.fits(shape) ? 1 : 0.35F);
        }
        if (held < 0 || game.hand[held] == null) return;
        grown = Phone.toward(grown, 1, seconds * 22);
        Blocks.Shape shape = game.hand[held];
        float cell = SMALL + (CELL - SMALL) * grown, y = finger.y - (LIFT + shape.high() * cell / 2) * grown;
        shape(c, shape, finger.x + (handX(held) - from.x) * (1 - grown), y, cell, 0.96F);
    }

    private void confetti(Canvas c, long now, float seconds) {
        for (var each = pieces.iterator(); each.hasNext(); ) {
            Piece piece = each.next();
            float age = (now - piece.since) / 1000F;
            if (age < 0) continue;
            if (age > 1.3F) {
                each.remove();
                continue;
            }
            piece.down += 95 * seconds;
            piece.x += piece.right * seconds;
            piece.y += piece.down * seconds;
            piece.turn += piece.turns * seconds;
            float wide = piece.size * Math.abs((float) Math.cos(piece.turn)) + 0.25F, x = piece.x, y = piece.y, cos = (float) Math.cos(piece.turn * 0.6F), sin = (float) Math.sin(piece.turn * 0.6F);
            int alpha = Math.round(255 * Math.min(1, (1.3F - age) * 3)) << 24;
            c.line(x - cos * piece.size * 0.6F, y - sin * piece.size * 0.6F, x + cos * piece.size * 0.6F, y + sin * piece.size * 0.6F, wide, piece.color & 0xFFFFFF | alpha);
        }
    }

    private void words(Canvas c, long now) {
        for (var each = words.iterator(); each.hasNext(); ) {
            Word word = each.next();
            float part = (now - word.since) / 1100F;
            if (part >= 1) {
                each.remove();
                continue;
            }
            float in = Math.min(1, part * 7), size = word.size * (0.5F + 0.5F * in + 0.14F * (float) Math.sin(Math.PI * in)), y = word.y - part * 6;
            int alpha = Math.round(255 * Math.min(1, (1 - part) * 3.5F)) << 24;
            float off = 0.35F;
            for (int i = 0; i < 4; i++) c.boldCentered(word.text, word.x + (i % 2 == 0 ? -off : off), y - size * 3.6F + (i < 2 ? -off : off) + 0.2F, size, 0x140F38 | alpha);
            c.boldCentered(word.text, word.x, y - size * 3.6F, size, word.color & 0xFFFFFF | alpha);
        }
    }

    // ---------------------------------------------------------------- before and after

    /** Four blocks of the name, and shapes that fall behind it. */
    private void start(Canvas c, long now) {
        Random same = new Random(4);
        for (int i = 0; i < 11; i++) {
            Blocks.Shape shape = new Blocks.Shape(same.nextInt(24), 1 + same.nextInt(Blocks.COLORS));
            float x = Canvas.X + 6 + same.nextFloat() * (Canvas.WIDTH - 12), speed = 5 + same.nextFloat() * 7, start = same.nextFloat() * 200;
            float y = Canvas.Y - 20 + (start + now / 1000F * speed) % (Canvas.HEIGHT + 40);
            shape(c, shape, x, y, 3.4F, 0.22F);
        }
        String[] words = {"BLOCK", "BLAST"};
        int[][] tints = {{1, 2, 3, 4, 5}, {6, 7, 1, 2, 3}};
        for (int row = 0; row < 2; row++) for (int i = 0; i < 5; i++) {
            float size = 11.6F, x = Canvas.MIDDLE + (i - 2.5F) * 12.2F + 0.3F, y = 40 + row * 12.4F + (float) Math.sin(now / 420F + i * 0.6F + row) * 0.8F;
            block(c, tints[row][i], x, y, size, 1, false);
            c.boldCentered(words[row].substring(i, i + 1), x + size / 2, y + size / 2 - 3.15F, 0.92F, 0x40000000);
            c.boldCentered(words[row].substring(i, i + 1), x + size / 2, y + size / 2 - 3.5F, 0.92F, Canvas.WHITE);
        }
        c.mark(Canvas.Mark.TROPHY, Canvas.MIDDLE - 4 - c.boldWidth(number(game.best)) * 0.31F, 76.5F, 7, 0xFFFFCE1F);
        c.boldCentered(number(game.best), Canvas.MIDDLE + 4, 77.3F, 0.62F, 0xFFFFE08A);
        boolean goes = !game.over && game.score > 0;
        big(c, Canvas.say(goes ? "blocks.continue" : "blocks.play"), 94, 4, () -> {
            if (goes) {
                playing = true;
                shownScore = game.score;
            } else again();
        });
        if (goes) big(c, Canvas.say("blocks.new"), 110, 6, this::again);
    }

    private static void big(Canvas c, String text, float y, int color, Runnable action) {
        float wide = 44, x = Canvas.MIDDLE - wide / 2, high = 12.5F;
        boolean lit = c.lit(c.spot(x, y, wide, high + 1, action));
        c.box(x, y + 1.3F, wide, high, high / 2, COLORS[color][2]);
        c.fade(x, y + (lit ? 0.5F : 0), wide, high, high / 2, COLORS[color][0], COLORS[color][1]);
        c.boldCentered(text, Canvas.MIDDLE, y + (lit ? 0.5F : 0) + 4.05F, 0.62F, Canvas.WHITE);
    }

    private void veil(Canvas c, float part) {
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0xB8 * part) << 24 | 0x100B2E);
    }

    /** The game gets dark, and the buttons come from the front. */
    private void menu(Canvas c) {
        float part = pause.part(0, 1);
        veil(c, part);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> menu = false);
        c.larger(Canvas.MIDDLE, 85, 0.8F + 0.2F * pause.size(), () -> c.faint(part, () -> c.asleep(!pause.ready(), () -> paused(c))));
    }

    private void paused(Canvas c) {
        c.boldCentered(Canvas.say("blocks.paused"), Canvas.MIDDLE, 50, 1, Canvas.WHITE);
        big(c, Canvas.say("blocks.continue"), 70, 4, () -> menu = false);
        big(c, Canvas.say("blocks.again"), 87, 6, this::again);
        big(c, Canvas.say("blocks.home"), 104, 7, () -> {
            menu = false;
            playing = false;
        });
    }

    private void over(Canvas c, float part) {
        veil(c, part);
        boolean best = game.score > bestBefore && game.score > 0;
        c.boldCentered(Canvas.say(best ? "blocks.best" : "blocks.over"), Canvas.MIDDLE, 46, 0.86F, best ? 0xFFFFCE1F : Canvas.WHITE);
        String score = number(game.score);
        float size = Math.min(2.3F, 56 / Math.max(1, c.boldWidth(score)));
        c.boldCentered(score, Canvas.MIDDLE, 60, size, Canvas.WHITE);
        if (!best) {
            c.mark(Canvas.Mark.TROPHY, Canvas.MIDDLE - 4 - c.boldWidth(number(game.best)) * 0.25F, 82, 5.6F, 0xFFFFCE1F);
            c.boldCentered(number(game.best), Canvas.MIDDLE + 3.4F, 82.9F, 0.5F, 0xFFFFE08A);
        }
        big(c, Canvas.say("blocks.again"), 97, 4, this::again);
    }
}
