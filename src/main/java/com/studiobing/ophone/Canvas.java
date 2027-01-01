package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What pages draw with: the glass, everything that can be pressed on it, and the pieces that all apps are made of. */
final class Canvas {
    static final int X = Pose.GLASS_X, Y = Pose.GLASS_Y, HEIGHT = Pose.GLASS_HEIGHT, BOTTOM = Y + HEIGHT;
    /** These are different for each iPhone, and so is everything that's worked out from them, see {@link #fit}. */
    static int WIDTH = Handset.PRO_16.size.glass(), RIGHT = X + WIDTH, MIDDLE = X + WIDTH / 2;
    /** How round the glass is, and the same for its left side, where one has a hinge. */
    static float ROUND = Handset.PRO_16.size.round(), NEAR = Handset.PRO_16.size.near();
    private static final List<Runnable> FITS = new ArrayList<>();

    /** Works something out from how large the glass is, now and whenever that changes. What it needs has done the same before. */
    static void fit(Runnable what) {
        what.run();
        FITS.add(what);
    }

    static void size(int width, float round, float near) {
        if (width == WIDTH && round == ROUND && near == NEAR) return;
        WIDTH = width;
        RIGHT = X + width;
        MIDDLE = X + width / 2;
        ROUND = round;
        NEAR = near;
        for (int i = 0; i < FITS.size(); i++) FITS.get(i).run();
    }

    /** Draws something or asks it something as if the glass was only this wide, for an app that doesn't have all of it. */
    static void narrow(int width, float round, float near, Runnable what) {
        int was = WIDTH;
        float roundWas = ROUND, nearWas = NEAR;
        size(width, round, near);
        try {
            what.run();
        } finally {
            size(was, roundWas, nearWas);
        }
    }

    /** For whatever remembers how something fits: it doesn't anymore once the glass is another width. */
    static final class Width {
        private int was;

        /** Whether it's another one than the last time. */
        boolean changed() {
            boolean is = was != WIDTH;
            was = WIDTH;
            return is;
        }
    }

    /** Below the clock and the battery. */
    static final int TOP = Y + Pose.STATUS;
    /** Above the line at the bottom that goes home. */
    static final int END = BOTTOM - Pose.HOME;
    /** Below a page's title: the small one with a way back, and the large one. */
    static final int LIST = TOP + 12, LARGE = TOP + 14;
    static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;
    /** What words are written in, and what's behind them: a page, a page with cards on it, a card, and something to fill in or to press. */
    static int INK, BACK, GROUND, CARD, FILL;
    /** Something under the mouse, less important words, lines between rows, and the small arrows at their ends. */
    static int GRAY, SOFT, LINE, FAINT;
    static int BLUE, GREEN, RED, YELLOW, ORANGE, PURPLE, PINK, TEAL;
    private static boolean dark;

    static {
        dress(true);
    }

    /** All of Apple's colors, for the dark look or the light one. */
    static void dress(boolean dark) {
        Canvas.dark = dark;
        INK = dark ? WHITE : BLACK;
        BACK = dark ? BLACK : WHITE;
        GROUND = dark ? BLACK : 0xFFF2F2F7;
        CARD = dark ? 0xFF1C1C1E : WHITE;
        FILL = dark ? 0xFF2C2C2E : 0xFFE9E9EB;
        GRAY = dark ? 0xFF3A3A3C : 0xFFD1D1D6;
        SOFT = dark ? 0xFF98989F : 0xFF85858B;
        LINE = dark ? 0xFF2E2E31 : 0xFFDADADD;
        FAINT = dark ? 0xFF5A5A5F : 0xFFC0C0C5;
        BLUE = dark ? 0xFF0A84FF : 0xFF007AFF;
        GREEN = dark ? 0xFF30D158 : 0xFF34C759;
        RED = dark ? 0xFFFF453A : 0xFFFF3B30;
        YELLOW = dark ? 0xFFFFD60A : 0xFFFFCC00;
        ORANGE = dark ? 0xFFFF9F0A : 0xFFFF9500;
        PURPLE = dark ? 0xFF5E5CE6 : 0xFF5856D6;
        PINK = dark ? 0xFFFF375F : 0xFFFF2D55;
        TEAL = dark ? 0xFF64D2FF : 0xFF32ADE6;
    }

    static boolean isDark() {
        return dark;
    }

    /** Draws something in the dark look, whatever the phone's is, like the camera and the calculator always are. */
    static void always(boolean dark, Runnable what) {
        boolean was = Canvas.dark;
        if (was == dark) {
            what.run();
            return;
        }
        dress(dark);
        try {
            what.run();
        } finally {
            dress(was);
        }
    }

    /** What glass shows behind it, or null for none. */
    static @Nullable GpuTextureView behind;
    /** The same, but light enough for letters made of glass. */
    static @Nullable GpuTextureView shine;
    /** Where the page is whose own picture that is, as it moves along with it, or null for one that fills the screen and stays where it is. */
    static Paint.@Nullable Shift along;
    /** It's only drawn to be behind glass, so all glass is left out, with everything on it. */
    static boolean bare;
    /** Whether anything made of glass was on the page. */
    static boolean glassy;
    /** Where glass would be right now. */
    private final List<float[]> panes = new ArrayList<>();

    static final float ICON = 13;
    /** How round an icon is, for its size. */
    static final float BEND = 0.25F;

    /** The small white pictures, in the order they are on their sheet. */
    enum Mark {
        BACK, NEXT, SOUND, MUTED, PLUS, CROSS, CHECK, SEARCH, SEND, CALL, HANG_UP, MIC, MIC_OFF, PIN, ARROW, FLIP,
        TRASH, MOON, BELL, RELOAD, DEATH, HOUSE, SHARE, WRITE, CLOCK, PERSON, INCOMING, OUTGOING, LIST, FORWARD, LOCK, CAMERA,
        PEOPLE, SUN, CLOUD, DROP, THERMOMETER, UMBRELLA, CALENDAR, HALF,
        VIDEO, VIDEO_OFF, CHAT,
        TACK, MORE, LETTERS, CHECKLIST, CIRCLE, CHECKED, MINUS, PICTURES, APPS, UNDO, ERASE, HISTORY,
        PLAY, PAUSE, SKIP, REWIND, STAR, STAR_OUT, SHUFFLE, REPEAT, NOTE, ALBUMS, SPEAKER,
        FLASHLIGHT, BOLT, AIRPLANE, WIFI, BLUETOOTH, CELLULAR, AIRDROP, ROTATION, CALCULATOR, TIMER, STOPWATCH, ALARM, GLOBE, HEART, HEART_OUT, OPTIONS,
        CUT, GRID, UNLOCK, STOP, FOLDER, INFO, COPY, EMOJI, FLAME, WALK, TROPHY, STEPS, COMPASS, MAIL, PALETTE, EXPAND, CONTRACT, CLOUD_DOWN, SPARKLES,
        ADD_PERSON, SPEED, POWER, CROP, WAND, DUMBBELL, BELL_OFF, PHONE, IMAGE, GAME, TODAY, ROCKET, LAYERS, KEYPAD, RECORD, EYE, EYE_OFF, PENCIL,
        DOCUMENT, HOURGLASS, BED, REDO, DOWN, UP, DOWNLOAD, WAVEFORM, BATTERY, LOW_POWER, DARK_MODE, TEXT_SIZE, LINK, KEY, BOOK, CART, TV, BRUSH, FILM,
        PERSON_CIRCLE, SWAP_CAMERA, MAP, SPLIT, GEAR, SHIELD, FILTER, SORT, HIDE_LIST, JUMP, SWORD, PICKAXE, GIFT, NEWS, BRIEFCASE, SIRI, FLASH_OFF,
        STAND, CONTRAST_AA, QUOTE, BACK_10, FORWARD_10, PAW, FOOD, BALL, CAR, BULB, FLAG, PLANE, COMMENT, ASK, SIRI_RING, LOOK_UP,
        SWAP, CARD, CUBE, WARNING, MEDKIT, EAR, VOICEMAIL, APERTURE, FLASK, LEAF, LOCATE, NOTES, RECEIPT, FISH, BAG,
        PULSE, CHART, WALLET, EXIT, HAND, STOREFRONT, EGG, SCAN, RADIO, BOAT, PLAY_CIRCLE, BONFIRE, TOOLS, CHECKBOX, CASH,
        CHEST, HEARD, SLOW, PANO, PORTRAIT, DEPTH, SOS, RADAR, TRADE,
        LIVE, LIVE_OFF, LOOP, BOUNCE, EXPOSURE, STICKER,
        EIGHT, PAWN, FOUR, BINOCULARS
    }

