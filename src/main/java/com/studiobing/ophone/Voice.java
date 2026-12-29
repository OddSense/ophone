package com.studiobing.ophone;

/** A voice chat for everybody who's near. Calls don't need one, but whoever's on the phone shouldn't be heard twice. */
interface Voice {
    boolean muted();

    void muted(boolean muted);

    /** Without a voice chat. */
    Voice NONE = new Voice() {
        @Override
        public boolean muted() {
            return true;
        }

        @Override
        public void muted(boolean muted) {
        }
    };
}
