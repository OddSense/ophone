package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/**
 * Every color a phone can have, whichever model it is: all that any iPhone ever had, and some that none did. Whatever is the same color on several of them
 * is in here once.
 */
enum Finish {
    // Others are told the number, so a new one always goes last. There's room for 63 of them, see Wear.
    TITANIUM("Titanium", 0x9A9AA4, 0x9A9AA4), BLACK("Black", 0x3A3D41, 0x353839), SILVER("Silver", 0xE3E4E6, 0xECECEE), GOLD("Gold", 0xDCC6A4, 0xE0CCAE), ORANGE("Orange", 0xE07A3C, 0xE07A3C), RED("Red", 0xC22F3C, 0xC22F3C),
    PINK("Pink", 0xECB4C2, 0xECB4C2), PURPLE("Purple", 0x9583C6, 0x9583C6), BLUE("Blue", 0x4F78B4, 0x4F78B4), TEAL("Teal", 0x5FA6A4, 0x5FA6A4), GREEN("Green", 0x6E9468, 0x6E9468),

    NATURAL_TITANIUM("Natural Titanium", 0xB9B3A9, 0xC2BCB2), DESERT_TITANIUM("Desert Titanium", 0xC0A48C, 0xD8C3AE), WHITE_TITANIUM("White Titanium", 0xDAD8D3, 0xF2F1ED), BLACK_TITANIUM("Black Titanium", 0x4A4A4C, 0x3C3C3D),
    SPACE_BLACK("Space Black", 0x2A2A2C, 0x1B1B1D), WHITE("White", 0xE4E4E6, 0xF5F5F5), SPACE_GRAY("Space Gray", 0x8C8D92, 0x9FA0A5), ROSE_GOLD("Rose Gold", 0xE4C1B9, 0xE4C1B9), GRAPHITE("Graphite", 0x5C5C60, 0x45454A),
    BRIGHT_BLUE("Bright Blue", 0x46ABE0, 0x46ABE0), BRIGHT_GREEN("Bright Green", 0xA1E877, 0xA1E877), YELLOW("Yellow", 0xFAF189, 0xFAF189), BRIGHT_PINK("Bright Pink", 0xFE767A, 0xFE767A),
    MIDNIGHT("Midnight", 0x2B323A, 0x232A31), STARLIGHT("Starlight", 0xE8E2D8, 0xFAF6F2), OCEAN_BLUE("Ocean Blue", 0x2B6C90, 0x276787), BLUSH("Blush", 0xEBC9BF, 0xFAE0D8), FOREST_GREEN("Forest Green", 0x44533F, 0x394C38),
    DEEP_RED("Deep Red", 0xB3101F, 0xBF0013), MIST_BLUE("Mist Blue", 0x8AA3C8, 0x96AED1), SAGE("Sage", 0x9CAB7B, 0xA9B689), LAVENDER("Lavender", 0xD0BCDD, 0xDFCEEA), COSMIC_ORANGE("Cosmic Orange", 0xF77E2D, 0xF77E2D),
    DEEP_BLUE("Deep Blue", 0x3A4058, 0x32374A), SKY_BLUE("Sky Blue", 0xC9DCEA, 0xE4F0F8), LIGHT_GOLD("Light Gold", 0xE9DABD, 0xFBF5E3), CLOUD_WHITE("Cloud White", 0xEDEDEE, 0xFBFBFB), NIGHT_SKY("Night Sky", 0x2C3549, 0x222B3D),
    STAR_WHITE("Star White", 0xDEDCD6, 0xF1F0EC),

