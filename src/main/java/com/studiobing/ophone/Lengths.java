package com.studiobing.ophone;

import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Everything that has been measured, by where it is in the world, so it stays there however the player walks around. It's only for this player and this
 * visit: it isn't saved, and it's gone in another world. Every step can be taken back, as a list from before is never changed.
 */
final class Lengths {
    /** Two places that are closer than this are the same one. */
    static final double SAME = 0.01;
    private static final int MOST = 120;

    sealed interface Mark permits Line, Area {
        Vec3d middle();
    }

    record Line(Vec3d from, Vec3d to) implements Mark {
        double length() {
            return from.distanceTo(to);
        }

        @Override
        public Vec3d middle() {
            return from.lerp(to, 0.5);
        }
    }

    /** A rectangle, by its corners one after another. */
    record Area(Vec3d a, Vec3d b, Vec3d c, Vec3d d) implements Mark {
        double wide() {
            return a.distanceTo(b);
        }

        double high() {
            return b.distanceTo(c);
        }

        double size() {
            return wide() * high();
        }

        double across() {
            return a.distanceTo(c);
        }

        List<Vec3d> corners() {
            return List.of(a, b, c, d);
        }

        @Override
        public Vec3d middle() {
            return a.lerp(c, 0.5);
        }

        /** Whether it's the same one, whichever corner comes first. */
        boolean like(Area other) {
            return corners().stream().allMatch(one -> other.corners().stream().anyMatch(two -> same(one, two)));
        }
    }

    private record State(List<Mark> marks, @Nullable Vec3d start) {
    }

    private static final State NOTHING = new State(List.of(), null);
    private State now = NOTHING;
    private final Deque<State> before = new ArrayDeque<>();
    private WeakReference<ClientWorld> world = new WeakReference<>(null);

    static boolean same(Vec3d a, Vec3d b) {
        return a.squaredDistanceTo(b) < SAME * SAME;
    }

    /** Which world the player is in. Nothing that was measured in another one is in there. */
    void in(@Nullable ClientWorld world) {
        if (this.world.get() == world) return;
        this.world = new WeakReference<>(world);
        forget();
    }

    List<Mark> marks() {
        return now.marks;
    }

    /** Where a line has begun that isn't done yet. */
    @Nullable Vec3d start() {
        return now.start;
    }

    boolean empty() {
        return now.marks.isEmpty() && now.start == null;
    }

    private void step(State next) {
        before.push(now);
        if (before.size() > 4 * MOST) before.removeLast();
        now = next;
    }

    /** @return whether that was anything, as a line has to go somewhere else than where it began */
    boolean add(Vec3d at) {
        Vec3d start = now.start;
        if (start == null) {
            if (now.marks.size() >= MOST) return false;
            step(new State(now.marks, at));
            return true;
        }
        if (same(start, at)) return false;
        List<Mark> all = new ArrayList<>(now.marks);
        join(all, new Line(start, at));
        step(new State(List.copyOf(all), null));
        return true;
    }

    /** One that was found by itself. */
    boolean add(Area area) {
        if (now.marks.size() >= MOST || has(area)) return false;
        List<Mark> all = new ArrayList<>(now.marks);
        all.add(area);
        step(new State(List.copyOf(all), null));
        return true;
    }

    boolean has(Area area) {
        return now.marks.stream().anyMatch(one -> one instanceof Area other && other.like(area));
    }

    /** Four lines around something with four equal corners are a rectangle from then on. */
    private static void join(List<Mark> all, Line last) {
        for (Mark second : all) {
            if (!(second instanceof Line b)) continue;
            Vec3d c = end(b, last.to);
            if (c == null || !square(last.from, last.to, c)) continue;
            Vec3d d = last.from.add(c).subtract(last.to);
            Line third = find(all, c, d), fourth = find(all, d, last.from);
            if (third == null || fourth == null) continue;
            all.removeAll(List.of(b, third, fourth));
            all.add(new Area(last.from, last.to, c, d));
            return;
        }
        all.add(last);
    }

    /** The other end of it, if one of them is there. */
    private static @Nullable Vec3d end(Line line, Vec3d at) {
        return same(line.from, at) ? line.to : same(line.to, at) ? line.from : null;
    }

    private static @Nullable Line find(List<Mark> all, Vec3d from, Vec3d to) {
        for (Mark one : all) if (one instanceof Line line && end(line, from) instanceof Vec3d other && same(other, to)) return line;
        return null;
    }

    private static boolean square(Vec3d a, Vec3d corner, Vec3d b) {
        return Math.abs(a.subtract(corner).normalize().dotProduct(b.subtract(corner).normalize())) < 0.01;
    }

    /** Whether there's a step to take back. */
    boolean changed() {
        return !before.isEmpty();
    }

    boolean undo() {
        if (before.isEmpty()) return false;
        now = before.pop();
        return true;
    }

    /** Also that can be taken back. */
    void clear() {
        if (!empty()) step(NOTHING);
    }

    void forget() {
        before.clear();
        now = NOTHING;
    }

    /** All places that something begins or ends at. */
    List<Vec3d> points() {
        List<Vec3d> all = new ArrayList<>();
        for (Mark mark : now.marks) {
            if (mark instanceof Line line) {
                all.add(line.from);
                all.add(line.to);
            } else if (mark instanceof Area area) all.addAll(area.corners());
        }
        return all;
    }

    // ---------------------------------------------------------------- blocks

    /**
     * How many blocks there are from one place to another along an axis, with the ones at both ends. From the middle of one to the middle of another
     * they're one more than the distance, and from edge to edge they're as many.
     */
    static int blocks(double from, double to) {
        return Math.max(1, (int) Math.ceil(Math.max(from, to) - SAME) - (int) Math.floor(Math.min(from, to) + SAME));
    }

    static int blocks(Vec3d from, Vec3d to, Direction.Axis axis) {
        return blocks(from.getComponentAlongAxis(axis), to.getComponentAlongAxis(axis));
    }

    /** Which way a line goes that's straight along the blocks, or null for any other one. */
    static Direction.@Nullable Axis straight(Vec3d from, Vec3d to) {
        Direction.Axis along = null;
        for (Direction.Axis axis : Direction.Axis.values()) {
            if (Math.abs(to.getComponentAlongAxis(axis) - from.getComponentAlongAxis(axis)) < SAME) continue;
            if (along != null) return null;
            along = axis;
        }
        return along;
    }
}
