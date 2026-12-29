package com.studiobing.ophone;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;

/**
 * What the player has done on one day, hour by hour. In the file it's a line of text for each day, as there can be more than a year of them,
 * with only the hours that something happened in.
 */
final class FitnessDay {
    static final int HOURS = 24;
    final LocalDate date;
    /** For each of the rings: how much of it in every hour, and how much it takes to close it. */
    final float[][] rings = new float[Fitness.Ring.values().length][HOURS];
    final int[] goals = new int[rings.length];
    final float[] steps = new float[HOURS], blocks = new float[HOURS];
    /** How far, for each way to get around. */
    final float[] kinds = new float[Fitness.Kind.values().length];
    /** Blocks taken away, blocks put down, and hits. */
    final float[] deeds = new float[3];
    /** What the player has been told already, one bit for each ring, and one for all of them. */
    int told;

    FitnessDay(LocalDate date, int[] goals) {
        this.date = date;
        for (int i = 0; i < goals.length; i++) this.goals[i] = goals[i];
    }

    static float sum(float[] hours) {
        float all = 0;
        for (float one : hours) all += one;
        return all;
    }

    float total(Fitness.Ring ring) {
        return sum(rings[ring.ordinal()]);
    }

    /** How much of the ring is closed. It can be more than all of it. */
    float part(Fitness.Ring ring) {
        return total(ring) / Math.max(1, goals[ring.ordinal()]);
    }

    boolean closed(Fitness.Ring ring) {
        // Without the small mistakes that come from adding up many small numbers.
        return part(ring) > 0.9999F;
    }

    boolean closed() {
        for (Fitness.Ring ring : Fitness.Ring.values()) if (!closed(ring)) return false;
        return true;
    }

    float[] parts() {
        float[] parts = new float[rings.length];
        for (int i = 0; i < parts.length; i++) parts[i] = part(Fitness.Ring.values()[i]);
        return parts;
    }

    // ---------------------------------------------------------------- as text

    private float[][] all() {
        float[][] all = Arrays.copyOf(rings, rings.length + 4);
        all[rings.length] = steps;
        all[rings.length + 1] = blocks;
        all[rings.length + 2] = kinds;
        all[rings.length + 3] = deeds;
        return all;
    }

    String write() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < goals.length; i++) text.append(i == 0 ? "" : ",").append(goals[i]);
        text.append(',').append(told);
        for (float[] one : all()) {
            text.append('|');
            boolean first = true;
            for (int i = 0; i < one.length; i++) {
                if (one[i] <= 0) continue;
                text.append(first ? "" : ",").append(i).append('=').append(String.format(Locale.ROOT, "%.1f", one[i]).replace(".0", ""));
                first = false;
            }
        }
        return text.toString();
    }

    /** Whatever isn't right in there is left out. */
    static FitnessDay read(LocalDate date, String text, int[] goals) {
        FitnessDay day = new FitnessDay(date, goals);
        String[] parts = text.split("\\|", -1);
        String[] first = parts[0].split(",");
        for (int i = 0; i < goals.length && i < first.length; i++) day.goals[i] = Math.clamp((int) number(first[i]), 1, 100_000);
        if (first.length > goals.length) day.told = (int) number(first[goals.length]);
        float[][] all = day.all();
        for (int i = 0; i < all.length && i + 1 < parts.length; i++) {
            for (String one : parts[i + 1].split(",")) {
                int is = one.indexOf('=');
                int at = is < 1 ? -1 : (int) number(one.substring(0, is));
                if (at >= 0 && at < all[i].length) all[i][at] = Math.max(0, number(one.substring(is + 1)));
            }
        }
        return day;
    }

    private static float number(String text) {
        try {
            float number = Float.parseFloat(text);
            return Float.isFinite(number) ? number : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
