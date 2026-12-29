package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What's counted as moving and what isn't, what becomes of it, and what it looks like. */
class FitnessTest {
    /** A number for the chunk, like the game's own. */
    private static long place(Fitness.Body body) {
        return (long) Math.floor(body.x / 16) & 0xFFFFFFFFL | (long) Math.floor(body.z / 16) << 32;
    }

    /** Somebody who moves without a game. */
    private static final class Mover {
        final List<String> news = new ArrayList<>();
        final Fitness.Body body = new Fitness.Body();
        final Fitness fitness;
        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 15, 0);

        Mover(Path file) {
            fitness = new Fitness(file, new Fitness.News() {
                @Override
                public void closed(Fitness.Ring ring, boolean all) {
                    news.add(all ? "all" : ring.name());
                }

                @Override
                public void earned(Award award) {
                    news.add("award " + award);
                }
            });
            fitness.clock = () -> now;
            body.self = body.world = "somebody";
            body.ground = true;
            body.y = 64;
            tick();
        }

        void tick() {
            body.chunk = place(body);
            fitness.count(body);
        }

        /** This far in every tick. */
        void go(int ticks, double x, double y, double z) {
            body.speed = Math.sqrt(x * x + y * y + z * z);
            for (int i = 0; i < ticks; i++) {
                body.x += x;
                body.y += y;
                body.z += z;
                tick();
            }
        }

