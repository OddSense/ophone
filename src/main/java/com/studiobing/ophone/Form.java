package com.studiobing.ophone;

import java.util.ArrayList;
import java.util.List;

/** The shapes there are for boards. Each is a line around itself, worked out for how large it is, so the round ones stay round and the corners keep their size. */
enum Form {
    SQUARE, ROUNDED, CIRCLE, TRIANGLE, DIAMOND, PENTAGON, HEXAGON, STAR, HEART, BUBBLE, BLOCK,
    /** From one place to another, the second one with a tip. */
    LINE, POINTER;

    private static final int ROUND = 72;

    boolean line() {
        return this == LINE || this == POINTER;
    }

    /** How large a new one is. */
    float[] fresh() {
        return switch (this) {
            case BUBBLE, BLOCK -> new float[]{32, 24};
            case LINE, POINTER -> new float[]{30, 0};
            default -> new float[]{26, 26};
        };
    }

    /** The part of it that words fit into: left, top, right, and bottom, of all of it. */
    float[] room() {
        return switch (this) {
            case CIRCLE -> new float[]{0.15F, 0.15F, 0.85F, 0.85F};
            case TRIANGLE -> new float[]{0.26F, 0.5F, 0.74F, 0.96F};
            case DIAMOND -> new float[]{0.25F, 0.25F, 0.75F, 0.75F};
            case PENTAGON -> new float[]{0.18F, 0.28F, 0.82F, 0.92F};
            case HEXAGON -> new float[]{0.16F, 0.1F, 0.84F, 0.9F};
            case STAR -> new float[]{0.29F, 0.36F, 0.71F, 0.74F};
            case HEART -> new float[]{0.16F, 0.2F, 0.84F, 0.66F};
            case BUBBLE -> new float[]{0.06F, 0.05F, 0.94F, 0.74F};
            case BLOCK -> new float[]{0.05F, 0.3F, 0.84F, 0.7F};
            default -> new float[]{0.06F, 0.06F, 0.94F, 0.94F};
        };
    }

    /** All places around it, clockwise, x and y after each other. */
    float[] outline(float wide, float high) {
        List<Float> at = new ArrayList<>();
        switch (this) {
            case CIRCLE -> {
                for (int i = 0; i < ROUND; i++) add(at, wide / 2 * (1 + (float) Math.sin(Math.PI * 2 * i / ROUND)), high / 2 * (1 - (float) Math.cos(Math.PI * 2 * i / ROUND)));
            }
            case ROUNDED -> round(at, 0, 0, wide, high, Math.min(wide, high) * 0.22F);
            case TRIANGLE -> all(at, wide, high, 0.5F, 0, 1, 1, 0, 1);
            case DIAMOND -> all(at, wide, high, 0.5F, 0, 1, 0.5F, 0.5F, 1, 0, 0.5F);
            case PENTAGON -> all(at, wide, high, 0.5F, 0, 1, 0.38F, 0.81F, 1, 0.19F, 1, 0, 0.38F);
            case HEXAGON -> all(at, wide, high, 0.25F, 0, 0.75F, 0, 1, 0.5F, 0.75F, 1, 0.25F, 1, 0, 0.5F);
            case STAR -> {
                // As wide and as high as its place, which a regular one isn't.
                for (int i = 0; i < 10; i++) {
                    double turn = Math.PI * i / 5, far = i % 2 == 0 ? 1 : 0.42;
                    add(at, wide * (0.5F + (float) (Math.sin(turn) * far) / 1.902F), high * (1 - (float) (Math.cos(turn) * far + 0.809) / 1.809F));
                }
            }
            case HEART -> heart(at, wide, high);
            case BUBBLE -> {
                float body = high * 0.8F, round = Math.min(wide, body) * 0.26F;
                List<Float> box = new ArrayList<>();
                round(box, 0, 0, wide, body, round);
                // The tip is on the left of its lower side, which goes from right to left.
                int corner = box.size() / 4;
                for (int i = 0; i < box.size(); i += 2) {
                    add(at, box.get(i), box.get(i + 1));
                    if (i + 2 != 2 * corner) continue;
                    add(at, wide * 0.42F, body);
                    add(at, wide * 0.2F, high);
                    add(at, wide * 0.24F, body);
                }
            }
            case BLOCK -> {
                float tip = Math.min(wide * 0.6F, high * 0.55F);
                all(at, 1, 1, 0, high * 0.26F, wide - tip, high * 0.26F, wide - tip, 0, wide, high / 2, wide - tip, high, wide - tip, high * 0.74F, 0, high * 0.74F);
            }
            default -> all(at, wide, high, 0, 0, 1, 0, 1, 1, 0, 1);
        }
        float[] places = new float[at.size()];
        for (int i = 0; i < places.length; i++) places[i] = at.get(i);
        return places;
    }

