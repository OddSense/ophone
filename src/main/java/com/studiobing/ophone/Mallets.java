package com.studiobing.ophone;

/**
 * Tones for computers that have none of Apple's, played on instruments that are only numbers: soft wooden bars, glass, strings, and an old computer, in a small
 * room. The tunes are this mod's own.
 */
final class Mallets {
    /** How the instruments sound: how much higher each part of a note is, how loud, and after how many seconds little is left of it. */
    private enum Sound {
        WOOD(new double[][]{{1, 1, 0.34}, {2, 0.1, 0.2}, {3.93, 0.2, 0.09}, {9.6, 0.05, 0.035}}, 0.003),
        GLASS(new double[][]{{1, 1, 0.8}, {2.003, 0.3, 0.5}, {3.01, 0.1, 0.3}, {5.42, 0.05, 0.14}}, 0.005),
        STRING(new double[][]{{1, 1, 0.7}, {2.001, 0.5, 0.42}, {3.003, 0.26, 0.28}, {4.008, 0.14, 0.18}, {5.015, 0.07, 0.12}}, 0.002),
        GAME(new double[][]{{1, 1, 0.24}, {3, 0.26, 0.2}, {5, 0.11, 0.14}, {7, 0.05, 0.1}}, 0.004);

        final double[][] parts;
        final double attack;

        Sound(double[][] parts, double attack) {
            this.parts = parts;
            this.attack = attack;
        }
    }

    private static final int RATE = Reel.RATE;
    /** How loud the loudest moment is. */
    private static final float PEAK = 0.4F;
    /** The walls of the room, as how many samples it takes there and back. The two ears are at different places in it. */
    private static final int[] WALLS = {1499, 1787, 2089, 2399};
    private static final int EARS = 61;
    private final float[][] ears;

    private Mallets(double seconds) {
        ears = new float[2][(int) (seconds * RATE)];
    }

    /** @param note counted in half steps, 60 is the C in the middle, and side is from -1 on the left to 1 on the right */
    private Mallets note(Sound sound, double at, int note, double loud, double side) {
        double high = 440 * Math.pow(2, (note - 69) / 12.0);
        int from = (int) (at * RATE);
        double left = Math.sqrt((1 - side) / 2), right = Math.sqrt((1 + side) / 2);
        for (double[] part : sound.parts) {
            double turn = 2 * Math.PI * high * part[0] / RATE;
            if (turn > 2.6) continue;
            int count = (int) (part[2] * 7 * RATE);
            // Every sample follows from the two before it, which is a lot quicker than asking for each.
            double last = -Math.sin(turn), now = 0, twice = 2 * Math.cos(turn), fades = Math.exp(-1 / (part[2] * RATE)), strong = loud * part[1];
            for (int i = 0; i < count; i++) {
                // The tune starts over again, and what still rings then is heard over its start.
                int to = (from + i) % ears[0].length;
                double value = now * strong * Math.min(1, i / (sound.attack * RATE));
                ears[0][to] += (float) (value * left);
                ears[1][to] += (float) (value * right);
                double next = twice * now - last;
                last = now;
                now = next;
                strong *= fades;
            }
        }
        return this;
    }

    /** @param tune when each note comes, counted in steps, how high it is, and how loud in tenths */
    private Mallets play(Sound sound, double step, int[][] tune) {
        for (int i = 0; i < tune.length; i++) note(sound, tune[i][0] * step, tune[i][1], tune[i][2] / 10.0, 0.55 * Math.sin(i * 2.4));
        return this;
    }

    /** @param room how much comes back from the walls, and loops whether that's also heard over the start */
    private short[] done(double room, boolean loops) {
        int length = ears[0].length;
        float[][] all = new float[2][length];
        for (int ear = 0; ear < 2; ear++) {
            for (int wall : WALLS) {
                float[] back = new float[wall + ear * EARS];
                float soft = 0;
                // Once around for what's still in the room from the time before.
                for (int i = loops ? -length : 0; i < length; i++) {
                    int at = Math.floorMod(i, length), in = Math.floorMod(i, back.length);
                    float heard = back[in];
                    soft += (heard - soft) * 0.42F;
                    back[in] = ears[ear][at] + soft * 0.8F;
                    if (i >= 0) all[ear][at] += (float) (heard * room / WALLS.length);
                }
            }
            for (int i = 0; i < length; i++) all[ear][i] += ears[ear][i];
        }
        float most = 0.001F;
        for (float[] ear : all) for (float value : ear) most = Math.max(most, Math.abs(value));
        short[] both = new short[length * 2];
        for (int i = 0; i < length; i++) for (int ear = 0; ear < 2; ear++) {
            float end = loops ? 1 : Math.min(1, (length - i) / (RATE * 0.05F));
            both[i * 2 + ear] = (short) (all[ear][i] / most * PEAK * end * 32767);
        }
        return both;
    }

    // ---------------------------------------------------------------- the tunes

    static final int RINGS = 5, ALERTS = 4;

