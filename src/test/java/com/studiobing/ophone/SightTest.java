package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.TestAccount;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Where players are in a photo, also after it was edited, and where their popups go. */
class SightTest {
    private static Bit.Tag tag(String name, double x, double y) {
        return new Bit.Tag(TestAccount.number(name), name, (float) x, (float) y);
    }

    @Test
    void places() {
        Vec3d eye = new Vec3d(100, 64, -20);
        for (float shape : new float[]{16 / 9F, 4 / 3F, 0.5625F, 3}) {
            Sight sight = new Sight(eye, new Matrix4f().lookAlong(new Vector3f(0, 0, 1), new Vector3f(0, 1, 0)), new Matrix4f().setPerspective((float) Math.toRadians(70), shape, 0.05F, 500), shape);
            assertArrayEquals(new float[]{0.5F, 0.5F}, sight.place(eye.add(0, 0, 10), 1, 0.75F), 1e-4F);
            assertNull(sight.place(eye.add(0, 0, -10), 1, 0.75F), "behind the camera");
            // Against the pixels that a photo really cuts out of the window.
            int high = 1200, wide = Math.round(high * shape);
            for (float crop : new float[]{1, 1.7F, 4}) {
                int[] part = Photos.part(wide, high, crop);
                for (Vec3d off : new Vec3d[]{new Vec3d(1, 0.5, 10), new Vec3d(-0.4, -0.7, 6), new Vec3d(-1, 1, 30), new Vec3d(0.1, 0, 3)}) {
                    double half = Math.tan(Math.toRadians(35));
                    // Looking south, west is on the right.
                    double x = wide / 2.0 * (1 - off.x / off.z / half / shape), y = high / 2.0 * (1 - off.y / off.z / half);
                    float[] at = sight.place(eye.add(off), crop, Photos.SHAPE);
                    assertEquals((x - part[0]) / part[2], at[0], 0.004, shape + " " + crop + " " + off);
                    assertEquals((y - part[1]) / part[3], at[1], 0.004, shape + " " + crop + " " + off);
                }
            }
        }
    }

    /** Whatever's done to a photo, a popup still points at the same player. */
    @Test
    void edits() {
        Random random = new Random(5);
        float[] to = new float[2], back = new float[2];
        for (int i = 0; i < 3000; i++) {
            Edit edit = new Edit();
            edit.turns = random.nextInt(4);
            edit.mirrored = random.nextBoolean();
            edit.lean = random.nextInt(3) == 0 ? 0 : random.nextFloat() * 80 - 40;
            edit.left = random.nextFloat() * 0.4F;
            edit.top = random.nextFloat() * 0.4F;
            edit.right = 1 - random.nextFloat() * 0.4F;
            edit.bottom = 1 - random.nextFloat() * 0.4F;
            float shape = 0.5F + random.nextFloat(), x = random.nextFloat(), y = random.nextFloat();
            edit.from(x, y, shape, back);
            edit.to(back[0], back[1], shape, to);
            assertEquals(x, to[0], 1e-3F);
            assertEquals(y, to[1], 1e-3F);
        }
        Facts.Fact fact = new Facts.Fact();
        fact.seen.addAll(List.of(tag("Alex", 0.25, 0.5), tag("Milo", 0.9, 0.5)));
        assertEquals(fact.seen, fact.tags());
        fact.edit = new Edit();
        assertEquals(fact.seen, fact.tags());
        fact.edit.mirrored = true;
        assertEquals(0.75F, fact.tags().getFirst().x(), 1e-5F);
        fact.edit.mirrored = false;
        fact.edit.right = 0.5F;
        assertEquals(List.of("Alex"), fact.tags().stream().map(Bit.Tag::name).toList(), "the other one was cut off");
        assertEquals(0.5F, fact.tags().getFirst().x(), 1e-5F);
        assertEquals(2, fact.seen.size(), "it can still be taken back");
        // Nobody stays in one place in a video.
        fact.seen.add(tag("Zuri", -1, -1));
        assertEquals(2, fact.tags().size());
    }

    private static final float X = Canvas.X, Y = 30, WIDE = Canvas.WIDTH, HIGH = 96;

    private static List<NameTags.Place> lay(List<Bit.Tag> tags) {
        return NameTags.lay(tags, name -> name.length() * 2.4F + 3.8F, X, Y, WIDE, HIGH);
    }

    private static void fine(NameTags.Place one) {
        assertTrue(one.left() >= X && one.left() + one.wide() <= X + WIDE && one.top() >= Y && one.top() + 6.9F <= Y + HIGH, "it stays on the photo: " + one);
        assertTrue(one.tipX() > one.left() + 2 && one.tipX() < one.left() + one.wide() - 2, "the arrow comes out of it: " + one);
        assertTrue(one.above() ? one.tipY() > one.top() + 6.9F : one.tipY() < one.top(), "the arrow is on the side of the player: " + one);
    }