    /** What the weather can be, on the same sheet after the marks. */
    enum Sky {
        SUN, MOON, CLOUD, CLOUD_SUN, CLOUD_MOON, RAIN, THUNDER, SNOW, SUNRISE, SUNSET
    }

    /** Something to press. */
    record Spot(float x, float y, float width, float height, Runnable action) {
        Spot moved(float right) {
            return new Spot(x + right, y, width, height, action);
        }

        boolean has(Vector2f at) {
            return at.x >= x && at.x < x + width && at.y >= y && at.y < y + height;
        }
    }

    final Paint paint;
    /** Where the mouse is, or null while playing. */
    final @Nullable Vector2f mouse;
    final List<Spot> spots = new ArrayList<>();
    /** What buttons in the bar at the top look like, which an app can have its own color for. */
    int accent = BLUE;
    private float top = Y, bottom = BOTTOM, left = X, right = RIGHT;
    /** The part of the glass that shows, and how round that is, for what's still on its way in or out. */
    private float first = Y, last = BOTTOM, corner = ROUND;
    /** Whether buttons are only pictures right now. */
    private boolean asleep;

    Canvas(Paint paint, @Nullable Vector2f mouse) {
        this.paint = paint;
        this.mouse = mouse;
    }

    static String say(String key, Object... with) {
        return Text.translatable("ophone." + key, with).getString();
    }

    // ---------------------------------------------------------------- pressing

    /** Later ones are on top of the earlier ones. */
    Spot spot(float x, float y, float width, float height, Runnable action) {
        float from = Math.max(y, top), to = Math.min(y + height, bottom);
        Spot spot = new Spot(x, from, width, to - from, action);
        if (!asleep) spots.add(spot);
        return spot;
    }

    boolean lit(Spot spot) {
        return !asleep && mouse != null && spot.has(mouse);
    }

    /** Draws something that can't be pressed yet or not anymore if it's asleep, so it doesn't light up either. */
    void asleep(boolean sleeps, Runnable what) {
        boolean was = asleep;
        asleep |= sleeps;
        what.run();
        asleep = was;
    }

    /** Nothing below can be pressed anymore. */
    void cover() {
        spots.clear();
    }

    // ---------------------------------------------------------------- drawing

    /** Cuts off everything outside of these heights, for lists. */
    void clip(float from, float to) {
        top = Math.max(first, from);
        bottom = Math.min(last, to);
    }

    void clip() {
        clip(first, last);
    }

    /** Only shows the glass between these heights, with round corners of its own, until {@link #whole}. */
    void window(float from, float to, float round) {
        first = from;
        last = to;
        corner = round;
        clip();
    }

    void whole() {
        window(Y, BOTTOM, ROUND);
    }

    /** Draws something that's still this far down, like a page on its way up from below. */
    void lower(float far, Runnable what) {
        Paint.Shift was = paint.shift();
        float from = first, to = last, round = corner;
        paint.shift(new Paint.Shift(was.x(), was.y() + far * was.size(), was.size()));
        window(from, to - far, round);
        what.run();
        window(from, to, round);
        paint.shift(was);
    }

    /** A bar with tabs doesn't get wider than this, and stays in the middle of a wide screen. */
    static final int TABS = 100;

    /** How many are next to each other of something that this many are of on a narrow phone. */
    static int columns(int narrow) {
        return Math.max(narrow, WIDTH * narrow / 96);
    }

    /** Draws something this much larger, and it's still cut off in the same places. */
    void larger(float x, float y, float by, Runnable what) {
        if (by == 1) {
            what.run();
            return;
        }
        Paint.Shift was = paint.shift();
        float[] sides = {top, bottom, left, right, first, last};
        paint.shift(was.larger(x, y, by));
        top = y + (top - y) / by;
        bottom = y + (bottom - y) / by;
        first = y + (first - y) / by;
        last = y + (last - y) / by;
        left = x + (left - x) / by;
        right = x + (right - x) / by;
        what.run();
        paint.shift(was);
        top = sides[0];
        bottom = sides[1];
        left = sides[2];
        right = sides[3];
        first = sides[4];
        last = sides[5];
    }

    /** The same for what's moved sideways. */
    void sides(float from, float to) {
        left = Math.max(X, from);
        right = Math.min(RIGHT, to);
    }

    /** Draws all of it only this strong, up to 1. Glass shows less of what's behind it then, too. */
    void faint(float strong, Runnable what) {
        float was = paint.strong();
        paint.strong(was * strong);
        what.run();
        paint.strong(was);
    }

    /** Draws something into a part of the glass and nowhere else, with one of its points at another place and this much larger. */
    void into(Bloom.Plate room, float pointX, float pointY, float x, float y, float by, Runnable what) {
        Paint.Shift was = paint.shift();
        float[] sides = {top, bottom, left, right, first, last};
        paint.shift(was.moved(x - pointX, y - pointY).larger(pointX, pointY, by));
        top = pointY + (Math.max(top, room.y()) - y) / by;
        bottom = pointY + (Math.min(bottom, room.y() + room.high()) - y) / by;
        first = pointY + (first - y) / by;
        last = pointY + (last - y) / by;
        left = pointX + (Math.max(left, room.x()) - x) / by;
        right = pointX + (Math.min(right, room.x() + room.wide()) - x) / by;
        what.run();
        paint.shift(was);
        top = sides[0];
        bottom = sides[1];
        left = sides[2];
        right = sides[3];
        first = sides[4];
        last = sides[5];
    }

    /** For something that's drawn this far to the side, so it still ends where the glass does. */
    void aside(float far) {
        left = X - far;
        right = RIGHT - far;
    }

    /** For something that's drawn smaller or somewhere else: which part of it is still on the glass. */
    void between(float from, float to) {
        left = Math.max(X, from);
        right = Math.min(RIGHT, to);
    }

    /** For something that isn't on any glass, and can be wider than that. */
    void loose() {
        left = -1000;
        right = 1000;
    }

    private Paint.Room room() {
        return new Paint.Room(left, top, right, bottom);
    }

    private static float[] all(float radius) {
        return new float[]{radius, radius, radius, radius};
    }

