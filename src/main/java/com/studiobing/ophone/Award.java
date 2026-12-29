package com.studiobing.ophone;

import java.util.function.ToDoubleFunction;

/** What there's a medal for. Each one can only be earned once. */
enum Award {
    RINGS(0xFF34343A, 0xFF0C0C0E, Canvas.Mark.CIRCLE, f -> Math.min(1, f.today().closed() ? 1 : 0)),
    WEEK(0xFFFFB020, 0xFFFF5A2A, Canvas.Mark.FLAME, f -> f.streak(null) / 7.0),
    MONTH(0xFF9B6BFF, 0xFF4B3BE0, Canvas.Mark.CALENDAR, f -> f.streak(null) / 30.0),
    DOUBLE(0xFFFF5A7A, 0xFFD0003C, Canvas.Mark.BOLT, f -> f.today().part(Fitness.Ring.MOVE) / 2),
    HOUR(0xFFB8FF00, 0xFF2FB800, Canvas.Mark.STOPWATCH, f -> f.today().total(Fitness.Ring.EXERCISE) / 60),
    STEPS(0xFFB79CFF, 0xFF6A4BE8, Canvas.Mark.STEPS, f -> f.steps() / 10_000.0),
    MARATHON(0xFFFFD54A, 0xFFE58A00, Canvas.Mark.WALK, f -> (f.total(Fitness.Kind.WALK) + f.total(Fitness.Kind.SPRINT)) / 42_195),
    EXPLORER(0xFF00FAD0, 0xFF0090D8, Canvas.Mark.MAP, f -> f.chunks() / 1000),
    ELYTRA(0xFFCFD8E6, 0xFF7C8CA8, Canvas.Mark.ROCKET, f -> f.total(Fitness.Kind.GLIDE) / 1000),
    SWIMMER(0xFF5AC8FA, 0xFF0A6AD8, Canvas.Mark.DROP, f -> f.total(Fitness.Kind.SWIM) / 1000),
    CLIMBER(0xFF8BD66A, 0xFF2E7D46, Canvas.Mark.UP, f -> f.total(Fitness.Kind.CLIMB) / 500),
    RIDER(0xFFD9A066, 0xFF8A5630, Canvas.Mark.SPEED, f -> f.total(Fitness.Kind.RIDE) / 5000),
    SAILOR(0xFF6FD3C8, 0xFF1C7A86, Canvas.Mark.COMPASS, f -> f.total(Fitness.Kind.BOAT) / 5000),
    MINER(0xFFA8B0BA, 0xFF565F6B, Canvas.Mark.PICKAXE, f -> f.total(Fitness.MINED) / 1000),
    BUILDER(0xFFFFA45C, 0xFFC8481E, Canvas.Mark.HOUSE, f -> f.total(Fitness.PLACED) / 1000),
    FIGHTER(0xFFFF6B5E, 0xFFA31621, Canvas.Mark.SWORD, f -> f.total(Fitness.HITS) / 500),
    NETHER(0xFFFF7A2E, 0xFF8E1010, Canvas.Mark.FLAME, f -> 0),
    END(0xFFE8E6A8, 0xFF6B5A9E, Canvas.Mark.STAR, f -> 0);

    /** The enamel, from the top to the bottom. */
    final int above, below;
    final Canvas.Mark mark;
    private final ToDoubleFunction<Fitness> part;

    Award(int above, int below, Canvas.Mark mark, ToDoubleFunction<Fitness> part) {
        this.above = above;
        this.below = below;
        this.mark = mark;
        this.part = part;
    }

    /** How much of it is done, where 1 is enough. */
    double part(Fitness fitness) {
        return part.applyAsDouble(fitness);
    }

    /** Whether there's anything to show before it's done. */
    boolean grows() {
        return this != RINGS && this != NETHER && this != END;
    }

    String title() {
        return Canvas.say("award." + name().toLowerCase(java.util.Locale.ROOT));
    }

    /** What it's for. */
    String about() {
        return Canvas.say("award." + name().toLowerCase(java.util.Locale.ROOT) + ".about");
    }
}
