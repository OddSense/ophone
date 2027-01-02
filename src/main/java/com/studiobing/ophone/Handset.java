package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/**
 * The iPhones that look like no other one. All of them have the same system, but the glass, what's cut out of it, and everything around it is as it is on the
 * real one, measured in millimeters. The glass of every one is equally high in the phone's own pixels, and only its width is different, so every app fits.
 */
enum Handset {
    // Others are told the number, and whoever has never chosen one has the first, so a new one always goes last.
    PRO_16("oPhone 16 Pro", 71.5F, 149.6F, 8.25F, Front.ISLAND, new Size(72, 10, 10, 0, 0, 78, 162, 8, 13, 13, 414), null,
        Finish.NATURAL_TITANIUM, Finish.DESERT_TITANIUM, Finish.WHITE_TITANIUM, Finish.BLACK_TITANIUM),
    ORIGINAL("oPhone", 61, 115, 11.6F, Front.BUTTON, new Size(104, 0, 0, -13, -40, 136, 242, 24, 22, 22, 375), null,
        Finish.SILVER),
    FOUR("oPhone 4", 58.6F, 115.2F, 9.3F, Front.BUTTON, new Size(104, 0, 0, -7, -40, 124, 242, 19, 18, 18, 375), null,
        Finish.SPACE_BLACK, Finish.WHITE),
    FIVE_S("oPhone 5s", 58.6F, 123.8F, 7.6F, Front.BUTTON, new Size(88, 0, 0, -5, -28, 104, 218, 13, 16, 16, 375), null,
        Finish.SPACE_GRAY, Finish.SILVER, Finish.GOLD),
    FIVE_C("oPhone 5c", 59.2F, 124.4F, 8.97F, Front.BUTTON, new Size(88, 0, 0, -5, -28, 104, 218, 16, 18, 18, 375), null,
        Finish.BRIGHT_BLUE, Finish.BRIGHT_GREEN, Finish.YELLOW, Finish.BRIGHT_PINK, Finish.WHITE),
    SIX_S("oPhone 6s", 67.1F, 138.3F, 7.1F, Front.BUTTON, new Size(88, 0, 0, -3, -23, 100, 208, 10, 16, 16, 375), null,
        Finish.SPACE_GRAY, Finish.SILVER, Finish.GOLD, Finish.ROSE_GOLD),
    TEN("oPhone X", 70.9F, 143.6F, 7.7F, Front.NOTCH, new Size(72, 7.6F, 7.6F, -2, -3, 82, 168, 9, 13, 13, 414), null,
        Finish.GRAPHITE, Finish.SILVER),
    THIRTEEN("oPhone 13", 71.5F, 146.7F, 7.65F, Front.NOTCH, new Size(72, 8.8F, 8.8F, -1, -1, 80, 164, 8, 12.5F, 12.5F, 414), null,
        Finish.MIDNIGHT, Finish.STARLIGHT, Finish.OCEAN_BLUE, Finish.BLUSH, Finish.FOREST_GREEN, Finish.DEEP_RED),
    SEVENTEEN("oPhone 17", 71.5F, 149.6F, 7.95F, Front.ISLAND, new Size(72, 10, 10, 0, 0, 78, 162, 8, 13, 13, 414), null,
        Finish.MIST_BLUE, Finish.SAGE, Finish.LAVENDER, Finish.WHITE, Finish.BLACK),
    PRO_17("oPhone 17 Pro", 71.9F, 150, 8.75F, Front.ISLAND, new Size(72, 10, 10, 0, 0, 78, 162, 9, 13, 13, 414), null,
        Finish.COSMIC_ORANGE, Finish.DEEP_BLUE, Finish.SILVER),
    AIR("oPhone Air", 74.7F, 156.2F, 5.64F, Front.ISLAND, new Size(72, 10, 10, 0, 0, 78, 162, 6, 13, 13, 420), null,
        Finish.SKY_BLUE, Finish.LIGHT_GOLD, Finish.CLOUD_WHITE, Finish.SPACE_BLACK),
    DUO("oPhone Duo", 84.1F, 117.8F, 11.3F, Front.HOLE, new Size(108, 10, 3, -2, 0, 116, 162, 15, 13, 5, 466), new Size(220, 8, 8, -1, -1, 228, 164, 7, 12, 12, 890),
        Finish.NIGHT_SKY, Finish.STAR_WHITE);

    /** What's cut out of the glass, or what's below it. */
    enum Front {
        ISLAND, NOTCH, BUTTON, HOLE, NOTHING
    }

    /**
     * In the phone's own pixels, from the corner that's three pixels up and to the left of the glass.
     *
     * @param glass  how wide that is, always even
     * @param round  how round its corners on the right are, and {@code near} those on the left
     * @param corner the same for the body
     * @param points how wide a website thinks it is
     */
    record Size(int glass, float round, float near, int left, int top, int wide, int high, int deep, float corner, float hinge, int points) {
    }

    final String title;
    /** Those on its sides, in the phone's own pixels. None of them goes on into a round corner, where it would hang off the phone. */
    final Key[] keys;
    /** In millimeters. One that opens is measured closed. */
    final float wide, high, deep;
    final Front front;
    final Size size;
    /** Opened, or null for all that don't. */
    final @Nullable Size open;
    /** How it was sold. Everybody can have any color, but phones with oPhone 0.22.0 to 0.28.0 only know the ones that were a model's own, by their place in here. */
    final Finish[] sold;