    private static void add(List<Float> at, float x, float y) {
        at.add(x);
        at.add(y);
    }

    private static void all(List<Float> at, float wide, float high, float... places) {
        for (int i = 0; i < places.length; i += 2) add(at, places[i] * wide, places[i + 1] * high);
    }

    /** From its corner at the top right on, with equally many places for each corner. */
    private static void round(List<Float> at, float x, float y, float wide, float high, float round) {
        int steps = 10;
        for (int corner = 0; corner < 4; corner++) {
            float middleX = corner < 2 ? x + wide - round : x + round, middleY = corner == 0 || corner == 3 ? y + round : y + high - round;
            for (int i = 0; i <= steps; i++) {
                double turn = Math.PI / 2 * (corner + (double) i / steps);
                add(at, middleX + (float) Math.sin(turn) * round, middleY - (float) Math.cos(turn) * round);
            }
        }
    }

    private static void heart(List<Float> at, float wide, float high) {
        for (int i = 0; i < ROUND; i++) {
            double turn = Math.PI * 2 * i / ROUND;
            double x = Math.pow(Math.sin(turn), 3), y = (13 * Math.cos(turn) - 5 * Math.cos(2 * turn) - 2 * Math.cos(3 * turn) - Math.cos(4 * turn)) / 16;
            // From its two round tops at about 0.745 down to its tip at -1.0625.
            add(at, wide / 2 * (1 + (float) x), high * (float) ((0.745 - y) / 1.8075));
        }
    }

    /** Which places make triangles that fill all of a shape, also one with dents. */
    static int[] fill(float[] at) {
        int count = at.length / 2;
        List<Integer> left = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int before = (i + count - 1) % count;
            if (Math.hypot(at[2 * i] - at[2 * before], at[2 * i + 1] - at[2 * before + 1]) > 1e-4) left.add(i);
        }
        List<Integer> all = new ArrayList<>();
        int tries = 0;
        for (int i = 0; left.size() > 3 && tries < left.size(); ) {
            int size = left.size(), a = left.get((i + size - 1) % size), b = left.get(i % size), c = left.get((i + 1) % size);
            boolean ear = cross(at, a, b, c) > 0;
            for (int k = 0; ear && k < size; k++) {
                int one = left.get(k);
                if (one != a && one != b && one != c && cross(at, a, b, one) >= 0 && cross(at, b, c, one) >= 0 && cross(at, c, a, one) >= 0) ear = false;
            }
            if (ear) {
                all.addAll(List.of(a, b, c));
                left.remove(i % size);
                tries = 0;
                i = left.isEmpty() ? 0 : i % left.size();
            } else {
                i = (i + 1) % size;
                tries++;
            }
        }
        if (left.size() == 3) all.addAll(left);
        return all.stream().mapToInt(one -> one).toArray();
    }

    /** More than 0 if the third place is on the right of the way from the first to the second one. */
    private static float cross(float[] at, int a, int b, int c) {
        return (at[2 * b] - at[2 * a]) * (at[2 * c + 1] - at[2 * a + 1]) - (at[2 * b + 1] - at[2 * a + 1]) * (at[2 * c] - at[2 * a]);
    }
}
