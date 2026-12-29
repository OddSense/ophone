package com.studiobing.ophone;

/**
 * Where a voice comes from. The computer's own is {@link ComputerMicrophone}, and tests bring one that's made up, so they never hear anybody. It's only
 * open between {@link #listen} and closing what that returns. Whoever opens it has to show it: a red wave while something is kept, an orange dot while
 * somebody only listens.
 */
interface Microphone {
    /** Gets what's heard, on a thread of the microphone's own. It has to be quick there, and it can't touch the game. */
    interface Ear {
        /** @param sound one channel with 16 bits, only good until this returns. Divided by 32768 it goes from -1 to 1. */
        void heard(short[] sound, int count);

        /** There's none, nobody may use it, or it's been unplugged. Nothing comes after that. */
        void gone();
    }

    /** Closing it never waits for anything. */
    interface Open extends AutoCloseable {
        @Override
        void close();
    }

    /** @param rate how many samples a second there should be, like 44,100 to keep or 16,000 to understand. Whatever the microphone has is turned into that. */
    Open listen(int rate, Ear ear);
}
