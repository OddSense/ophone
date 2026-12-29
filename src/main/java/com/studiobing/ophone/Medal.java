package com.studiobing.ophone;

/** An award to look at: metal around enamel with a symbol on it, which can be turned around like a coin. */
final class Medal {
    private static final int POINTS = 60;
    private static final float[] XS = new float[POINTS], YS = new float[POINTS];

    private Medal() {
    }

    /** How many sides it has, or 0 for a round one. */
    private static int sides(Award award) {
        return switch (award.ordinal() % 4) {
            case 1 -> 6;
            case 2 -> 8;
            case 3 -> 5;
            default -> 0;
        };
    }

    /**
     * @param turn how far it's turned, in whole turns
     * @param got  whether it's been earned, as the others are only gray
     */
    static void draw(Canvas c, Award award, float x, float y, float radius, float turn, boolean got) {
        double angle = Math.PI * 2 * turn;
        float wide = (float) Math.cos(angle), side = (float) Math.sin(angle), thick = radius * 0.12F * side;
        boolean back = wide < 0;
        float squash = Math.max(0.02F, Math.abs(wide));
        int sides = sides(award);
        // The light stays where it is while the metal turns.
        float light = 0.5F + 0.5F * (float) Math.cos(angle * 2);
        int bright = got ? Canvas.mix(0xFFFFE9A8, Canvas.WHITE, light * 0.6F) : 0xFF4A4A4E, dull = got ? Canvas.mix(0xFFB07818, 0xFF8A5A10, light) : 0xFF2C2C2F;
        // Its edge, which is only there while it's turned.
        int edge = got ? 0xFF7A4E0C : 0xFF1E1E20;
        int layers = Math.clamp(Math.round(Math.abs(thick) * 5), 1, 14);
        for (int i = layers; i > 0; i--) face(c, x - thick * i / layers, y, radius, squash, sides, edge, Canvas.mix(edge, Canvas.BLACK, 0.4F));
        face(c, x, y, radius, squash, sides, bright, dull);
        face(c, x, y, radius * 0.9F, squash, sides, dull, bright);
        if (back) {
            face(c, x, y, radius * 0.84F, squash, sides, Canvas.mix(bright, dull, 0.45F), dull);
            return;
        }
        int above = got ? award.above : 0xFF2E2E31, below = got ? award.below : 0xFF1F1F22;
        face(c, x, y, radius * 0.84F, squash, sides, Canvas.mix(below, Canvas.BLACK, 0.25F), below);
        face(c, x, y + radius * 0.02F, radius * 0.79F, squash, sides, above, below);
        float size = radius * 0.86F;
        if (award == Award.RINGS) {
            rings(c, x, y, radius * 0.54F, squash, got);
            return;
        }
        if (got) c.mark(award.mark, x - size * squash / 2, y - size / 2 + radius * 0.05F, size * squash, size, 0x48000000);
        c.mark(award.mark, x - size * squash / 2, y - size / 2, size * squash, size, got ? Canvas.WHITE : 0xFF58585C);
    }

    /** The one for all three rings has them on it. */
    private static void rings(Canvas c, float x, float y, float radius, float squash, boolean got) {
        for (int i = 0; i < 3; i++) {
            float middle = radius * (1 - i * 0.31F), before = 0, was = 0;
            for (int k = 0; k <= 32; k++) {
                double angle = Math.PI * 2 * k / 32;
                float px = x + (float) Math.sin(angle) * middle * squash, py = y - (float) Math.cos(angle) * middle;
                if (k > 0) c.line(before, was, px, py, radius * 0.23F, got ? Fitness.Ring.values()[i].to : 0xFF58585C);
                before = px;
                was = py;
            }
        }
    }

    private static void face(Canvas c, float x, float y, float radius, float squash, int sides, int above, int below) {
        for (int i = 0; i < POINTS; i++) {
            double angle = Math.PI * 2 * i / POINTS;
            float far = radius;
            if (sides > 0) {
                double part = Math.PI * 2 / sides, from = Math.floorMod((int) Math.round(angle / Math.PI * 180000), (int) Math.round(part / Math.PI * 180000)) / 180000.0 * Math.PI - part / 2;
                // Between a shape with corners and a round one, so its corners are soft.
                double corner = Math.cos(part / 2) / Math.cos(from);
                far *= (float) (1.04 * corner * 0.72 + 0.28);
            }
            XS[i] = x + (float) Math.sin(angle) * far * squash;
            YS[i] = y - (float) Math.cos(angle) * far;
        }
        c.shape(XS, YS, above, below);
    }
}