    /** What touches a corner of the glass is as round as the glass. */
    private void shape(float x, float y, float width, float height, float radius, Paint.Tint tint, float @Nullable [] rows, Paint.@Nullable Picture picture) {
        if (x >= this.right || x + width <= this.left || y >= bottom || y + height <= top) return;
        if (bare && hidden(x, y, width, height, tint)) return;
        boolean left = x <= X + 0.01F, right = x + width >= RIGHT - 0.01F, above = y <= first + 0.01F, below = y + height >= last - 0.01F;
        if (!(left || right) || !(above || below)) {
            paint.box(x, y, width, height, all(radius), room(), tint, rows, picture);
            return;
        }
        // All of the glass, and the shape is the part of it that's needed. A corner is larger than many things that are in it.
        float from = above ? first : y, to = below ? last : y + height, high = Math.max(to - from, 2 * corner), near = corner == ROUND ? NEAR : corner;
        float start = above ? from : to - high, end = above ? from + high : to, x1 = left ? X : x, x2 = right ? RIGHT : x + width;
        float[] radii = {left && above ? near : radius, right && above ? corner : radius, right && below ? corner : radius, left && below ? near : radius};
        if (above && !below && height < 2 * corner) radii[2] = radii[3] = 0;
        if (below && !above && height < 2 * corner) radii[0] = radii[1] = 0;
        paint.box(x1, start, x2 - x1, end - start, radii, new Paint.Room(this.left, Math.max(top, from), this.right, Math.min(bottom, to)), tint, rows, picture);
    }

    /** Whether it's on a piece of glass that's left out. Something solid that's larger than the glass was drawn over it later, so that's gone then. */
    private boolean hidden(float x, float y, float width, float height, Paint.@Nullable Tint tint) {
        if (panes.isEmpty()) return false;
        Paint.Shift by = paint.shift();
        float x1 = by.x() + x * by.size(), y1 = by.y() + y * by.size(), x2 = x1 + width * by.size(), y2 = y1 + height * by.size();
        for (int i = panes.size() - 1; i >= 0; i--) {
            float[] pane = panes.get(i);
            if (x1 >= pane[0] - 1 && y1 >= pane[1] - 1 && x2 <= pane[2] + 1 && y2 <= pane[3] + 1) return true;
            if (tint != null && x1 <= pane[0] && y1 <= pane[1] && x2 >= pane[2] && y2 >= pane[3] && tint.at(x + width / 2, y + height / 2) >>> 24 > 250) panes.remove(i);
        }
        return false;
    }

    void rect(float x, float y, float width, float height, int color) {
        shape(x, y, width, height, 0, (px, py) -> color, null, null);
    }

    /** Something that goes on beyond the glass, which keeps its own corners there. */
    void beyond(float x, float y, float width, float height, float radius, int color) {
        if (x >= right || x + width <= left || y >= bottom || y + height <= top || bare && hidden(x, y, width, height, null)) return;
        paint.box(x, y, width, height, all(radius), room(), (px, py) -> color, null, null);
    }

    void box(float x, float y, float width, float height, float radius, int color) {
        shape(x, y, width, height, radius, (px, py) -> color, null, null);
    }

    /** Anywhere on the phone and not only on its glass, in one color, or from one at its top to another one at its bottom. */
    void free(float x, float y, float width, float height, float radius, int above, int below) {
        paint.box(x, y, width, height, all(Math.max(0, radius)), Paint.Room.ALL, above == below ? (px, py) -> above : (px, py) -> mix(above, below, Math.clamp((py - y) / height, 0, 1)), null, null);
    }

    void free(float x, float y, float width, float height, float radius, int color) {
        free(x, y, width, height, radius, color, color);
    }

    /** From one color at the top to the last one at the bottom. */
    void fade(float x, float y, float width, float height, float radius, int... colors) {
        float[] rows = new float[Math.max(0, colors.length - 2)];
        for (int i = 0; i < rows.length; i++) rows[i] = y + height * (i + 1) / (colors.length - 1);
        shape(x, y, width, height, radius, (px, py) -> {
            float part = Math.clamp((py - y) / height, 0, 1) * (colors.length - 1);
            int from = Math.min((int) part, colors.length - 2);
            return mix(colors[from], colors[from + 1], part - from);
        }, rows, null);
    }

    /** From one color on the left to another one on the right. */
    void across(float x, float y, float width, float height, float radius, int from, int to) {
        shape(x, y, width, height, radius, (px, py) -> mix(from, to, Math.clamp((px - x) / width, 0, 1)), null, null);
    }

    void line(float x1, float y1, float x2, float y2, float wide, int color) {
        if (bare && hidden(Math.min(x1, x2), Math.min(y1, y2), Math.abs(x2 - x1), Math.abs(y2 - y1), null)) return;
        paint.line(x1, y1, x2, y2, wide, room(), color);
    }

    /** A line through many places, x and y after each other. */
    void path(float[] at, float wide, boolean closed, int color) {
        if (!veiled(at)) paint.path(at, wide, closed, true, room(), color);
    }

    /** Any shape in one color, also one with dents. @param fill which places make triangles, see {@link Form#fill} */
    void mesh(float[] at, int[] fill, int color) {
        if (!veiled(at)) paint.mesh(at, fill, room(), color);
    }

    private boolean veiled(float[] at) {
        if (!bare) return false;
        float x1 = Float.MAX_VALUE, y1 = Float.MAX_VALUE, x2 = -Float.MAX_VALUE, y2 = -Float.MAX_VALUE;
        for (int i = 0; i + 1 < at.length; i += 2) {
            x1 = Math.min(x1, at[i]);
            x2 = Math.max(x2, at[i]);
            y1 = Math.min(y1, at[i + 1]);
            y2 = Math.max(y2, at[i + 1]);
        }
        return hidden(x1, y1, x2 - x1, y2 - y1, null);
    }

    /** The same with another color at its top than at its bottom. */
    void shape(float[] xs, float[] ys, int above, int below) {
        float first = Float.MAX_VALUE, last = -Float.MAX_VALUE;
        for (float y : ys) {
            first = Math.min(first, y);
            last = Math.max(last, y);
        }
        float from = first, high = Math.max(0.01F, last - first);
        paint.shape(xs, ys, 100, room(), (x, y) -> mix(above, below, Math.clamp((y - from) / high, 0, 1)));
    }

    /** Any shape without dents, in the direction of a clock's hands. */
    void shape(float[] xs, float[] ys, int color) {
        paint.shape(xs, ys, 100, room(), color);
    }

    /** One of the phone's own pictures, all of it. */
    void art(String name, float x, float y, float width, float height, float radius, int color) {
        art(name, x, y, width, height, radius, 0, 0, 1, 1, color);
    }