    SIERRA_BLUE("Sierra Blue", 0xA3BCD2, 0xA9C4DB), PACIFIC_BLUE("Pacific Blue", 0x2F5366, 0x2D4E5C), BLUE_TITANIUM("Blue Titanium", 0x3C4A5A, 0x2F4452), ULTRAMARINE("Ultramarine", 0x8C9FEA, 0x9AADF6), DEEP_PURPLE("Deep Purple", 0x5F5468, 0x594F63),
    ALPINE_GREEN("Alpine Green", 0x5F6F5D, 0x576856), MIDNIGHT_GREEN("Midnight Green", 0x4E5851, 0x47514A), CORAL("Coral", 0xFF6E5A, 0xFF7A66),
    ROYAL_BLUE("Royal Blue", 0x2F5BE0, 0x2F5BE0), AQUA("Aqua", 0x37BFD2, 0x3EC6D8), MINT("Mint", 0x9FDEC6, 0xA8E6CF), EMERALD("Emerald", 0x1C915C, 0x1E9E64), LIME("Lime", 0xACDC45, 0xB5E550), SUNFLOWER("Sunflower", 0xF0BE16, 0xF7C921),
    PEACH("Peach", 0xF7BE98, 0xFFC9A3), COPPER("Copper", 0xB5653A, 0xB96C42), BURGUNDY("Burgundy", 0x74243A, 0x6E1F33), HOT_PINK("Hot Pink", 0xF54A95, 0xFF539D), MAGENTA("Magenta", 0xB82E86, 0xC2328F), VIOLET("Violet", 0x6A3FC8, 0x6A3FC8);

    /** As they are to choose from: the quiet ones from light to dark, and then once around the rainbow. */
    static final Finish[] LIST = {TITANIUM, NATURAL_TITANIUM, WHITE_TITANIUM, BLACK_TITANIUM, DESERT_TITANIUM, BLUE_TITANIUM,
        WHITE, CLOUD_WHITE, STAR_WHITE, STARLIGHT, SILVER, SPACE_GRAY,
        GRAPHITE, BLACK, SPACE_BLACK, MIDNIGHT, NIGHT_SKY, DEEP_BLUE,
        LIGHT_GOLD, GOLD, ROSE_GOLD, BLUSH, PINK, PEACH,
        CORAL, BRIGHT_PINK, HOT_PINK, MAGENTA, BURGUNDY, DEEP_RED,
        RED, COPPER, ORANGE, COSMIC_ORANGE, SUNFLOWER, YELLOW,
        LIME, BRIGHT_GREEN, MINT, SAGE, GREEN, EMERALD,
        FOREST_GREEN, ALPINE_GREEN, MIDNIGHT_GREEN, TEAL, AQUA, SKY_BLUE,
        BRIGHT_BLUE, SIERRA_BLUE, MIST_BLUE, BLUE, OCEAN_BLUE, PACIFIC_BLUE,
        ROYAL_BLUE, ULTRAMARINE, LAVENDER, PURPLE, VIOLET, DEEP_PURPLE};

    final String title;
    /** Of the frame, and what's behind. */
    final int metal, back;

    Finish(String title, int metal, int back) {
        this.title = title;
        this.metal = metal;
        this.back = back;
    }

    /** By its number, or null if it's from a phone that knows more of them. */
    static @Nullable Finish of(int number) {
        return number >= 0 && number < values().length ? values()[number] : null;
    }

    /** One of those that there were from the start, which every oPhone understands. They come first, in the same order. */
    boolean plain() {
        return ordinal() < Look.Body.values().length;
    }

    /** Whether it's so light that what's around the glass was white too, back when there was something around the glass. */
    boolean pale() {
        return ((back >> 16 & 255) * 0.3F + (back >> 8 & 255) * 0.59F + (back & 255) * 0.11F) > 165;
    }

    /** Whether it's black, white or something in between. */
    private boolean gray() {
        int red = metal >> 16 & 255, green = metal >> 8 & 255, blue = metal & 255;
        return Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue)) < 12;
    }

    /**
     * What a color is like on one model, as none of them is made like the others.
     *
     * @param front around the glass of those that have more there than a line
     */
    record Coat(int metal, int back, int front) {
        static final int BLACK = 0x0B0B0D, WHITE = 0xF6F6F7;
    }

    Coat on(Handset what) {
        boolean white = pale() && (what == Handset.FOUR || what == Handset.FIVE_S || what == Handset.SIX_S);
        // The fourth one had a frame of steel whether it was black or white, and the first one was dull behind and polished in front.
        int metal = what == Handset.FOUR && gray() ? 0xC9CBCD : this.metal, back = what == Handset.ORIGINAL ? Canvas.mix(this.back, 0, 0.19F) & 0xFFFFFF : this.back;
        return new Coat(metal, back, white ? Coat.WHITE : Coat.BLACK);
    }
}
