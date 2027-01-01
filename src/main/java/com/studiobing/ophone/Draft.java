package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** What's being written in a conversation, with photos that go along and the message it answers. It stays there until it's sent. */
final class Draft {
    private static final float SIZE = Bubbles.SIZE, LINE = Bubbles.LINE, ONE = 11, THUMB = 17, MAP = 29, REPLY = 9, WHEN = 8.4F;
    private static final float BOTTOM = Canvas.END - 1.5F, FACE = 6;
    private static final int ROWS = 5, MOST_PHOTOS = 10;

    final Field field;
    /** Whether there's a button for more next to it, where it starts, and how wide its rows can be. */
    private final boolean plus;
    private final float left;
    final List<Path> photos = new ArrayList<>();
    Chats.@Nullable Line about;
    /** Where the player was when they've put it in here. */
    @Nullable Pin pin;
    /** What happens when somebody would rather talk than write, or null where that's not possible. */
    @Nullable Runnable speaks;
    /** Whether they're talking right now, and what they've said, see {@link VoiceBar}. */
    boolean records;
    Voices.@Nullable Take voice;
    /** When it's going to be sent, or 0 for right away, and what happens when that's pressed. */
    long due;
    @Nullable Runnable times;
    /** Whether the button to send is held to see more, so it isn't an ordinary button. */
    boolean holds;
    /** It's a message that was already sent, and is being changed where it is. */
    boolean edits;
    /** What the rows were broken for. */
    private String broken = "";
    private List<int[]> rows = List.of(new int[]{0, 0});
    private final Canvas.Width width = new Canvas.Width();
    /** The first row that's in sight, and how far the photos have been moved. */
    private int first;
    private float aside;
    /** The color of the button to send, or 0 for the usual one, and whether there isn't one because there's a larger one somewhere else. */
    int color;
    /** What the hint is written in, or 0 for the usual one. */
    int soft;
    boolean bare;
    /** How far it's up, because something else is below it, and how far the button for emoji has made room for the one to send. */
    float lift;
    private float makes;
    private long frame;

    Draft(int most, boolean plus) {
        field = new Field(most);
        this.plus = plus;
        left = Canvas.X + (plus ? 16 : 3);
        field.emoji = true;
    }

    boolean empty() {
        return field.text.isBlank() && photos.isEmpty() && pin == null;
    }

    void add(Path photo) {
        if (photos.contains(photo) || photos.size() >= MOST_PHOTOS) return;
        photos.add(photo);
        aside = Float.MAX_VALUE;
    }

    void clear() {
        field.set("", false);
        photos.clear();
        about = null;
        pin = null;
        due = 0;
        first = 0;
        aside = 0;
    }

    /** How long a line can be. It's another one on every glass, and a page can be made before anybody knows how much of that it gets. */
    private float room() {
        return Canvas.RIGHT - 3 - left - 13.5F - (edits ? 0 : FACE);
    }

    private List<int[]> rows() {
        if (width.changed() || !broken.equals(field.text)) {
            broken = field.text;
            rows = Letters.REGULAR.rows(broken, room() / SIZE);
        }
        return rows;
    }

    private float high() {
        return Math.min(ROWS, rows().size()) * LINE + ONE - LINE + (strip() ? THUMB + 3 : 0) + (about == null ? 0 : REPLY) + (due == 0 ? 0 : WHEN);
    }

    /** Whether something is above the words. */
    private boolean strip() {
        return !photos.isEmpty() || pin != null;
    }

    float bottom() {
        return BOTTOM - lift;
    }

    /** Where it starts on the glass. */
    float top() {
        return bottom() - high();
    }

    boolean has(Vector2f at) {
        return at.y >= top() - 1.5F;
    }

    boolean onPhotos(Vector2f at) {
        float top = top() + (about == null ? 0 : REPLY) + (due == 0 ? 0 : WHEN);
        return strip() && at.x >= left && at.y >= top && at.y < top + THUMB + 3;
    }

    /** Whether the finger is on the button to send. */
    boolean sends(Vector2f at) {
        return !empty() && !bare && at.x >= Canvas.RIGHT - 3 - ONE && at.y >= bottom() - ONE && at.y < bottom() + 1.5F;
    }

    /** Photos have a small picture, and so do stickers, which have nothing around them. */
    static Photos.@Nullable Shown small(Phone phone, Path one) {
        return phone.stickers.is(one) ? phone.stickers.shown(one) : phone.photos.small(one);
    }

    void push(float by) {
        aside += by;
    }

    /** Up and down go to the row above or below, and everything else is the same as in any other field. */
    boolean key(KeyInput input) {
        if (!input.isUp() && !input.isDown()) return field.key(input);
        int at = row(field.caret()), to = at + (input.isUp() ? -1 : 1);
        if (to < 0) field.put(0);
        else if (to >= rows().size()) field.put(field.text.length());
        else field.put(place(to, Letters.REGULAR.width(field.text.substring(rows().get(at)[0], field.caret())) * SIZE));
        return true;
    }

