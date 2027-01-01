package com.studiobing.ophone;

import java.util.ArrayList;
import java.util.List;

/**
 * Where every line of the words on something ends, and how large they are. On notes and shapes they get smaller until all of them fit, and stay in the
 * middle. A text is as high as its words instead. Each emoji is one letter in here.
 */
record Words(String text, float size, List<int[]> rows, float x, float y, float wide, boolean middle, Letters letters) {
    /** How high a line is, for its size. */
    static final float LINE = 10;
    private static final float SMALLEST = 0.12F;

    static Words of(Boards.Item item) {
        String text = Emoji.show(item.text);
        Letters letters = item.bold ? Letters.SEMIBOLD : Letters.REGULAR;
        if (item.kind == Boards.Kind.TEXT) return new Words(text, item.size, rows(letters, text, item.wide / item.size), 0, 0, item.wide, false, letters);
        float[] room = item.kind == Boards.Kind.NOTE || item.form == null ? new float[]{0.08F, 0.08F, 0.92F, 0.92F} : item.form.room();
        float x = item.wide * room[0], y = item.high * room[1], wide = item.wide * (room[2] - room[0]), high = item.high * (room[3] - room[1]), size = item.size;
        List<int[]> rows = rows(letters, text, wide / size);
        while (size > SMALLEST && (rows.size() * LINE * size > high || broken(text, rows))) {
            size = Math.max(SMALLEST, size * 0.92F);
            rows = rows(letters, text, wide / size);
        }
        return new Words(text, size, rows, x, y + (high - rows.size() * LINE * size) / 2, wide, true, letters);
    }

    /** Each line that somebody has written, and those broken up again where there's no more room. */
    private static List<int[]> rows(Letters letters, String text, float room) {
        List<int[]> rows = new ArrayList<>();
        for (int from = 0; from <= text.length(); ) {
            int to = text.indexOf('\n', from);
            if (to < 0) to = text.length();
            for (int[] row : letters.rows(text.substring(from, to), Math.max(8, room))) rows.add(new int[]{from + row[0], from + row[1]});
            from = to + 1;
        }
        return rows;
    }

    /** Whether a word goes on in the next line. */
    private static boolean broken(String text, List<int[]> rows) {
        for (int i = 0; i + 1 < rows.size(); i++) {
            int end = rows.get(i)[1];
            if (end > 0 && end == rows.get(i + 1)[0] && end < text.length() && !Character.isWhitespace(text.charAt(end - 1)) && !Character.isWhitespace(text.charAt(end))
                && text.charAt(end - 1) != '-' && !Emoji.is(text.charAt(end)) && !Emoji.is(text.charAt(end - 1))) return true;
        }
        return false;
    }

    /** How high all of them are together. */
    float high() {
        return rows.size() * LINE * size;
    }

    String says(int at) {
        return text.substring(rows.get(at)[0], rows.get(at)[1]);
    }

    /** Where a line starts. */
    float left(int row) {
        return middle ? x + (wide - letters.width(says(row).stripTrailing()) * size) / 2 : x;
    }

    /** The line that a place in the text is on. Between two of them it's the later one. */
    int row(int caret) {
        int row = 0;
        while (row + 1 < rows.size() && caret >= rows.get(row + 1)[0]) row++;
        return row;
    }

    /** Where the caret is, from the top left of the thing: its middle and the top of its line. */
    float[] place(int caret) {
        int row = row(caret);
        int from = rows.get(row)[0], to = Within.of(caret, from, rows.get(row)[1]);
        return new float[]{left(row) + letters.width(text.substring(from, to)) * size, y + row * LINE * size};
    }

    /** The place in the text that's closest to there. */
    int at(float atX, float atY) {
        int row = Within.of((long) Math.floor((atY - y) / (LINE * size)), 0, rows.size() - 1);
        int from = rows.get(row)[0], to = rows.get(row)[1];
        float left = left(row);
        // The end of a line that goes on belongs to the next one.
        while (to > from && row + 1 < rows.size() && to == rows.get(row + 1)[0]) to--;
        int best = from;
        float near = Float.MAX_VALUE;
        for (int i = from; i <= to; i++) {
            float far = Math.abs(left + letters.width(text.substring(from, i)) * size - atX);
            if (far >= near) break;
            near = far;
            best = i;
        }
        return best;
    }
}