    /** Any piece of a picture, as it is. */
    void piece(GpuTextureView view, float x, float y, float width, float height, float u1, float v1, float u2, float v2) {
        shape(x, y, width, height, 0, (px, py) -> WHITE, null, Paint.Picture.on(view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR), x, y, width, height, u1, v1, u2, v2));
    }

    private void art(String name, float x, float y, float width, float height, float radius, float u1, float v1, float u2, float v2, int color) {
        shape(x, y, width, height, radius, (px, py) -> color, null, Paint.Picture.on(Art.view(name), Art.smooth(), x, y, width, height, u1, v1, u2, v2));
    }

    /** One that isn't in the mod, all of it, with smaller sizes of its own. */
    void art(GpuTextureView picture, float x, float y, float size, float radius) {
        shape(x, y, size, size, radius, (px, py) -> WHITE, null, Paint.Picture.on(picture, Art.smooth(), x, y, size, size, 0, 0, 1, 1));
    }

    /** Soft light around a place. */
    void glow(float middleX, float middleY, float radius, int color) {
        art(Art.GLOW, middleX - radius, middleY - radius, radius * 2, radius * 2, 0, color);
    }

    /** One of the phone's own pictures in a circle, turned around its middle by this many whole turns. */
    void turned(String name, float middleX, float middleY, float radius, float turn) {
        float cos = (float) Math.cos(Math.PI * 2 * turn) / (2 * radius), sin = (float) Math.sin(Math.PI * 2 * turn) / (2 * radius);
        shape(middleX - radius, middleY - radius, radius * 2, radius * 2, radius, (px, py) -> WHITE, null,
            new Paint.Picture(Art.view(name), Art.smooth(), 0.5F - middleX * cos - middleY * sin, cos, sin, 0.5F + middleX * sin - middleY * cos, -sin, cos));
    }

    /** Like a door in an old wall: its top is half a circle, and its bottom is straight. */
    void arch(float x, float y, float width, float height, int above, int below) {
        paint.box(x, y, width, height, new float[]{width / 2, width / 2, 0, 0}, room(), (px, py) -> mix(above, below, Math.clamp((py - y) / height, 0, 1)), null, null);
    }

    /** A long, soft cloud of light that can only be seen inside of a ball. */
    void cloud(float ballX, float ballY, float ball, float middleX, float middleY, float wide, float high, float turn, int color) {
        float cos = (float) Math.cos(turn) / 2, sin = (float) Math.sin(turn) / 2;
        float ux = cos / wide, uy = sin / wide, vx = -sin / high, vy = cos / high;
        shape(ballX - ball, ballY - ball, ball * 2, ball * 2, ball, (px, py) -> color, null,
            new Paint.Picture(Art.view(Art.GLOW), Art.smooth(), 0.5F - middleX * ux - middleY * uy, ux, uy, 0.5F - middleX * vx - middleY * vy, vx, vy));
    }

    /** The middle of one of the phone's own pictures, as much of it as fills the place. */
    void picture(String name, float x, float y, float width, float height, float radius) {
        float u = Math.min(1, width / height) / 2, v = Math.min(1, height / width) / 2;
        art(name, x, y, width, height, radius, 0.5F - u, 0.5F - v, 0.5F + u, 0.5F + v, WHITE);
    }

    /** Part of a picture with round corners, by where it starts and ends in it from 0 to 1. */
    void image(GpuTextureView picture, FilterMode filter, float x, float y, float width, float height, float radius, float u1, float v1, float u2, float v2) {
        image(picture, filter, x, y, width, height, radius, u1, v1, u2, v2, WHITE);
    }

    /** All of a picture with another color at every place, like light that runs over it. */
    void lit(GpuTextureView picture, float x, float y, float width, float height, Paint.Tint tint) {
        paint.image(picture, x, y, width, height, 14, 18, room(), tint);
    }

    void image(GpuTextureView picture, FilterMode filter, float x, float y, float width, float height, float radius, float u1, float v1, float u2, float v2, int color) {
        shape(x, y, width, height, radius, (px, py) -> color, null, Paint.Picture.on(picture, RenderSystem.getSamplerCache().get(filter), x, y, width, height, u1, v1, u2, v2));
    }

    /** One that fills the glass of a phone on its left side, so its top is on the right. */
    void wide(GpuTextureView picture) {
        wide(picture, false);
    }

    /** @param up whether its first line is the lowest one */
    void wide(GpuTextureView picture, boolean up) {
        if (up) {
            shape(X, Y, WIDTH, HEIGHT, 0, (px, py) -> WHITE, null, new Paint.Picture(picture, RenderSystem.getSamplerCache().get(FilterMode.LINEAR), -(float) Y / HEIGHT, 0, 1F / HEIGHT, 1 - (float) RIGHT / WIDTH, 1F / WIDTH, 0));
            return;
        }
        shape(X, Y, WIDTH, HEIGHT, 0, (px, py) -> WHITE, null, new Paint.Picture(picture, RenderSystem.getSamplerCache().get(FilterMode.LINEAR), -(float) Y / HEIGHT, 0, 1F / HEIGHT, (float) RIGHT / WIDTH, -1F / WIDTH, 0));
    }

    /** One of many next to each other that make one picture, without a seam between them. The box around all of them has round corners. */
    void tile(GpuTextureView picture, GpuSampler sampler, int color, float x, float y, float width, float height, float radius, float fromX, float fromY, float toX, float toY, float u1, float v1, float u2, float v2) {
        tile(Paint.Picture.on(picture, sampler, fromX, fromY, toX - fromX, toY - fromY, u1, v1, u2, v2), color, x, y, width, height, radius, fromX, fromY, toX, toY);
    }

    /** The same for one whose pixels all stay as sharp as the screen, however large they are. */
    void crisp(GpuTextureView picture, int color, float x, float y, float width, float height, float radius, float fromX, float fromY, float toX, float toY, float u1, float v1, float u2, float v2) {
        tile(Paint.Picture.on(picture, Art.smooth(), fromX, fromY, toX - fromX, toY - fromY, u1, v1, u2, v2).crisp(), color, x, y, width, height, radius, fromX, fromY, toX, toY);
    }

    private void tile(Paint.Picture picture, int color, float x, float y, float width, float height, float radius, float fromX, float fromY, float toX, float toY) {
        float up = top, down = bottom, from = left, to = right;
        top = Math.max(top, fromY);
        bottom = Math.min(bottom, toY);
        left = Math.max(left, fromX);
        right = Math.min(right, toX);
        if (top < bottom && left < right) shape(x, y, width, height, radius, (px, py) -> color, null, picture);
        top = up;
        bottom = down;
        left = from;
        right = to;
    }

    /** A plain piece of a larger shape, as large as that is where it goes over its edge. */
    void part(float x, float y, float width, float height, float radius, float fromX, float fromY, float toX, float toY, int color) {
        float up = top, down = bottom, from = left, to = right;
        top = Math.max(top, fromY);
        bottom = Math.min(bottom, toY);
        left = Math.max(left, fromX);
        right = Math.min(right, toX);
        if (top < bottom && left < right) shape(x, y, width, height, radius, (px, py) -> color, null, null);
        top = up;
        bottom = down;
        left = from;
        right = to;
    }

    /** The look the player has chosen, and the softened wallpaper for clear icons. The phone sets both before it draws. */
    static Look look = new Look();
    static @Nullable GpuTextureView wall;

    /** As it is in lists. Made of glass, which catches the light at its edge. */
    void icon(App app, float x, float y, float size) {
        dressed(app, look.icons == Look.Icons.DARK ? Look.Icons.DARK : Look.Icons.DEFAULT, 0, x, y, size);
    }

    /** One that's only partly there. The calendar and the clock have more on theirs, which shows once it's all there. */
    void icon(App app, float x, float y, float size, float much) {
        if (much > 0.98F) icon(app, x, y, size);
        else if (much > 0.02F) art(look.icons == Look.Icons.DARK ? app.id + "_dark" : app.id, x, y, size, size, size * BEND, Math.round(255 * much) << 24 | 0xFFFFFF);
    }

    /** As it is on the home screen. */
    void home(App app, float x, float y, float size) {
        dressed(app, look.icons, look.tint, x, y, size);
    }

    void dressed(App app, Look.Icons how, int tint, float x, float y, float size) {
        float round = size * BEND;
        int color = WHITE;
        switch (how) {
            case DEFAULT -> art(app.id, x, y, size, size, round, WHITE);
            case DARK -> art(app.id + "_dark", x, y, size, size, round, WHITE);
            case CLEAR -> {
                frost(wall, x, y, size, size, round, WHITE);
                fade(x, y, size, size, round, dark ? 0x59202026 : 0x4DFFFFFF, dark ? 0x66101014 : 0x33FFFFFF);
                art(app.id + "_mono", x, y, size, size, round, 0xF2FFFFFF);
            }
            case TINTED -> {
                color = mix(tint, WHITE, 0.25F);
                frost(wall, x, y, size, size, round, WHITE);
                fade(x, y, size, size, round, 0xD9000000 | mix(0xFF26262C, tint, 0.12F) & 0xFFFFFF, 0xE6000000 | mix(0xFF0C0C10, tint, 0.16F) & 0xFFFFFF);
                art(app.id + "_mono", x, y, size, size, round, color);
            }
        }
        if (app == App.CALENDAR) today(how, color, x, y, size);
        if (app == App.CLOCK) hands(how, color, x, y, size);
        rim(x, y, size, size, round, how == Look.Icons.CLEAR ? 1 : 0.75F);
    }

    /** The day on the calendar's icon. */
    private void today(Look.Icons how, int color, float x, float y, float size) {
        LocalDate now = LocalDate.now();
        boolean plain = how == Look.Icons.CLEAR || how == Look.Icons.TINTED;
        float small = size * 0.0205F, large = size * 0.0625F;
        // Some languages end a short day with a dot.
        if (size > 6) close(now.format(DateTimeFormatter.ofPattern("EEE")).replace(".", ""), x + size / 2, y + size * 0.149F, small, size * 0.011F, plain ? color : 0xFFFF3F43);
        centered(Letters.REGULAR.of(String.valueOf(now.getDayOfMonth())), x + size / 2, y + size * 0.389F, large, plain ? color : how == Look.Icons.DARK ? WHITE : 0xFF101010);
    }

    /** A short word in the middle whose letters are this much closer together, where they can be on their own. The one after a T goes under its roof. */
    private void close(String word, float middle, float y, float size, float by, int color) {
        if (word.isEmpty() || word.chars().anyMatch(one -> one > 0x24F)) {
            boldCentered(word, middle, y, size, color);
            return;
        }
        float at = by * (word.length() - 1) + (word.charAt(0) == 'T' ? by * 2 : 0);
        for (int i = 0; i < word.length(); i++) at -= Letters.width(Letters.SEMIBOLD.of(word.substring(i, i + 1))) * size;
        at = middle + at / 2;
        for (int i = 0; i < word.length(); i++) {
            String one = word.substring(i, i + 1);
            bold(one, at, y, size, color);
            at += Letters.width(Letters.SEMIBOLD.of(one)) * size - (one.equals("T") ? by * 3 : by);
        }
    }

    /** What time it is on the clock's icon. */
    private void hands(Look.Icons how, int color, float x, float y, float size) {
        java.time.LocalTime now = java.time.LocalTime.now();
        float middleX = x + size / 2, middleY = y + size / 2, seconds = now.getSecond() + now.getNano() / 1e9F, minutes = now.getMinute() + seconds / 60, hours = now.getHour() % 12 + minutes / 60;
        boolean plain = how == Look.Icons.CLEAR || how == Look.Icons.TINTED;
        int dark = how == Look.Icons.DEFAULT ? 0xFF141414 : how == Look.Icons.DARK ? WHITE : color, thin = plain ? color : 0xFFFF9F0A;
        // They start thin, and get wide a little away from the middle.
        for (float[] one : new float[][]{{hours / 12, 0.236F}, {minutes / 60, 0.372F}}) {
            hand(middleX, middleY, one[0], 0, size * 0.09F, size * 0.016F, dark);
            hand(middleX, middleY, one[0], size * 0.082F, size * one[1], size * 0.042F, dark);
        }
        disc(middleX, middleY, size * 0.031F, dark);
        if (size <= 6) return;
        hand(middleX, middleY, seconds / 60, size * -0.058F, size * 0.383F, size * 0.0185F, thin);
        disc(middleX, middleY, size * 0.0195F, thin);
        if (!plain) disc(middleX, middleY, size * 0.0095F, how == Look.Icons.DARK ? 0xFF1C1C1E : 0xFFF4F4F4);
    }

    void hand(float middleX, float middleY, float turn, float length, float wide, int color) {
        hand(middleX, middleY, turn, 0, length, wide, color);
    }

    /** One that starts and ends this far from the middle. */
    private void hand(float middleX, float middleY, float turn, float from, float to, float wide, int color) {
        float sin = (float) Math.sin(Math.PI * 2 * turn), cos = (float) Math.cos(Math.PI * 2 * turn);
        line(middleX + sin * from, middleY - cos * from, middleX + sin * to, middleY - cos * to, wide, color);
    }

    void rim(float x, float y, float width, float height, float radius, float strong) {
        if (bare && hidden(x, y, width, height, null)) return;
        paint.rim(x, y, width, height, all(radius), 0.45F, strong, room());
    }

    /** A line around something that's equally strong everywhere. */
    void band(float x, float y, float width, float height, float radius, float wide, int color) {
        if (bare && hidden(x, y, width, height, null)) return;
        paint.band(x, y, width, height, all(radius), wide, room(), color);
    }

    /** See-through glass, for what's on top of a wallpaper. What's behind it is soft. */
    void glass(float x, float y, float width, float height, float radius, int color) {
        glassy = true;
        if (bare) {
            Paint.Shift by = paint.shift();
            float x1 = by.x() + x * by.size(), y1 = by.y() + y * by.size();
            panes.add(new float[]{x1, y1, x1 + width * by.size(), y1 + height * by.size()});
            return;
        }
        boolean page = along != null, white = page && !dark;
        // On something white, only its shade and its edge tell where glass is.
        if (white) for (int i = 3; i > 0; i--) box(x - i * 0.5F, y - i * 0.5F + 0.35F, width + i, height + i, radius + i * 0.5F, 0x05000000);
        if (color >>> 24 < 250) frost(behind, x, y, width, height, radius, WHITE, along);
        box(x, y, width, height, radius, color);
        if (white) paint.rim(x, y, width, height, all(radius), 0.3F, 0.34F, room(), 0x3A3A48);
        rim(x, y, width, height, radius, page ? 0.8F : 0.7F);
    }

    /** What's at the top of a page, soft and without an edge, so the clock can be read on anything. @param high where all of it is as sharp again as it was */
    void haze(float high) {
        glassy = true;
        if (bare || behind == null) return;
        Paint.Shift by = paint.shift();
        if (along != null) by = new Paint.Shift((by.x() - along.x()) / along.size(), (by.y() - along.y()) / along.size(), by.size() / along.size());
        float sharp = Y + high, soft = Y + high * 0.55F;
        shape(X, Y, WIDTH, high, 0, (px, py) -> Math.round(255 * Math.clamp((sharp - py) / (sharp - soft), 0, 1)) << 24 | 0xFFFFFF, new float[]{soft, (soft + sharp) / 2},
            new Paint.Picture(behind, RenderSystem.getSamplerCache().get(FilterMode.LINEAR), (by.x() - X) / WIDTH, by.size() / WIDTH, 0, 1 - (by.y() - Y) / HEIGHT, 0, -by.size() / HEIGHT));
    }

    /** Part of a picture that's as large as the glass and stays where it is while things move over it. */
    void frost(@Nullable GpuTextureView view, float x, float y, float width, float height, float radius, int color) {
        frost(view, x, y, width, height, radius, color, null);
    }

    /** @param on where the page is that the picture is of, or null if it doesn't move */
    private void frost(@Nullable GpuTextureView view, float x, float y, float width, float height, float radius, int color, Paint.@Nullable Shift on) {
        if (view == null) return;
        Paint.Shift by = paint.shift();
        if (on != null) by = new Paint.Shift((by.x() - on.x()) / on.size(), (by.y() - on.y()) / on.size(), by.size() / on.size());
        shape(x, y, width, height, radius, (px, py) -> color, null, new Paint.Picture(view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR),
            (by.x() - X) / WIDTH, by.size() / WIDTH, 0, 1 - (by.y() - Y) / HEIGHT, 0, -by.size() / HEIGHT));
    }

    /** A picture the graphics chip has drawn, all of it. */
    void still(GpuTextureView view, float x, float y, float width, float height, float radius, int color) {
        still(view, x, y, width, height, height, radius, color);
    }

    /** @param shown how much of its height, from the top */
    void still(GpuTextureView view, float x, float y, float width, float height, float shown, float radius, int color) {
        shape(x, y, width, shown, radius, (px, py) -> color, null, Paint.Picture.on(view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR), x, y, width, height, 0, 1, 1, 0));
    }

    /**
     * Letters made of glass, on a wallpaper: they take the color of what's behind them, only lighter, and the light catches their upper edges.
     *
     * @param edge how far the edges stick out
     */
    void clear(OrderedText text, float x, float y, float size, int color, float edge) {
        if (y + 10 * size <= top || y >= bottom || bare && hidden(x, y, Letters.width(text) * size, 7 * size, null)) return;
        int strong = color >>> 24;
        // Only as much shade as it takes to read them on something bright.
        paint.text(text, x, y + edge * 2.2F, size, Math.round(strong * 0.2F) << 24, room());
        paint.text(text, x - edge * 0.6F, y - edge, size, Math.round(strong * 0.85F) << 24 | color & 0xFFFFFF, room());
        paint.text(text, x, y, size, color, room(), true, shine);
        // Small ones need more light of their own.
        if (size < 1) paint.text(text, x, y, size, Math.round(strong * 0.42F) << 24 | color & 0xFFFFFF, room());
    }

    /**
     * One digit of the clock on the lock screen, as far as it's on the glass.
     *
     * @param on where the wallpaper is behind it, x, y, how wide and how high, or null if nobody knows what that looks like when it's soft
     */
    void digit(GpuTextureView picture, boolean rough, float x, float y, float width, float height, int color, boolean solid, float @Nullable [] on) {
        float x1 = Math.max(x, left), y1 = Math.max(y, top), x2 = Math.min(x + width, right), y2 = Math.min(y + height, bottom);
        if (x1 >= x2 || y1 >= y2 || bare && hidden(x, y, width, height, null)) return;
        boolean known = on != null && wall != null;
        float[] from = known ? new float[]{(x - on[0]) / on[2], 1 - (y - on[1]) / on[3], width / on[2], -height / on[3]} : new float[4];
        paint.digit(picture, rough, Paint.Side.front(x1, y1, x2 - x1, y2 - y1), (x1 - x) / width, (y1 - y) / height, (x2 - x) / width, (y2 - y) / height, color, solid, known ? wall : null, from);
    }

    void clearCentered(OrderedText text, float middle, float y, float size, int color, float edge) {
        clear(text, middle - Letters.width(text) * size / 2, y, size, color, edge);
    }

    void mark(Mark mark, float x, float y, float size, int color) {
        mark(mark.ordinal(), x, y, size, color);
    }

    /** One that's turned to the side, so it's not as wide as it's high. */
    void mark(Mark mark, float x, float y, float wide, float high, int color) {
        mark(mark.ordinal(), x, y, wide, high, color);
    }

    /** An emoji on its own, around a middle. */
    void emoji(Emoji.One one, float middleX, float middleY, float size) {
        paint.emoji(one.letter(), middleX, middleY, size, 255, room());
    }

    /** Any item, like in the inventory. */
    void item(ItemStack stack, float x, float y, float size) {
        item(stack, x, y, size, 255);
    }

    /** @param strong up to 255 */
    void item(ItemStack stack, float x, float y, float size, int strong) {
        if (y + size <= top || y >= bottom) return;
        GpuTextureView view = Wares.of(stack, size * paint.scale());
        if (view != null) paint.cut(view, x, y, size, strong, room());
    }

    /** Something the graphics chip has drawn on nothing. */
    void cut(GpuTextureView picture, float x, float y, float size) {
        if (y + size > top && y < bottom) paint.cut(picture, x, y, size, 255, room());
    }

    void sky(Sky sky, float x, float y, float size) {
        sky(sky, x, y, size, WHITE);
    }

    void sky(Sky sky, float x, float y, float size, int color) {
        mark(Mark.values().length + sky.ordinal(), x, y, size, color);
    }

    /** From 0, which is full, to 7. After that it gets smaller, and what's left of it is on the left. */
    void moon(float x, float y, float radius, int phase) {
        art(Art.GLOW, x - radius * 1.8F, y - radius * 1.8F, radius * 3.6F, radius * 3.6F, 0, Math.abs(4 - phase) * 9 << 24 | 0xDDE4FF);
        art(Art.MOON, x - radius, y - radius, radius * 2, radius * 2, radius, WHITE);
        if (phase == 0) return;
        int count = 36;
        float[] lefts = new float[count + 1], rights = new float[count + 1], ys = new float[count + 1];
        // Where the light ends, from one side to the other.
        float edge = phase == 4 ? 1 : (float) Math.cos(Math.PI * phase / 4) * (phase < 4 ? 1 : -1);
        for (int i = 0; i <= count; i++) {
            float up = -(float) Math.cos(Math.PI * i / count), wide = (float) Math.sqrt(Math.max(0, 1 - up * up)) * radius * 1.01F;
            ys[i] = y + up * radius * 1.01F;
            if (phase == 4) {
                lefts[i] = x - wide;
                rights[i] = x + wide;
            } else if (phase < 4) {
                lefts[i] = x + wide * edge;
                rights[i] = x + wide;
            } else {
                lefts[i] = x - wide;
                rights[i] = x + wide * edge;
            }
        }
        paint.rows(lefts, rights, ys, room(), 0xE6121A30);
    }

    /** All of them are on one sheet, with some room around each. */
    private void mark(int at, float x, float y, float size, int color) {
        mark(at, x, y, size, size, color);
    }

    private void mark(int at, float x, float y, float wide, float high, int color) {
        int across = 8, down = (Mark.values().length + Sky.values().length + across - 1) / across;
        float u = (float) (at % across) / across, v = (float) (at / across) / down;
        // As large as they'd be without the room.
        float side = wide * 0.1F, grow = high * 0.1F;
        art(Art.MARKS, x - side, y - grow, wide + 2 * side, high + 2 * grow, 0, u, v, u + 1F / across, v + 1F / down, color);
    }

    /** Somebody's face from their skin, in a circle. Players who aren't here have none. */
    void face(@Nullable Identifier skin, float x, float y, float size) {
        if (skin == null) {
            fade(x, y, size, size, size / 2, 0xFFA5ABB9, 0xFF858994);
            mark(Mark.PERSON, x + size * 0.14F, y + size * 0.16F, size * 0.72F, WHITE);
            return;
        }
        var texture = MinecraftClient.getInstance().getTextureManager().getTexture(skin).getGlTextureView();
        // The second one is the hat.
        for (int u : new int[]{8, 40}) image(texture, FilterMode.NEAREST, x, y, size, size, size / 2, u / 64F, 8 / 64F, (u + 8) / 64F, 16 / 64F);
    }

    void face(@Nullable PlayerListEntry player, float x, float y, float size) {
        face(player == null ? null : player.getSkinTextures().body().texturePath(), x, y, size);
    }

    // ---------------------------------------------------------------- text

    float width(String text) {
        return Letters.REGULAR.width(text);
    }

    float boldWidth(String text) {
        return Letters.SEMIBOLD.width(text);
    }

    void text(OrderedText text, float x, float y, float size, int color) {
        if (y + 10 * size <= top || y >= bottom || bare && !panes.isEmpty() && hidden(x, y, Letters.width(text) * size, 7 * size, null)) return;
        paint.text(text, x, y, size, color, room());
    }

    void text(String text, float x, float y, float size, int color) {
        text(Letters.REGULAR.of(text), x, y, size, color);
    }

    /** See {@link Paint#firm}. */
    void firm(OrderedText text, float x, float y, float size, int color) {
        if (y + 10 * size <= top || y >= bottom || bare && !panes.isEmpty() && hidden(x, y, Letters.width(text) * size, 7 * size, null)) return;
        paint.firm(text, x, y, size, color, room());
    }

    void firm(String text, float x, float y, float size, int color) {
        firm(Letters.REGULAR.of(text), x, y, size, color);
    }

    void firmCentered(String text, float middle, float y, float size, int color) {
        firmCentered(Letters.REGULAR.of(text), middle, y, size, color);
    }

    void firmBold(String text, float x, float y, float size, int color) {
        firm(Letters.SEMIBOLD.of(text), x, y, size, color);
    }

    void firmCentered(OrderedText text, float middle, float y, float size, int color) {
        firm(text, middle - drawn(text, size) / 2, y, size, color);
    }

    /** How wide it comes out. Small letters keep to whole pixels, so they need a little more room than when they're measured. */
    private float drawn(OrderedText text, float size) {
        return Letters.width(Letters.sized(text, size * paint.scale())) * size;
    }

    void centered(OrderedText text, float middle, float y, float size, int color) {
        text(text, middle - drawn(text, size) / 2, y, size, color);
    }

    void centered(String text, float middle, float y, float size, int color) {
        centered(Letters.REGULAR.of(text), middle, y, size, color);
    }

    /** Names and titles. */
    void bold(String text, float x, float y, float size, int color) {
        text(Letters.SEMIBOLD.of(text), x, y, size, color);
    }

    void boldCentered(String text, float middle, float y, float size, int color) {
        centered(Letters.SEMIBOLD.of(text), middle, y, size, color);
    }

    void right(String text, float right, float y, float size, int color) {
        right(Letters.REGULAR.of(text), right, y, size, color);
    }

    private void right(OrderedText text, float right, float y, float size, int color) {
        text(text, right - drawn(text, size), y, size, color);
    }

    void boldRight(String text, float right, float y, float size, int color) {
        right(Letters.SEMIBOLD.of(text), right, y, size, color);
    }

    private static final String CLOCK = DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, Locale.getDefault()).contains("a") ? "h:mm" : "H:mm";
    /** Whether the clock starts again at noon. */
    static final boolean HALVES = CLOCK.startsWith("h");
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern(CLOCK), HOUR = DateTimeFormatter.ofPattern(HALVES ? "h:mm a" : "H:mm"),
        DAY = DateTimeFormatter.ofPattern("EEEE, MMMM d"), DATE = DateTimeFormatter.ofPattern("M/d/yy");

    /** The time if it was today, or else the day. */
    static String when(long time) {
        LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault());
        LocalDate today = LocalDate.now();
        if (at.toLocalDate().equals(today)) return HOUR.format(at);
        return at.toLocalDate().equals(today.minusDays(1)) ? say("yesterday") : DATE.format(at);
    }

    /** As much of it as there's room for. */
    static String fit(Letters letters, String text, float size, float room, String end) {
        return letters.width(text) * size <= room ? text : letters.cut(text, room / size - letters.width(end)).stripTrailing() + end;
    }

    String fit(String text, float size, float room, String end) {
        return fit(Letters.REGULAR, text, size, room, end);
    }

    String fit(String text, float size, float room) {
        return fit(text, size, room, "...");
    }

    /** A name that gets a little smaller before anything of it is left out. */
    void tight(String text, float x, float y, float size, float room, int color) {
        float small = Within.of(room / Math.max(1, boldWidth(text)), size * 0.78F, size);
        bold(boldFit(text, small, room + 0.1F), x, y + (size - small) * 4, small, color);
    }

    String boldFit(String text, float size, float room) {
        return fit(Letters.SEMIBOLD, text, size, room, "...");
    }

    static String plain(OrderedText text) {
        StringBuilder plain = new StringBuilder();
        text.accept((at, style, letter) -> {
            plain.appendCodePoint(letter);
            return true;
        });
        return plain.toString();
    }

    /** On a picture, where only a soft shadow makes words readable everywhere. */
    void label(String text, float middle, float y, float size) {
        centered(text, middle, y + 0.35F, size, 0x50000000);
        centered(text, middle, y, size, WHITE);
    }

    List<OrderedText> wrap(String text, float size, float room) {
        return Letters.REGULAR.wrap(text, room / size);
    }

    /** Centered, and as narrow as it gets without another line, so there's never a single word left over. Returns where it ends. */
    float lines(String text, float y, float size, int color) {
        float most = (WIDTH - 8) / size;
        int lines = Letters.SEMIBOLD.wrap(text, most).size();
        while (lines > 1 && most > 20 && Letters.SEMIBOLD.wrap(text, most - 1).size() == lines) most--;
        for (OrderedText line : Letters.SEMIBOLD.wrap(text, most)) {
            centered(line, MIDDLE, y, size, color);
            y += 11 * size;
        }
        return y;
    }

    // ---------------------------------------------------------------- pieces

    /** What the page is made of, which its title is on too. */
    int ground = BACK;

    void back() {
        back(BACK);
    }

    /** For pages with cards. */
    void grouped() {
        back(GROUND);
    }

    void back(int color) {
        ground = color;
        rect(X, Y, WIDTH, HEIGHT, color);
    }

    /** The large title at the top of an app, drawn after the list below it. */
    void large(String text) {
        rect(X, TOP, WIDTH, LARGE - TOP, ground);
        float size = 0.8F;
        bold(text, X + 4, TOP + 4, size, INK);
    }

    /** The small one, with the way back on its left. */
    void title(String text, Runnable back) {
        rect(X, TOP, WIDTH, LIST - TOP, ground);
        float size = 0.52F;
        boldCentered(boldFit(text, size, WIDTH - 27), MIDDLE, TOP + 3.5F, size, INK);
        titleButton(Mark.BACK, false, back);
    }

    /** A small picture to press in the bar at the top, on the left or the right. */
    void titleButton(Mark mark, boolean right, Runnable action) {
        glassMark(mark, right ? RIGHT - 8 : X + 8, TOP + 5.6F, 9.4F, action);
    }

    /** A round button of glass with a symbol, as in every bar of an iPhone. */
    boolean glassMark(Mark mark, float middleX, float middleY, float size, Runnable action) {
        boolean lit = lit(spot(middleX - size / 2 - 1, middleY - size / 2 - 1, size + 2, size + 2, action));
        glass(middleX - size / 2, middleY - size / 2, size, size, size / 2, bar(lit));
        float inside = size * 0.58F;
        mark(mark, middleX - inside / 2, middleY - inside / 2, inside, INK);
        return lit;
    }

    /** The glass that bars and buttons are made of, which is as clear as on the lock screen. The page behind it shows, but softly. */
    static int bar(boolean lit) {
        return dark ? lit ? 0x5CC8C8DC : 0x2EC0C0D2 : lit ? 0x40787888 : 0x66FFFFFF;
    }

    /** The one for menus and questions, where a lot of small words have to be easy to read. */
    static int sheet() {
        return dark ? 0xB82A2A30 : 0xC4FBFBFE;
    }

    /** A name below something, on up to two lines. */
    void under(String text, float middle, float y, float size, float room, int color) {
        // A long word gets a little smaller instead of being broken up. One more, because lines are measured in whole numbers.
        for (String word : text.split(" ")) size = Math.min(size, room / (width(word) + 1));
        List<OrderedText> lines = wrap(text, size, room);
        for (int i = 0; i < Math.min(2, lines.size()); i++) centered(i == 1 && lines.size() > 2 ? Letters.REGULAR.of(fit(plain(lines.get(1)) + plain(lines.get(2)), size, room)) : lines.get(i), middle, y + i * size * 9.6F, size, color);
    }

    void button(String text, float x, float y, float width, float height, int color, Runnable action) {
        int fill = lit(spot(x, y, width, height, action)) ? mix(color, INK, 0.16F) : color;
        box(x, y, width, height, height / 2, fill);
        float size = height < 12 ? 0.45F : 0.52F;
        boldCentered(boldFit(text, size, width - 5), x + width / 2, y + (height - 7 * size) / 2, size, on(color));
    }

    /** What can be read on a color. */
    static int on(int color) {
        return (color >> 16 & 255) * 0.3F + (color >> 8 & 255) * 0.59F + (color & 255) * 0.11F > 200 ? BLACK : WHITE;
    }

    void button(String text, float y, int color, Runnable action) {
        button(text, MIDDLE - 30, y, 60, 14, color, action);
    }

    /** Only words, like the way to say no. */
    void link(String text, float y, Runnable action) {
        link(text, y, BLUE, action);
    }

    void link(String text, float y, int color, Runnable action) {
        float size = 0.5F, wide = width(text) * size;
        boolean lit = lit(spot(MIDDLE - wide / 2 - 4, y - 3, wide + 8, 10, action));
        centered(text, MIDDLE, y, size, lit ? INK : color);
    }

    void link(String text, float x, float y, float size, int color, Runnable action) {
        boolean lit = lit(spot(x - 3, y - 3, width(text) * size + 6, 10, action));
        text(text, x, y, size, lit ? INK : color);
    }

    /** A round button with a picture, like the ones to call. */
    void round(Mark mark, float middle, float y, float size, int color, int markColor, Runnable action) {
        float x = middle - size / 2;
        int fill = lit(spot(x, y, size, size, action)) ? mix(color, color == WHITE ? BLACK : WHITE, 0.2F) : color;
        disc(middle, y + size / 2, size / 2, fill);
        mark(mark, middle - 4, y + size / 2 - 4, 8, markColor);
    }

    /** One on top of a picture, with its name below. While it's on, it's white. */
    void glassButton(Mark mark, String key, float middle, float y, float size, boolean on, Runnable action) {
        boolean lit = lit(spot(middle - size / 2 - 1, y - 1, size + 2, size + 7, action));
        glass(middle - size / 2, y, size, size, size / 2, on ? lit ? 0xFFDADADF : 0xF5FFFFFF : lit ? 0x90808088 : 0x70404048);
        mark(mark, middle - size * 0.27F, y + size * 0.23F, size * 0.54F, on ? 0xFF1C1C1E : WHITE);
        label(say(key), middle, y + size + 2, 0.36F);
    }

    /** What a camera sees. The graphics chip has it upside down, and people know themselves from mirrors. */
    void film(GpuTextureView picture, boolean mirrored, float x, float y, float width, float height, float radius) {
        image(picture, FilterMode.LINEAR, x, y, width, height, radius, mirrored ? 1 : 0, 1, mirrored ? 0 : 1, 0);
    }

    /** One line of a list that opens something. */
    boolean row(float x, float y, float width, float height, Runnable action) {
        boolean lit = lit(spot(x, y, width, height, action));
        if (lit) rect(x, y, width, height, GRAY);
        return lit;
    }

    void disc(float middleX, float middleY, float radius, int color) {
        box(middleX - radius, middleY - radius, radius * 2, radius * 2, radius, color);
    }

    /** Part of a circle, from the top on in the direction of a clock's hands, on a darker whole one. */
    void ring(float middleX, float middleY, float radius, float wide, float part, int color) {
        int count = 40, full = Math.round(count * Math.clamp(part, 0, 1));
        for (int i = 0; i < count; i++) {
            double from = Math.PI * 2 * i / count, to = Math.PI * 2 * (i + 1.08) / count;
            line(middleX + (float) Math.sin(from) * radius, middleY - (float) Math.cos(from) * radius, middleX + (float) Math.sin(to) * radius, middleY - (float) Math.cos(to) * radius, wide,
                i < full ? color : mix(color, color & 0xFFFFFF, 0.75F));
        }
    }

    /** Part of a circle from one color to another, in whole turns from the top on. */
    void arc(float middleX, float middleY, float radius, float wide, float from, float to, int first, int last) {
        if (to > from) paint.arc(middleX, middleY, radius, wide, from, to, room(), first, last);
    }

    /** On or off. */
    void toggle(float x, float y, boolean on) {
        // In the middle of the place it's always had.
        box(x + 0.6F, y + 1.15F, 11.8F, 5.7F, 2.85F, on ? GREEN : dark ? GRAY : 0xFFE4E4E7);
        box(on ? x + 4.7F : x + 1.1F, y + 1.65F, 7.2F, 4.7F, 2.35F, WHITE);
    }

    /** How many new things there are. */
    void badge(int count, float right, float y) {
        badge(count, right, y, 0.5F);
    }

    void badge(int count, float right, float y, float size) {
        if (count <= 0) return;
        OrderedText text = Letters.BOLD.of(count > 99 ? "99+" : String.valueOf(count));
        float[] ink = Letters.ink(text);
        float high = size * 14.8F, wide = Math.max(high, (ink[2] - ink[0]) * size + 8 * size);
        box(right - wide, y, wide, high, high / 2, 0xFFFF3B30);
        // By what can be seen of it, or a 1 would never be in the middle.
        paint.text(text, right - wide / 2 - (ink[0] + ink[2]) / 2 * size, y + high / 2 - (ink[1] + ink[3]) / 2 * size, size, WHITE, room(), false);
    }

    static int mix(int color, int with, float part) {
        int mixed = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = color >>> shift & 255, b = with >>> shift & 255;
            mixed |= Math.round(a + (b - a) * part) << shift;
        }
        return mixed;
    }
}