    private int row(int caret) {
        List<int[]> rows = rows();
        int at = 0;
        while (at < rows.size() - 1 && rows.get(at + 1)[0] <= caret) at++;
        return at;
    }

    /** The letter in a row that's this far to the right. */
    private int place(int row, float x) {
        int[] one = rows().get(row);
        int at = one[0];
        while (at < one[1]) {
            int next = at + Character.charCount(field.text.codePointAt(at));
            float before = Letters.REGULAR.width(field.text.substring(one[0], at)) * SIZE, after = Letters.REGULAR.width(field.text.substring(one[0], next)) * SIZE;
            if (x < (before + after) / 2) break;
            at = next;
        }
        return at;
    }

    /** Puts the caret where the finger is. */
    void touch(Vector2f at) {
        field.focused = true;
        float top = textTop();
        if (field.text.isEmpty() || at.y < top) return;
        field.put(place(Within.of(first + (int) ((at.y - top) / LINE), 0, rows().size() - 1), at.x - left - 4));
    }

    private float textTop() {
        return bottom() - Math.min(ROWS, rows().size()) * LINE - (ONE - LINE) / 2;
    }

    /** @param faces opens and closes the emoji, and whether they're open */
    void draw(Canvas c, Phone phone, String hint, boolean green, Runnable more, Runnable send, Runnable faces, boolean open) {
        float top = top(), high = high();
        if (plus) c.glassMark(edits ? Canvas.Mark.CROSS : Canvas.Mark.PLUS, Canvas.X + 3 + ONE / 2, bottom() - ONE / 2, ONE, more);
        float wide = Canvas.RIGHT - 3 - left;
        c.glass(left, top, wide, high, ONE / 2, Canvas.bar(false));
        if (due != 0) {
            String when = LaterSheet.words(due);
            boolean lit = c.lit(c.spot(left, top, wide - 9, WHEN, times == null ? () -> {
            } : times));
            c.mark(Canvas.Mark.CLOCK, left + 3.8F, top + 2.4F, 3.8F, Canvas.BLUE);
            c.bold(when, left + 8.8F, top + 2.8F, 0.4F, lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.3F) : Canvas.BLUE);
            c.mark(Canvas.Mark.NEXT, left + 9.4F + c.boldWidth(when) * 0.4F, top + 2.9F, 2.8F, Canvas.BLUE);
            c.rect(left + 4, top + WHEN - 0.1F, wide - 8, 0.2F, Canvas.LINE);
            cross(c, left + wide - 5.5F, top + 4.3F, () -> due = 0);
            top += WHEN;
        }
        if (about != null) {
            c.text(Canvas.say("reply_to", about.mine ? Canvas.say("message") : ContactsLink.title(about.from)), left + 4, top + 1.8F, 0.32F, Canvas.SOFT);
            c.text(c.fit(Chats.words(about), 0.38F, wide - 14), left + 4, top + 5.2F, 0.38F, Canvas.INK);
            c.rect(left + 4, top + REPLY - 0.1F, wide - 8, 0.2F, Canvas.LINE);
            cross(c, left + wide - 5.5F, top + 4.6F, () -> about = null);
        }
        if (strip()) photos(c, phone, left, top + (about == null ? 0 : REPLY), wide);
        text(c, left + 4, hint);
        long now = Util.getMeasuringTimeMs();
        boolean talks = speaks != null && empty() && !bare && about == null && due == 0;
        makes = Phone.toward(makes, (empty() || bare) && !talks ? 0 : 1, Math.clamp((now - frame) / 1000F, 0, 0.1F) * 18);
        frame = now;
        float middleX = Canvas.RIGHT - 3 - ONE / 2, middleY = bottom() - ONE / 2, face = middleX - 0.3F - 8 * makes;
        if (!edits) {
            boolean over = c.lit(c.spot(face - 4, middleY - ONE / 2, 8, ONE, faces));
            c.mark(Canvas.Mark.EMOJI, face - 2.7F, middleY - 2.7F, 5.4F, open ? Canvas.BLUE : over ? Canvas.INK : soft != 0 ? soft : Canvas.SOFT);
        }
        if (talks) {
            boolean lit = c.lit(c.spot(middleX - 4.6F, middleY - ONE / 2, ONE - 1, ONE, speaks));
            c.mark(Canvas.Mark.WAVEFORM, middleX - 3, middleY - 3, 6, lit ? Canvas.INK : Canvas.SOFT);
        }
        if (empty() || bare) return;
        boolean lit = holds ? c.mouse != null && sends(c.mouse) : c.lit(c.spot(middleX - ONE / 2, middleY - ONE / 2, ONE, ONE, send));
        int color = this.color != 0 ? this.color : green ? Canvas.GREEN : Canvas.BLUE;
        c.disc(middleX, middleY, 4.2F, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        if (edits) c.mark(Canvas.Mark.CHECK, middleX - 2.6F, middleY - 2.6F, 5.2F, Canvas.WHITE);
        else c.mark(Canvas.Mark.SEND, middleX - 3.9F, middleY - 3.9F, 7.8F, Canvas.WHITE);
    }