    static short[] ring(int which) {
        return switch (which) {
            case 1 -> new Mallets(4.8).play(Sound.GLASS, 0.3, new int[][]{{0, 79, 9}, {1, 76, 7}, {2, 72, 8}, {4, 74, 7}, {5, 67, 8}, {8, 72, 9}, {9, 76, 7}, {10, 74, 8}, {12, 67, 8}}).done(0.5, true);
            case 2 -> new Mallets(4).play(Sound.STRING, 0.125, new int[][]{{0, 55, 9}, {1, 62, 7}, {2, 67, 8}, {3, 71, 8}, {4, 74, 9}, {8, 71, 6}, {9, 67, 6}, {12, 57, 9}, {13, 64, 7}, {14, 69, 8}, {15, 72, 8}, {16, 76, 9}, {20, 72, 6}, {21, 69, 6}}).done(0.4, true);
            case 3 -> new Mallets(3.36).play(Sound.WOOD, 0.14, new int[][]{{0, 72, 9}, {2, 72, 6}, {3, 76, 8}, {4, 79, 9}, {6, 76, 7}, {8, 74, 9}, {10, 74, 6}, {11, 77, 8}, {12, 81, 9}, {14, 77, 7}, {16, 84, 9}, {18, 79, 8}}).done(0.25, true);
            case 4 -> new Mallets(3.2).play(Sound.GAME, 0.1, new int[][]{{0, 72, 8}, {1, 75, 7}, {2, 79, 8}, {4, 84, 9}, {8, 72, 8}, {9, 75, 7}, {10, 80, 8}, {12, 84, 9}, {16, 70, 8}, {17, 74, 7}, {18, 77, 8}, {20, 82, 9}}).done(0.15, true);
            // High and low in turns, each softly answered from the other side.
            default -> {
                int[][] tune = {{0, 63, 8}, {1, 70, 7}, {2, 75, 9}, {4, 72, 7}, {5, 77, 8}, {7, 70, 7}, {8, 60, 8}, {9, 67, 7}, {10, 72, 9}, {12, 74, 8}, {13, 79, 8}, {15, 70, 7}};
                Mallets all = new Mallets(5.28).play(Sound.WOOD, 0.33, tune).play(Sound.GLASS, 0.33, tune);
                for (int[] note : tune) all.note(Sound.GLASS, note[0] * 0.33 + 0.165, note[1], 0.16, note[0] % 2 == 0 ? 0.9 : -0.9);
                yield all.done(0.55, true);
            }
        };
    }

    static short[] alert(int which) {
        return switch (which) {
            case 1 -> new Mallets(1.6).play(Sound.GLASS, 0.09, new int[][]{{0, 76, 7}, {1, 83, 9}}).done(0.45, false);
            case 2 -> new Mallets(0.9).play(Sound.WOOD, 0.07, new int[][]{{0, 84, 9}}).done(0.3, false);
            case 3 -> new Mallets(1.6).play(Sound.STRING, 0.08, new int[][]{{0, 67, 7}, {1, 71, 7}, {2, 74, 8}, {3, 79, 9}}).done(0.35, false);
            // Something that falls on wood and jumps up once more.
            default -> new Mallets(1.1).play(Sound.WOOD, 0.11, new int[][]{{0, 74, 9}, {1, 81, 8}}).note(Sound.GLASS, 0.11, 81, 0.25, 0).done(0.3, false);
        };
    }

    /** The tunes of the alarms, see {@link Chimes}: when each note comes in ticks, and how many half steps it's above the C in the middle. */
    static short[] chime(int which, int ticks, int[][] notes) {
        Sound[] sounds = {Sound.GLASS, Sound.GAME, Sound.GLASS, Sound.WOOD, Sound.STRING, Sound.GLASS, Sound.WOOD, Sound.STRING};
        Mallets all = new Mallets(ticks / 20.0);
        for (int[] note : notes) all.note(sounds[which % sounds.length], note[0] / 20.0, 66 + note[1], 0.9, 0);
        return all.done(0.3, true);
    }

    /** What whoever calls hears until somebody picks up: two seconds of the two tones that telephones in America have, and four without. */
    static short[] ringback() {
        short[] both = new short[6 * RATE * 2];
        for (int i = 0; i < 2 * RATE; i++) {
            double at = i / (double) RATE, edge = Math.min(1, Math.min(i, 2 * RATE - i) / (RATE * 0.01));
            short value = (short) ((Math.sin(2 * Math.PI * 440 * at) + Math.sin(2 * Math.PI * 480 * at)) * 0.09 * edge * 32767);
            both[i * 2] = both[i * 2 + 1] = value;
        }
        return both;
    }

    /** One plain tone, as answering machines have it. */
    static short[] beep() {
        int length = (int) (RATE * 0.45);
        short[] both = new short[length * 2];
        for (int i = 0; i < length; i++) {
            double edge = Math.min(1, Math.min(i, length - i) / (RATE * 0.012));
            both[i * 2] = both[i * 2 + 1] = (short) (Math.sin(2 * Math.PI * 1000 * i / RATE) * 0.2 * edge * 32767);
        }
        return both;
    }

    /** A message that flies away, and one that lands. */
    static short[] sent() {
        Mallets all = new Mallets(0.42);
        java.util.Random random = new java.util.Random(7);
        double low = 0, lower = 0;
        for (int i = 0; i < all.ears[0].length; i++) {
            double part = i / (double) all.ears[0].length, open = 0.02 + 0.32 * part * part, loud = Math.pow(Math.sin(Math.PI * Math.pow(part, 0.7)), 2);
            low += (random.nextDouble() * 2 - 1 - low) * open;
            lower += (low - lower) * open * 0.35;
            float value = (float) ((low - lower) * loud);
            all.ears[0][i] += value;
            all.ears[1][i] += value;
        }
        return all.done(0.1, false);
    }

    static short[] received() {
        return new Mallets(0.55).play(Sound.WOOD, 0.06, new int[][]{{0, 67, 9}, {1, 72, 6}}).done(0.2, false);
    }
}
