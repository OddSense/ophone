package com.studiobing.ophone;

/** An app that looks at the world with the game's own picture, like the camera does. While the phone is held up, both mouse buttons and the wheel are for it. */
interface Through {
    Viewfinder finder();

    /** Whether it uses the camera right now, which a green dot tells. */
    boolean sees();

    void shoot();

    void flip();

    /** @param in how many notches closer */
    void zoom(double in);
}