    private static void cross(Canvas c, float x, float y, Runnable action) {
        boolean lit = c.lit(c.spot(x - 3.5F, y - 3.5F, 7, 7, action));
        c.disc(x, y, 2.4F, lit ? 0xFF6A6A70 : 0xE6505056);
        c.mark(Canvas.Mark.CROSS, x - 1.3F, y - 1.3F, 2.6F, Canvas.WHITE);
    }

    private void photos(Canvas c, Phone phone, float left, float top, float wide) {
        float all = pin == null ? 0 : MAP + 1.5F;
        float[] wides = new float[photos.size()];
        for (int i = 0; i < wides.length; i++) {
            Photos.Shown small = small(phone, photos.get(i));
            wides[i] = small == null ? THUMB * 0.75F : THUMB * Math.clamp((float) small.width() / small.height(), 0.5F, 1.8F);
            all += wides[i] + 1.5F;
        }
        aside = Within.of(aside, 0, Math.max(0, all + 2.5F - wide));
        c.sides(left + 1, left + wide - 1);
        float x = left + 2 - aside;
        if (pin != null) {
            Glimpse.draw(c, phone.atlas, pin, x, top + 2, MAP, THUMB, 3.4F, 0.6F);
            c.mark(Canvas.Mark.PIN, x + MAP / 2 - 3.4F, top + 2 + THUMB / 2 - 6.4F, 6.8F, Canvas.WHITE);
            c.mark(Canvas.Mark.PIN, x + MAP / 2 - 3, top + 2 + THUMB / 2 - 6, 6, Canvas.RED);
            if (x + MAP - 3 > left && x + MAP - 3 < left + wide) cross(c, x + MAP - 3.4F, top + 5.4F, () -> pin = null);
            x += MAP + 1.5F;
        }
        for (int i = 0; i < wides.length; i++) {
            Path photo = photos.get(i);
            Photos.Shown small = small(phone, photo);
            boolean sticker = phone.stickers.is(photo);
            if (!sticker) c.box(x, top + 2, wides[i], THUMB, 3.4F, Canvas.FILL);
            if (small != null && sticker) Bubbles.stick(c, small, x + wides[i] / 2, top + 2 + THUMB / 2, Math.min(THUMB, wides[i] * Math.max(1, (float) small.height() / small.width())), 0);
            else if (small != null) PhotosPage.picture(c, small, x, top + 2, wides[i], THUMB, 3.4F);
            if (VideoLink.is(photo)) c.mark(Canvas.Mark.VIDEO, x + 1.5F, top + THUMB - 3, 4, Canvas.WHITE);
            if (x + wides[i] - 3 > left && x + wides[i] - 3 < left + wide) cross(c, x + wides[i] - 3.4F, top + 5.4F, () -> photos.remove(photo));
            x += wides[i] + 1.5F;
        }
        c.sides(Canvas.X, Canvas.RIGHT);
    }

    private void text(Canvas c, float x, String hint) {
        List<int[]> rows = rows();
        int shown = Math.min(ROWS, rows.size()), caret = row(field.caret());
        // The row that's being written in is always in sight.
        first = Within.of(first, Math.max(0, caret - shown + 1), caret);
        first = Math.min(first, rows.size() - shown);
        float top = textTop();
        if (field.text.isEmpty()) c.text(hint, x, top + 0.75F, SIZE, soft != 0 ? soft : Canvas.SOFT);
        for (int i = 0; i < shown; i++) {
            int[] row = rows.get(first + i);
            String text = field.text.substring(row[0], row[1]);
            float y = top + i * LINE;
            if (field.all() && field.focused) c.box(x - 0.5F, y, Letters.REGULAR.width(text) * SIZE + 1, LINE, 0.6F, Canvas.mix(Canvas.BLUE, Canvas.BLUE & 0xFFFFFF, 0.65F));
            c.text(text, x, y + 0.75F, SIZE, Canvas.INK);
        }
        if (!field.focused || field.all() || Util.getMeasuringTimeMs() / 500 % 2 != 0) return;
        int[] row = rows.get(caret);
        float far = Letters.REGULAR.width(field.text.substring(row[0], Math.max(row[0], field.caret()))) * SIZE;
        c.box(x + Math.min(far, room() + 1) - (far == 0 ? 0.6F : 0.1F), top + (caret - first) * LINE + 0.2F, 0.5F, LINE - 0.6F, 0.2F, Canvas.BLUE);
    }
}
