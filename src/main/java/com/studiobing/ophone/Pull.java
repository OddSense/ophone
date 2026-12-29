package com.studiobing.ophone;

/** Something that comes in from an edge and stays with the finger on its way: how much of it shows, from 0 to 1, and where it goes once it's let go. */
final class Pull {
    /** How fast a flick is, in the phone's pixels a millisecond. It's enough on its own, however short it was. */
    static final float FLICK = 0.12F;
    float part;
    boolean held;
    private float from;

    /** The finger is on it now. */
    void grab() {
        held = true;
        from = part;
    }

    void to(float part) {
        this.part = Math.clamp(part, 0, 1);
    }

    /** By how much it has moved since it was grabbed. */
    void by(float more) {
        to(from + more);
    }

    /**
     * The finger is off.
     *
     * @param speed towards open
     * @return whether it should be open now
     */
    boolean let(float speed) {
        held = false;
        return Math.abs(speed) > FLICK ? speed > 0 : part > (from < 0.5F ? 0.3F : 0.7F);
    }

    void go(boolean open, float speed) {
        if (!held) part = Phone.toward(part, open ? 1 : 0, speed);
    }
}