    Handset(String title, float wide, float high, float deep, Front front, Size size, @Nullable Size open, Finish... sold) {
        this.title = title;
        this.wide = wide;
        this.high = high;
        this.deep = deep;
        this.front = front;
        this.size = size;
        this.open = open;
        this.sold = sold;
        keys = keys();
    }

    enum Edge {
        LEFT, RIGHT, TOP
    }

    /** What a key does. The one for the camera isn't one that can be pressed, only something to see. */
    enum Press {
        MUTE, UP, DOWN, LOCK, CAMERA,
        /** Does whatever was chosen for it. */
        ACTION
    }

    /**
     * @param from   how far down it starts, or how far to the right for one on the top
     * @param out    how far it sticks out, where 1 is as usual
     */
    record Key(Press press, Edge edge, float from, float length, float out) {
        Key(Press press, Edge edge, float from, float length) {
            this(press, edge, from, length, 1);
        }
    }

    private Key[] keys() {
        return switch (this) {
            case ORIGINAL -> new Key[]{new Key(Press.MUTE, Edge.LEFT, -7, 7), new Key(Press.UP, Edge.LEFT, 10, 12.5F), new Key(Press.DOWN, Edge.LEFT, 23, 12.5F), new Key(Press.LOCK, Edge.TOP, 79, 21)};
            case FOUR -> new Key[]{new Key(Press.MUTE, Edge.LEFT, -10, 7), new Key(Press.UP, Edge.LEFT, 9, 9), new Key(Press.DOWN, Edge.LEFT, 29, 9), new Key(Press.LOCK, Edge.TOP, 78, 20)};
            case FIVE_S -> new Key[]{new Key(Press.MUTE, Edge.LEFT, 0, 7), new Key(Press.UP, Edge.LEFT, 17, 8.5F), new Key(Press.DOWN, Edge.LEFT, 34, 8.5F), new Key(Press.LOCK, Edge.TOP, 65, 17)};
            case FIVE_C -> new Key[]{new Key(Press.MUTE, Edge.LEFT, 0, 6), new Key(Press.UP, Edge.LEFT, 16, 11), new Key(Press.DOWN, Edge.LEFT, 32, 11), new Key(Press.LOCK, Edge.TOP, 63, 17)};
            case SIX_S -> new Key[]{new Key(Press.MUTE, Edge.LEFT, 9, 8), new Key(Press.UP, Edge.LEFT, 29, 15), new Key(Press.DOWN, Edge.LEFT, 49, 15), new Key(Press.LOCK, Edge.RIGHT, 29, 15)};
            case TEN -> new Key[]{new Key(Press.MUTE, Edge.LEFT, 28, 7), new Key(Press.UP, Edge.LEFT, 43, 12), new Key(Press.DOWN, Edge.LEFT, 59, 12), new Key(Press.LOCK, Edge.RIGHT, 46, 20)};
            case THIRTEEN -> new Key[]{new Key(Press.MUTE, Edge.LEFT, 32, 6), new Key(Press.UP, Edge.LEFT, 47, 13), new Key(Press.DOWN, Edge.LEFT, 64, 13), new Key(Press.LOCK, Edge.RIGHT, 53, 20)};
            // Both keys for the sound are on the top, on the half that stays where it is.
            case DUO -> new Key[]{new Key(Press.UP, Edge.TOP, 51, 14), new Key(Press.DOWN, Edge.TOP, 67.5F, 14), new Key(Press.LOCK, Edge.RIGHT, 44, 24)};
            default -> new Key[]{new Key(Press.ACTION, Edge.LEFT, 29.5F, 7), new Key(Press.UP, Edge.LEFT, 42, 13), new Key(Press.DOWN, Edge.LEFT, 58, 13), new Key(Press.LOCK, Edge.RIGHT, 46, 20), new Key(Press.CAMERA, Edge.RIGHT, 100, 15, 0.24F)};
        };
    }

    /** The one that can do anything, or null on those with a switch for the sound instead. */
    @Nullable Key action() {
        for (Key key : keys) if (key.press() == Press.ACTION) return key;
        return null;
    }

    /** Where those are while it's open, where the half with them is on the right. */
    Key[] keys(boolean opened) {
        if (!opened || open == null) return keys;
        Key[] all = keys.clone();
        for (int i = 0; i < all.length; i++) if (all[i].edge == Edge.TOP) all[i] = new Key(all[i].press, Edge.TOP, all[i].from + open.wide() - size.wide() + open.left() - size.left(), all[i].length, all[i].out);
        return all;
    }

    /** From new to old, as a list of them should be. */
    static final Handset[] LIST = {DUO, PRO_17, AIR, SEVENTEEN, PRO_16, THIRTEEN, TEN, SIX_S, FIVE_C, FIVE_S, FOUR, ORIGINAL};

    /** By its number, also from a phone that knows more of them. */
    static Handset of(int number) {
        return number >= 0 && number < values().length ? values()[number] : PRO_16;
    }

    boolean folds() {
        return open != null;
    }

    Size size(boolean opened) {
        return opened && open != null ? open : size;
    }

    Front front(boolean opened) {
        return opened && open != null ? Front.NOTHING : front;
    }
}