        float far(Fitness.Kind kind) {
            return fitness.today().kinds[kind.ordinal()];
        }
    }

    @Test
    void counts() throws Exception {
        Mover m = new Mover(Files.createTempDirectory("fitness").resolve("fitness.json"));
        m.go(1000, 0.2, 0, 0);
        assertEquals(200, m.far(Fitness.Kind.WALK), 0.1);
        assertEquals(266, m.fitness.steps(), 1);
        assertEquals(10, m.fitness.today().total(Fitness.Ring.MOVE), 0.1);
        assertEquals(13, m.fitness.today().total(Fitness.Ring.EXPLORE), "200 blocks are 13 chunks");
        assertEquals(200, m.fitness.today().blocks[15], 0.1, "in the hour that it is");

        // Somewhere else all at once.
        m.body.x += 300;
        m.tick();
        m.body.y += 20;
        m.tick();
        m.body.world = "another world";
        m.body.x += 1;
        m.tick();
        m.body.self = "somebody else";
        m.body.x -= 1;
        m.tick();
        assertEquals(200, m.far(Fitness.Kind.WALK), 0.1, "that's no walking");
        assertEquals(0, m.far(Fitness.Kind.FALL));

        m.body.sprints = true;
        m.go(100, 0, 0, 0.28);
        assertEquals(28, m.far(Fitness.Kind.SPRINT), 0.3);
        m.body.sprints = false;
        m.body.ghost = true;
        m.go(100, 0, 0, 0.5);
        m.body.ghost = false;
        m.tick();
        m.body.flies = true;
        m.body.ground = false;
        m.go(100, 0, 0, 0.5);
        m.body.flies = false;
        assertEquals(200, m.far(Fitness.Kind.WALK), 0.6, "neither through walls nor in the air");

        m.body.swims = m.body.wet = true;
        m.go(100, 0.2, 0, 0);
        assertEquals(20, m.far(Fitness.Kind.SWIM), 0.1);
        m.body.swims = m.body.wet = false;
        m.body.glides = true;
        m.go(100, 1.6, -0.3, 0);
        assertEquals(163, m.far(Fitness.Kind.GLIDE), 1);
        m.body.glides = false;
        m.body.climbs = true;
        m.go(50, 0, 0.12, 0);
        m.go(50, 0, -0.12, 0);
        assertEquals(6, m.far(Fitness.Kind.CLIMB), 0.1, "only up");
        m.body.climbs = false;
        m.body.boats = true;
        m.go(100, 0.4, 0, 0);
        m.body.boats = false;
        m.body.rides = true;
        m.go(100, 0.5, 0, 0);
        m.body.rides = false;
        assertEquals(40, m.far(Fitness.Kind.BOAT), 0.1);
        assertEquals(50, m.far(Fitness.Kind.RIDE), 0.1);

        // A jump, and then a fall.
        m.body.ground = true;
        m.go(1, 0, 0, 0);
        m.body.ground = false;
        m.go(3, 0, 0.41, 0);
        m.go(3, 0, -0.41, 0);
        m.body.ground = true;
        m.go(1, 0, 0, 0);
        assertEquals(0, m.far(Fitness.Kind.FALL));
        m.body.ground = false;
        m.go(20, 0, -0.5, 0);
        m.body.ground = true;
        m.go(1, 0, 0, 0);
        assertEquals(10, m.far(Fitness.Kind.FALL), 0.1);
        assertTrue(m.news.isEmpty(), "nothing has been reached yet: " + m.news);
    }

    @Test
    void days() throws Exception {
        Path file = Files.createTempDirectory("fitness").resolve("fitness.json");
        Mover m = new Mover(file);
        for (int day = 0; day < 8; day++) {
            m.body.sprints = true;
            m.go(20 * 60 * 40, 0.28, 0, 0);
            assertTrue(m.fitness.today().closed(), "after 40 minutes: " + java.util.Arrays.toString(m.fitness.rings()));
            m.now = m.now.plusDays(1);
            m.go(20, 0, 0, 0);
            assertEquals(0, m.fitness.steps(), "a new day");
        }
        assertEquals(8, m.fitness.streak(null));
        assertEquals(8, m.news.stream().filter(one -> one.equals("all")).count(), "once a day: " + m.news);
        assertEquals(1, m.news.stream().filter(one -> one.equals("award WEEK")).count());
        assertTrue(m.news.contains("award MARATHON"));
        assertTrue(m.news.contains("award RINGS"));
        assertEquals(40, m.fitness.day(LocalDate.of(2026, 12, 29)).total(Fitness.Ring.EXERCISE), 1);
        assertNull(m.fitness.day(LocalDate.of(2026, 12, 1)));

        // The same after a break, also for the chunks of today.
        m.go(500, 0.28, 0, 0);
        float chunks = m.fitness.today().total(Fitness.Ring.EXPLORE);
        m.fitness.goal(Fitness.Ring.MOVE, 550);
        m.fitness.enter("");
        Chores.finish();
        assertTrue(Files.size(file) < 6000, "days are short: " + Files.size(file));
        Fitness.News none = new Fitness.News() {
            @Override
            public void closed(Fitness.Ring ring, boolean all) {
            }

            @Override
            public void earned(Award award) {
                throw new AssertionError(award + " again");
            }
        };
        LocalDateTime then = m.now;
        Fitness again = new Fitness(file, none);
        again.clock = () -> then;
        again.count(m.body);
        assertEquals(550, again.goal(Fitness.Ring.MOVE));
        assertEquals(m.fitness.steps(), again.steps(), 1);
        assertEquals(8, again.streak(null));
        assertEquals(m.fitness.total(Fitness.Kind.SPRINT), again.total(Fitness.Kind.SPRINT), 0.1);
        again.enter("");
        for (int i = 0; i < 500; i++) {
            m.body.x -= 0.28;
            m.body.chunk = place(m.body);
            again.count(m.body);
        }
        assertEquals(chunks, again.today().total(Fitness.Ring.EXPLORE), "the same way back is nothing new");

        Files.writeString(file, "{\"days\": {\"nonsense\": \"1,2|3\", \"2026-12-28\": \"400,30,x|0=NaN,99=4,=,3=\", \"2026-12-27\": null}, \"goals\": [1]}");
        Fitness odd = new Fitness(file, none);
        odd.clock = () -> then;
        odd.count(m.body);
        assertEquals(400, odd.goal(Fitness.Ring.MOVE));
        assertNotNull(odd.day(LocalDate.of(2026, 12, 28)));
        assertNull(odd.day(LocalDate.of(2026, 12, 27)));
    }

    /** What it costs in every tick, with a lot of room for a slow computer. */
    @Test
    void fast() throws Exception {
        Mover m = new Mover(Files.createTempDirectory("fitness").resolve("fitness.json"));
        m.go(200_000, 0.2, 0, 0);
        long start = System.nanoTime();
        m.go(200_000, 0.2, 0, 0);
        double each = (System.nanoTime() - start) / 200_000.0 / 1000;
        System.out.println("DEBUG one tick of fitness takes " + each + " microseconds");
        assertTrue(each < 20);
    }

    /** Some weeks of somebody who plays most evenings. */
    static void fill(Phone phone, float today) {
        Fitness fitness = phone.fitness;
        Random random = new Random(5);
        LocalDate date = LocalDate.now();
        for (int back = 60; back >= 0; back--) {
            FitnessDay day = back == 0 ? fitness.today() : new FitnessDay(date.minusDays(back), new int[]{400, 30, 100});
            float strong = back == 0 ? today : back < 8 ? 1.15F + random.nextFloat() * 0.4F : 0.35F + random.nextFloat() * 0.95F;
            if (back > 8 && random.nextInt(5) == 0) continue;
            int from = 15 + random.nextInt(3);
            float all = 0;
            float[] much = new float[24];
            for (int hour = from; hour < 23; hour++) all += much[hour] = 0.3F + random.nextFloat();
            if (random.nextInt(2) == 0) all += much[9] = 0.6F;
            for (int hour = 0; hour < 24; hour++) {
                float part = much[hour] / all * strong;
                day.rings[0][hour] = part * 430;
                day.rings[1][hour] = Math.round(part * 33);
                day.rings[2][hour] = Math.round(part * 104);
                day.steps[hour] = part * 6100;
                day.blocks[hour] = part * 5900;
            }
            day.kinds[0] = 1204 * strong;
            day.kinds[1] = 3480 * strong;
            day.kinds[2] = 210 * strong;
            day.kinds[4] = 64 * strong;
            day.kinds[6] = 480 * strong;
            day.deeds[0] = 640 * strong;
            day.deeds[1] = 210 * strong;
            day.deeds[2] = 45 * strong;
            if (back > 0) put(fitness, day);
        }
    }

    @SuppressWarnings("unchecked")
    private static void put(Fitness fitness, FitnessDay day) {
        try {
            var field = Fitness.class.getDeclaredField("read");
            field.setAccessible(true);
            ((java.util.Map<LocalDate, FitnessDay>) field.get(fitness)).put(day.date, day);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void earn(Fitness fitness, Award... awards) throws Exception {
        var earn = Fitness.class.getDeclaredMethod("earn", Award.class);
        earn.setAccessible(true);
        for (Award award : awards) earn.invoke(fitness, award);
    }

    @Test
    void app() throws Exception {
        Shots shots = new Shots("fitness");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        phone.look().dark = false;
        phone.open(App.FITNESS);
        finger.pause(1700);
        shots.take("nothing yet");
        phone.home();
        finger.pause(300);
        fill(phone, 0.78F);
        earn(phone.fitness, Award.RINGS, Award.WEEK, Award.ELYTRA, Award.NETHER, Award.STEPS, Award.MARATHON, Award.MINER);
        phone.notices.clear();
        phone.open(App.FITNESS);
        finger.pause(600);
        shots.take("growing");
        finger.pause(1200);
        shots.take("summary");
        shots.large("summary");
        finger.drag(40, 130, 40, 60, 0);
        shots.take("summary down");
        finger.drag(40, 60, 40, 150, 0);
        finger.drag(40, 60, 40, 150, 0);
        finger.click(30, 50);
        finger.pause(1700);
        shots.take("day");
        shots.large("day");
        finger.drag(40, 130, 40, 50, 0);
        shots.take("day down");
        finger.drag(40, 140, 40, 20, 0);
        shots.take("day end");
        finger.click(30, 143);
        finger.pause(500);
        shots.take("goals");
        int before = phone.fitness.goal(Fitness.Ring.MOVE);
        finger.click(Rows.RIGHT - 9.5F, 89);
        assertEquals(before + 10, phone.fitness.goal(Fitness.Ring.MOVE));
        finger.click(Rows.LEFT + 9.5F, 89);
        assertEquals(before, phone.fitness.goal(Fitness.Ring.MOVE));
        finger.rightClick();
        finger.pause(400);

        // Another week, and one of its days.
        finger.drag(20, 34, 60, 34, 0);
        finger.pause(500);
        finger.click(Canvas.MIDDLE, 34);
        finger.pause(1500);
        shots.take("last week");
        finger.pull(20, 34, 45, 34);
        shots.take("weeks moving");
        finger.release(22, 34);
        finger.rightClick();
        finger.pause(500);
        finger.drag(40, 140, 40, 20, 0);
        finger.click(40, 125);
        finger.pause(500);
        shots.take("awards");
        shots.large("awards");
        finger.drag(40, 140, 40, 20, 0);
        shots.take("awards end");
        phone.open(App.FITNESS, FitnessPage.AWARD + "WEEK");
        finger.pause(4500);
        shots.take("medal");
        shots.large("medal");
        finger.pull(30, 66, 42, 66);
        shots.take("medal turned");
        finger.release(42, 66);
        phone.open(App.FITNESS, FitnessPage.AWARD + "SAILOR");
        finger.pause(4500);
        shots.take("not earned");
        shots.close();
    }

    @Test
    void party() throws Exception {
        Shots shots = new Shots("fitness-party");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        fill(phone, 1.2F);
        phone.open(App.FITNESS);
        finger.pause(1700);
        shots.take("closed");
        phone.fitness.party = true;
        finger.pause(700);
        shots.take("0.8");
        finger.pause(400);
        shots.take("1.3");
        shots.large("party");
        finger.pause(500);
        shots.take("2");
        finger.pause(700);
        shots.take("2.8");
        finger.pause(3000);
        phone.home();
        finger.pause(400);
        // On the lock screen and on the home screen.
        phone.look().widgets = new ArrayList<>(List.of(LockWidget.RINGS, LockWidget.STEPS));
        finger.lock();
        finger.pause(300);
        shots.take("lock");
        shots.large("lock");
        finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
        Layout layout = phone.home.layout();
        layout.pages.getFirst().removeIf(one -> one.widget != null);
        layout.pages.getFirst().add(Layout.Item.of(Layout.Widget.FITNESS, false).at(0, 0));
        finger.pause(500);
        shots.take("widget");
        layout.pages.getFirst().removeIf(one -> one.widget != null);
        layout.pages.getFirst().add(Layout.Item.of(Layout.Widget.FITNESS, true).at(0, 0));
        finger.pause(500);
        shots.take("large widget");
        shots.large("widget");
        shots.close();
    }

    /** Every amount from nothing to far too much, large and small. */
    @Test
    void rings() throws Exception {
        if (System.getProperty("pictures") == null) return;
        Shots shots = new Shots("fitness-rings");
        float[][] all = {{0, 0, 0}, {0.03F, 0.2F, 0.5F}, {0.8F, 0.9F, 0.97F}, {1, 1.02F, 1.1F}, {1.4F, 1.75F, 1.98F}, {2.3F, 3.1F, 0.6F}};
        var image = Studio.draw(Finger.WIDTH / 2, Finger.HEIGHT / 2, 2, 0xFF000000, context -> {
            Canvas c = new Canvas(new Paint(context, Pose.close(Finger.WIDTH, Finger.HEIGHT)), null);
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
            for (int i = 0; i < all.length; i++) Rings.draw(c, 21 + i % 2 * 36, 24 + i / 2 * 36, 17, all[i]);
            for (int i = 0; i < all.length; i++) Rings.draw(c, 9 + i * 12, 122, 4, all[i]);
            for (int i = 0; i < all.length; i++) Rings.plain(c, 9 + i * 12, 138, 4.8F, all[i], Canvas.WHITE);
            c.paint.finish();
        });
        Studio.save(image, new java.io.File(System.getProperty("pictures"), "fitness-rings.png"));
        shots.close();
    }
}