    @Test
    void popups() {
        NameTags.Place alone = lay(List.of(tag("Milo", 0.5, 0.5))).getFirst();
        fine(alone);
        assertFalse(alone.above(), "below, so the face can be seen");
        assertEquals(X + WIDE / 2, alone.tipX(), 1e-3);
        assertEquals(Y + HIGH / 2, alone.tipY(), 1e-3);
        assertEquals(alone.tipX(), alone.left() + alone.wide() / 2, 1e-3, "in the middle");
        assertTrue(lay(List.of(tag("Milo", 0.5, 0.99))).getFirst().above(), "there's no room below");
        for (double x : new double[]{0, 0.02, 0.5, 0.97, 1}) for (double y : new double[]{0, 0.03, 0.5, 0.9, 0.97, 1}) fine(lay(List.of(tag("Sixteen_letters_", x, y))).getFirst());

        // Next to each other they'd cover each other in the usual place.
        List<NameTags.Place> two = lay(List.of(tag("AccidentalZuri", 0.4, 0.5), tag("Mr_Copper_Cat", 0.6, 0.5)));
        two.forEach(SightTest::fine);
        assertTrue(apart(two.getFirst(), two.getLast()), two.toString());
        List<NameTags.Place> three = lay(List.of(tag("AccidentalZuri", 0.3, 0.5), tag("Mr_Copper_Cat", 0.5, 0.52), tag("Milo", 0.7, 0.49)));
        for (int i = 0; i < 3; i++) for (int k = 0; k < i; k++) assertTrue(apart(three.get(i), three.get(k)), three.toString());
        List<Bit.Tag> many = new ArrayList<>();
        Random random = new Random(3);
        for (int i = 0; i < Bit.Tag.MOST; i++) many.add(tag("Player_" + i, random.nextFloat(), random.nextFloat()));
        lay(many).forEach(SightTest::fine);
        assertEquals(Bit.Tag.MOST, lay(many).size());
        assertEquals(0, lay(List.of(tag("Milo", -1, -1))).size());
    }

    private static boolean apart(NameTags.Place a, NameTags.Place b) {
        return a.left() + a.wide() <= b.left() || b.left() + b.wide() <= a.left() || a.top() + 6.9F <= b.top() || b.top() + 6.9F <= a.top();
    }

    /** A post shows less of a photo that's very tall or wide. */
    @Test
    void cutOff() {
        List<Bit.Tag> all = List.of(tag("Milo", 0.5, 0.5), tag("Alex", 0.1, 0.5), tag("Zuri", 0.75, 0.25));
        assertSame(all, NameTags.shown(all, 0.75F, 0.75F));
        List<Bit.Tag> some = NameTags.shown(all, 2, 1);
        assertEquals(List.of("Milo", "Zuri"), some.stream().map(Bit.Tag::name).toList());
        assertEquals(1, some.getLast().x(), 1e-5);
        assertEquals(0.25F, some.getLast().y(), 1e-5);
    }

    /** A photo says which server or world it's from. The ones from before only know the biome. */
    @Test
    void places_by_name() throws Exception {
        Path folder = Files.createTempDirectory("ophone-facts");
        Files.writeString(folder.resolve("photos.json"), "{\"photos\":{\"old.png\":{\"biome\":\"minecraft:plains\",\"dimension\":\"minecraft:overworld\",\"with\":[\"Kai\"],\"zoom\":1.0,\"albums\":[]},"
            + "\"odd.png\":{\"seen\":[null,{\"name\":\"Milo\"},{\"player\":\"" + TestAccount.number("Milo") + "\",\"name\":\"Milo\",\"x\":0.5,\"y\":0.25}]}},\"albums\":[]}");
        Facts facts = new Facts(folder);
        facts.read();
        Facts.Fact old = facts.of(folder.resolve("old.png"));
        assertNull(old.home);
        assertTrue(old.placed() && old.seen.isEmpty() && old.shape == Photos.SHAPE && old.place().toLowerCase().contains("plains"));
        assertEquals(List.of(tag("Milo", 0.5, 0.25)), facts.of(folder.resolve("odd.png")).seen);
        Facts.Fact fact = facts.mine(folder.resolve("new.png"));
        fact.home = "Rounds Server";
        fact.biome = "minecraft:plains";
        fact.dimension = "minecraft:the_nether";
        fact.seen.add(tag("Alex", 0.4, 0.6));
        assertEquals("Rounds Server", fact.place());
        assertTrue(fact.has("rounds") && fact.has("plains") && fact.has("nether"));
        facts.write();
        Facts again = new Facts(folder);
        again.read();
        assertEquals("Rounds Server", again.of(folder.resolve("new.png")).place());
        assertEquals(fact.seen, again.of(folder.resolve("new.png")).seen);
    }

    /** The app had another name first. Its place on the home screen, its switch, and the key to one's own posts come along. */
    @Test
    void renamed() throws Exception {
        Path folder = Files.createTempDirectory("ophone-renamed");
        Files.createDirectories(folder.resolve("ender/photos"));
        Files.writeString(folder.resolve("ender/keys.json"), "{\"secret\":\"mine\"}");
        assertEquals(folder.resolve("cubit"), Feed.folder(folder));
        assertEquals("{\"secret\":\"mine\"}", Files.readString(folder.resolve("cubit/keys.json")));
        assertFalse(Files.exists(folder.resolve("ender")));
        assertEquals(folder.resolve("cubit"), Feed.folder(folder), "only once");
        // Somebody went back to the older version in between: the newer ones count.
        Files.createDirectories(folder.resolve("ender"));
        assertEquals(folder.resolve("cubit"), Feed.folder(folder));
        assertTrue(Files.exists(folder.resolve("cubit/keys.json")));

        com.google.gson.Gson gson = new com.google.gson.Gson();
        assertEquals(App.CUBIT, gson.fromJson("\"ENDER\"", App.class));
        assertEquals(App.CUBIT, gson.fromJson(gson.toJson(App.CUBIT), App.class));
        assertEquals("\"CUBIT\"", gson.toJson(App.CUBIT));
        Look look = gson.fromJson("{\"ender\":true,\"enderNews\":false}", Look.class);
        assertTrue(look.cubit && !look.cubitNews);
        look = gson.fromJson(gson.toJson(look), Look.class);
        assertTrue(look.cubit && !look.cubitNews);
        assertTrue(new Look().cubitNews);
        assertEquals("post", Feed.linked("Ender post by Alex #" + "A".repeat(43))[2]);
        assertEquals("live", Feed.linked("Cubit live by Alex #" + "A".repeat(43))[2]);
    }
}
