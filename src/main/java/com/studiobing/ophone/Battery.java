package com.studiobing.ophone;

/**
 * One percent less for every minute the phone's out, and one more for every thirty seconds it's put away, also while the game is closed. Once it's empty
 * the screen stays black until it had a moment to charge.
 */
final class Battery {
    static final float OUT = 1 / 60_000F, AWAY = 1 / 30_000F;
    /** As much as it needs to start again. */
    private static final float ENOUGH = 2;
    /** Nobody looks at the phone for that long without a single tick, so the game was closed or the computer slept. */
    private static final int GAP = 5000;
    private final Phone phone;
    private boolean charging, dead;
    /** The last news about it, so it's only told once. */
    private int told = 100;

    Battery(Phone phone) {
        this.phone = phone;
        dead = phone.look().charge <= 0;
        told = Math.round(phone.look().charge);
    }

    void tick(boolean out, boolean paused) {
        tick(out, paused, System.currentTimeMillis());
    }

    void tick(boolean out, boolean paused, long now) {
        Look look = phone.look();
        long since = look.charged == 0 ? 0 : Math.max(0, now - look.charged);
        look.charged = now;
        if (since > GAP) out = paused = false;
        charging = !out && look.charge < 100;
        if (paused) return;
        look.charge = Math.clamp(look.charge + since * (out ? -OUT : AWAY), 0, 100);
        if (look.charge <= 0 && !dead) {
            dead = true;
            phone.die();
        } else if (dead && look.charge >= ENOUGH) dead = false;
        int now0 = (int) Math.ceil(look.charge);
        for (int step : new int[]{20, 10, 5}) {
            if (now0 > step || told <= step || dead) continue;
            phone.island.tell(Canvas.Mark.BATTERY, 0xFFFF453A, step + "%");
            break;
        }
        told = now0;
    }

    /** How many minutes the phone can still be used until it's empty. That's the same speed it really drains with, so it's exact for as long as it stays out. */
    float lasts() {
        return phone.look().charge / OUT / 60_000;
    }

    /** How many minutes it has to be put away until it's full. */
    float fills() {
        return (100 - phone.look().charge) / AWAY / 60_000;
    }

    /** Whether it's being filled right now. */
    boolean charging() {
        return charging;
    }

    boolean dead() {
        return dead;
    }

    /** All there is to see then: an empty battery. */
    void draw(Canvas c) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        float x = Canvas.MIDDLE - 12, y = Canvas.Y + Canvas.HEIGHT / 2F - 6;
        c.box(x, y, 24, 12, 3.4F, 0xFF8E8E93);
        c.box(x + 0.9F, y + 0.9F, 22.2F, 10.2F, 2.6F, Canvas.BLACK);
        c.box(x + 24.6F, y + 3.6F, 1.6F, 4.8F, 0.8F, 0xFF8E8E93);
        c.box(x + 2, y + 2, 2.6F, 8, 1.2F, 0xFFFF3B30);
    }
}
