package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A video that's put together from two others and a photo, from the empty app to the finished file. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class ClipsTest {
    /** A tap on the row at the bottom, by what's written there. */
    private static void tool(Finger finger, int at, int count) throws Exception {
        float first = Math.max(Canvas.X + 2, Canvas.MIDDLE - count * 13.6F / 2);
        finger.click(first + (at + 0.5) * 13.6, 144);
        finger.pause(350);
    }

    @Test
    void clips() throws Exception {
        Shots shots = LibraryTest.prepared("clips");
        try {
            clips(shots);
        } finally {
            shots.close();
        }
    }

    private static void clips(Shots shots) throws Exception {
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        finger.icon(App.CLIPS);
        ClipsPage page = (ClipsPage) phone.page();
        finger.pause(500);
        shots.take("empty");
        finger.click(39, 45);
        finger.pause(500);
        Grid grid = (Grid) LibraryTest.get(page, "grid");
        List<Path> videos = phone.photos.all().stream().filter(Photos::video).toList();
        Path still = phone.photos.all().get(2);
        for (Path one : List.of(videos.get(0), still)) {
            float[] place = grid.place(one);
            finger.click(place[0] + 5, place[1] + 5);
        }
        finger.pause(300);
        shots.take("choosing");
        shots.large("choosing");
        finger.click(39, 147);
        finger.pause(300);
        shots.take("only videos");
        float[] place = grid.place(videos.get(1));
        finger.click(place[0] + 5, place[1] + 5);
        finger.close();
        finger.click(66, 19.6);
        finger.pause(900);
        Cutting cutting = (Cutting) LibraryTest.get(page, "cutting");
        Montage montage = cutting.montage;
        assertEquals(3, montage.pieces.size());
        assertEquals(4 + 3 + 2, montage.seconds(), 0.15);
        shots.take("editor");
        shots.large("editor");

        // Playing.
        finger.click(39, 96.6);
        finger.pause(1500);
        assertTrue(cutting.playing());
        assertTrue(cutting.position() > 0.5, "" + cutting.position());
        shots.take("playing");
        finger.click(39, 96.6);
        finger.close();
        assertFalse(cutting.playing());

        // Pulling the lines along, and cutting where the mark is.
        finger.pull(50, 113, 41, 113);
        finger.release(41, 113);
        double at = cutting.position();
        tool(finger, 0, 5);
        assertEquals(4, montage.pieces.size());
        assertEquals(9, montage.seconds(), 0.15);
        shots.take("split");
        finger.click(45, 113);
        finger.pause(300);
        assertEquals(montage.pieces.get(1), cutting.chosen);
        shots.take("chosen");
        shots.large("chosen");
        double before = montage.pieces.get(1).seconds();
        float right = (float) (39 + (4 - at) * 9);
        finger.pull(right + 1, 113, right - 6, 113);
        shots.take("shorter");
        finger.release(right - 6, 113);
        finger.pause(300);
        assertEquals(before - 7 / 9.0, montage.pieces.get(1).seconds(), 0.15);
        tool(finger, 1, 9);
        shots.take("speed");
        finger.pull(39, 127, 51.5, 127);
        finger.release(51.5, 127);
        finger.pause(200);
        assertEquals(2, montage.pieces.get(1).speed, 0.01);
        shots.take("faster");
        shots.large("speed");
        finger.click(67, 108);
        finger.pause(400);
        tool(finger, 3, 9);
        finger.pause(500);
        shots.take("filters");
        finger.click(39, 122);
        finger.pause(300);
        shots.take("with a filter");
        shots.large("filters");
        assertTrue(montage.pieces.get(1).grade.filter != Grade.Filter.ORIGINAL);
        finger.click(67, 108);
        finger.pause(400);

        // Closer, with the slider, with the wheel around a place, and pulled along.
        Montage.Piece close = montage.pieces.get(1);
        tool(finger, 4, 9);
        shots.take("zoom");
        finger.pull(14, 127, 31.5, 127);
        finger.release(31.5, 127);
        finger.pause(200);
        assertEquals(2, close.zoom, 0.01);
        assertEquals(0.5F, close.atX, 0.001F);
        shots.take("closer");
        shots.large("zoom");
        finger.pull(39, 60, 47, 55);
        finger.release(47, 55);
        finger.pause(200);
        assertTrue(close.atX < 0.45F && close.atY > 0.5F, close.atX + ", " + close.atY);
        shots.take("moved");
        // The place under the mouse stays there, and there's never an edge.
        finger.scroll(24, 60, 3);
        assertEquals(2 * Math.pow(1.1, 3), close.zoom, 0.02);
        finger.pull(30, 60, 60, 60);
        finger.release(60, 60);
        finger.pull(30, 60, 60, 60);
        finger.release(60, 60);
        assertEquals(1 / close.zoom / 2, close.atX, 0.02);
        shots.take("at the edge");
        double begins = montage.start(1);
        finger.click(39, 143);
        finger.pause(700);
        assertEquals(1, close.first);
        assertTrue(cutting.playing());
        cutting.pause();
        float[] half = close.look(0.5F);
        assertEquals(Math.sqrt(close.zoom), half[0], 0.01);
        // Cut in two, the rest goes on where the start ends.
        Montage.Piece start = close.copy(), rest = close.copy();
        start.cut(0.5F, false);
        rest.cut(0.5F, true);
        assertEquals(half[0], start.look(1)[0], 0.001F);
        assertEquals(half[1], rest.look(0)[1], 0.001F);
        assertEquals(close.look(0.75F)[1], rest.look(0.5F)[1], 0.001F);
        assertEquals(close.look(0.25F)[2], start.look(0.5F)[2], 0.001F);
        assertTrue(begins >= 0);
        finger.click(67, 108);
        finger.pause(400);
        phone.back();
        finger.close();
        assertNull(cutting.chosen);

        // How one turns into the next.
        cutting.seek(montage.start(2));
        finger.pause(500);
        finger.click(39, 112);
        finger.pause(400);
        shots.take("transitions");
        finger.click(23, 124);
        finger.pause(650);
        shots.take("fading");
        shots.large("transition");
        finger.pause(700);
        finger.click(67, 108);
        finger.pause(300);
        assertEquals(Montage.Change.FADE, montage.pieces.get(1).change);
        cutting.pause();

        // Words.
        cutting.seek(1);
        finger.pause(400);
        tool(finger, 1, 5);
        finger.type("Castle Tour");
        finger.pause(300);
        shots.take("writing");
        finger.click(8 + 9 * 7.9, 143);
        finger.click(60, 130);
        finger.pause(200);
        shots.take("with a color");
        shots.large("words");
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.pause(400);
        assertEquals("Castle Tour", montage.words.getFirst().text);
        finger.pull(39, 59, 39, 77);
        shots.take("moving words");
        finger.release(39, 77);
        finger.pause(200);
        assertEquals(0.5, montage.words.getFirst().x, 0.01);
        assertTrue(montage.words.getFirst().y > 0.7);
        phone.back();
        finger.close();

        // A song.
        cutting.seek(0);
        finger.pause(300);
        tool(finger, 2, 5);
        finger.pause(300);
        shots.take("songs");
        shots.large("songs");
        finger.click(67, 66);
        finger.pause(1500);
        assertEquals(1, montage.songs.size());
        shots.take("with a song");
        shots.large("song");
        tool(finger, 0, 3);
        finger.pull(20, 127, 32, 127);
        finger.release(32, 127);
        finger.click(67, 108);
        finger.pause(300);
        phone.back();
        finger.close();

        // Carrying a piece somewhere else.
        cutting.seek(2);
        finger.pause(500);
        Montage.Piece first = montage.pieces.getFirst();
        finger.pull(30, 113, 30, 113);
        finger.pause(500);
        page.drag(new org.joml.Vector2f(56, 113));
        finger.pause(400);
        shots.take("carrying");
        shots.large("carrying");
        finger.release(56, 113);
        finger.pause(400);
        assertTrue(montage.pieces.getFirst() != first, "it's somewhere else");
        int step = montage.pieces.indexOf(first);
        finger.click(75 - 24, 96.6);
        finger.pause(300);
        assertEquals(4, montage.pieces.size());
        assertTrue(step > 0);
        shots.take("taken back");
        finger.click(75 - 7, 96.6);
        finger.pause(400);
        shots.take("large");
        finger.click(75 - 8, 147);
        finger.pause(200);
        finger.click(39, 19.6);
        finger.pause(400);
        shots.take("format");

        // The finished video.
        finger.click(67, 108);
        finger.pause(300);
        long began = System.nanoTime();
        finger.click(66, 19.6);
        finger.pause(700);
        shots.take("exporting");
        shots.large("exporting");
        finger.until("it's exported", 60, () -> !phone.films.exporter.works());
        System.out.println("EXPORTED " + montage.seconds() + " s in " + (System.nanoTime() - began) / 1e9 + " s");
        finger.pause(300);
        shots.take("exported");
        assertNotNull(phone.films.exporter.made);
        Path made = phone.films.exporter.made;
        Files.copy(made, Path.of(System.getProperty("pictures"), "clips.mov"), StandardCopyOption.REPLACE_EXISTING);
        try (Reel reel = Reel.open(made)) {
            assertEquals(montage.seconds(), reel.seconds(), 0.1);
            assertEquals(Math.round(montage.seconds() * 30), reel.count(), 2);
            assertEquals(640, reel.width);
            short[] some = new short[Reel.RATE * 2];
            reel.sound(0, some, Reel.RATE);
            int most = 0;
            for (short one : some) most = Math.max(most, Math.abs(one));
            assertTrue(most > 500, "it can be heard, " + most);
        }
        finger.click(20, 147);
        finger.pause(400);
        finger.click(11, 19.6);
        finger.pause(700);
        assertNull(LibraryTest.get(page, "cutting"));
        shots.take("projects");
        shots.large("projects");
        finger.click(34.6, 116);
        finger.pause(400);
        shots.take("menu");
    }
}
