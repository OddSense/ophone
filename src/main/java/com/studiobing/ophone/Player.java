package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/** Whatever plays songs, so the island, the lock screen, the controls and Siri work the same with all of them: the phone's own app, or a music site. */
interface Player {
    App app();

    /** What's playing, or would go on. Null if there's nothing. */
    @Nullable String title();

    String artist();

    boolean playing();

    /** Whether it still belongs on the lock screen: while it's playing, and for a while after. */
    boolean shows();

    /** In seconds, or 0 if nobody knows. */
    double length();

    double position();

    void cover(Canvas c, float x, float y, float size, float radius);

    /** What the cover looks like, as one color. */
    int color();

    void toggle();

    void skip();

    void rewind();

    default boolean skips() {
        return title() != null;
    }

    default boolean rewinds() {
        return title() != null;
    }

    /** Opens its app, with the song if there's a page for it. */
    default void open(Phone phone) {
        phone.open(app());
        if (phone.page() instanceof MusicPage page) page.show();
    }
}
