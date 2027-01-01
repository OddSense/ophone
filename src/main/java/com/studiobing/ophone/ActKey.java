package com.studiobing.ophone;

import net.minecraft.util.Util;

/** The Action button itself: held for a moment it does what was chosen for it, and only pressed it tells that it wants to be held. */
final class ActKey {
    static final long HOLD = 380;
    private static final long GLOWS = 420;
    private final Phone phone;
    private long since, done = -GLOWS;
    private boolean fired;
    /** How far what comes out of the side is out. */
    private float out;
    /** What it did the last time, as it can be changed by what it does. */
    private Act did = Act.NONE;

    ActKey(Phone phone) {
        this.phone = phone;
    }

    /** Before every picture. @param down whether the finger is on it */
    void holding(boolean down) {
        long now = Util.getMeasuringTimeMs();
        if (!down) {
            since = 0;
            return;
        }
        if (since == 0) {
            since = now;
            fired = false;
        }
        if (fired || now - since < HOLD || phone.battery.dead() || phone.setup.on()) return;
        fired = true;
        done = now;
        did = phone.look().act;
        did.run(phone);
    }

    /** The finger is off it. */
    void let() {
        if (!fired && !phone.battery.dead() && !phone.setup.on()) phone.island.tell(phone.look().act.mark, Canvas.WHITE, Canvas.say("act.hold"));
        since = 0;
        fired = false;
    }

    /** Black comes in from the edge next to the button, with what it's going to do on it. */
    void draw(Canvas c, float seconds) {
        long now = Util.getMeasuringTimeMs();
        Handset.Key key = phone.look().handset.action();
        if (key == null || phone.setup.on()) return;
        boolean glows = now - done < GLOWS;
        float held = since == 0 || fired ? 0 : Math.clamp((now - since) / (float) HOLD, 0, 1);
        out = Phone.toward(out, glows ? 1 : since != 0 && !fired ? 0.35F + 0.65F * held : 0, seconds * 18);
        if (out < 0.02F) return;
        Act act = glows ? did : phone.look().act;
        float middle = key.from() + key.length() / 2, deep = 10.5F * out, half = 7 + 7.5F * out;
        // One wave that comes out of the edge, in slices whose corners meet.
        for (int i = 0; i < SLICES; i++) {
            float from = -1 + 2F * i / SLICES, to = -1 + 2F * (i + 1) / SLICES;
            c.shape(new float[]{Canvas.X - 4, Canvas.X + deep * wave(from), Canvas.X + deep * wave(to), Canvas.X - 4},
                new float[]{middle + from * half, middle + from * half, middle + to * half + 0.03F, middle + to * half + 0.03F}, Canvas.BLACK);
        }
        float size = 5.4F * Math.clamp(out * 1.7F - 0.7F, 0, 1), at = Canvas.X + deep * 0.5F;
        if (glows) c.glow(at, middle, 9, act.color & 0xFFFFFF | 0x66000000);
        if (size > 0.4F) c.mark(act.mark, at - size / 2, middle - size / 2, size, glows ? Canvas.mix(act.color, Canvas.WHITE, 0.25F) : Canvas.WHITE);
    }

    private static final int SLICES = 28;

    /** Flat at both ends and round in the middle, from 0 to 1. */
    private static float wave(float at) {
        float up = 0.5F + 0.5F * (float) Math.cos(Math.PI * at);
        return 1 - (float) Math.pow(1 - up, 1.7);
    }
}
