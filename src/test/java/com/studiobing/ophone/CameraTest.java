package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The camera with everything on it, and what it films. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class CameraTest {
    /** Where to touch one of the modes. */
    private static double mode(CameraPage camera, CameraPage.Mode one) throws Exception {
        float[] at = ((float[][]) LibraryTest.get(camera, "places"))[one.ordinal()];
        return (at[0] + at[1]) / 2;
    }

    @Test
    void films() throws Exception {
        Shots shots = new Shots("camera");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        new Outside();
        finger.icon(App.CAMERA);
        CameraPage camera = (CameraPage) phone.page();
        finger.pause(500);
        shots.take("photo");
        shots.large("photo");
        finger.click(68, 17.6);
        finger.pause(400);
        shots.take("options");
        finger.click(Canvas.MIDDLE, 80);
        finger.click(Canvas.MIDDLE + 21.3, 80);
        finger.pause(200);
        shots.take("timer and grid");
        shots.large("options");
        finger.click(68, 17.6);
        finger.click(30, 60);
        finger.close();
        shots.take("focus");
        finger.drag(30, 60, 30, 45, 0);
        finger.close();
        assertTrue(camera.finder.light > 0.3, "brighter, " + camera.finder.light);
        shots.take("brighter");
        finger.pull(39, 111, 25, 111);
        assertTrue(camera.finder.zoom() > 2, "closer, " + camera.finder.zoom());
        finger.pause(300);
        shots.take("dial");
        shots.large("dial");
        finger.release(25, 111);
        finger.pause(1500);
        shots.take("closer");
        finger.click(39 - 4, 111);
        finger.close();
        assertEquals(1, camera.finder.zoom(), 0.01);
        int before = phone.photos.all().size();
        phone.shoot();
        finger.pause(1200);
        shots.take("counting");
        finger.until("the timer took it", 10, () -> phone.photos.all().size() > before);

        // The other ways.
        finger.click(mode(camera, CameraPage.Mode.VIDEO), 145.6);
        finger.close();
        shots.take("video");
        shots.large("video");
        MemosTest.Talk talk = new MemosTest.Talk();
        phone.films.microphone = talk;
        phone.shoot();
        assertFalse(phone.films.filming());
        assertEquals(Phone.Where.CLOSE, phone.where());
        finger.pause(200);
        shots.take("the first time");
        finger.click(Canvas.MIDDLE + 16, 96);
        assertTrue(phone.films.filming(), "it goes on by itself");
        finger.pause(400);
        for (int i = 0; i < 55; i++) {
            talk.say(0.04);
            finger.pause(40);
        }
        assertTrue(phone.films.hears());
        Object recorder = LibraryTest.get(LibraryTest.get(phone.films, "camera"), "recorder");
        shots.take("filming");
        shots.large("filming");
        phone.flip();
        finger.pause(150);
        shots.take("turning");
        finger.pause(900);
        phone.shoot();
        assertFalse(phone.films.filming());
        shots.take("saving");
        finger.until("the video is saved", 20, () -> !phone.films.saving());
        Path film = phone.photos.all().getFirst();
        assertTrue(Photos.video(film), film.toString());
        Files.copy(film, Path.of(System.getProperty("pictures"), "camera.mov"), StandardCopyOption.REPLACE_EXISTING);
        try (Reel reel = Reel.open(film)) {
            short[] all = new short[(int) reel.samples * 2];
            reel.sound(0, all, (int) reel.samples);
            int said = 0;
            for (short one : all) said = Math.max(said, Math.abs(one));
            assertTrue(said > 4000, "the voice is in it, " + said);
            System.out.println("FILMED " + reel.count() + " pictures, " + reel.seconds() + " s, " + reel.width + "x" + reel.height + ", " + Files.size(film) / 1000 + " KB");
            assertEquals(Films.WIDTH, reel.width);
            assertTrue(reel.seconds() > 3, "" + reel.seconds());
            int missed = (int) LibraryTest.get(recorder, "missed");
            System.out.printf("LIVE a video with %d pictures in %.2f seconds, and %d missed%n", reel.count(), reel.seconds(), missed);
            // A busy computer draws fewer of them here, but hardly any that was drawn may get lost.
            assertTrue(reel.count() > reel.seconds() * 8 && missed <= reel.count() / 10, reel.count() + " and " + missed + " missed");
        }
        phone.flip();
        finger.close();
        finger.drag(34, 145.6, 48, 145.6, 300);
        shots.take("all modes");
        assertEquals(CameraPage.Mode.SLOW, LibraryTest.get(camera, "mode"));
        finger.pause(900);
        finger.drag(34, 145.6, 48, 145.6, 300);
        finger.pause(900);
        assertEquals(CameraPage.Mode.LAPSE, LibraryTest.get(camera, "mode"));
        shots.take("time lapse");
        phone.shoot();
        finger.pause(1500);
        shots.take("lapsing");
        phone.shoot();
        finger.until("the time lapse is saved", 20, () -> !phone.films.saving());
        try (Reel reel = Reel.open(phone.photos.all().getFirst())) {
            assertTrue(reel.seconds() < 1, "it goes faster");
        }
        phone.open(App.SETTINGS);
        Class<?> part = Class.forName("com.studiobing.ophone.SettingsPage$Part");
        var jump = SettingsPage.class.getDeclaredMethod("jump", part);
        jump.setAccessible(true);
        for (Object one : part.getEnumConstants()) if (one.toString().equals("CAMERA")) jump.invoke(phone.page(), one);
        finger.pause(900);
        shots.take("settings");
        shots.close();
    }
}
