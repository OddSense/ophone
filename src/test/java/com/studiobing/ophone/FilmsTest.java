package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Recording the phone's own screen, and the camera's other ways. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class FilmsTest {
    private static final Path TO = Path.of(System.getProperty("pictures", "."));

    @Test
    void screen() throws Exception {
        Shots shots = new Shots("films");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        new Outside();
        finger.icon(App.SETTINGS);
        MemosTest.Talk talk = new MemosTest.Talk();
        phone.films.microphone = talk;
        phone.shade.open(Shade.Over.CONTROLS);
        finger.pause(700);
        phone.films.toggle();
        assertEquals(0, phone.films.counting());
        assertTrue(phone.asked(), "nobody's heard before they've said yes");
        finger.pause(200);
        shots.take("the first time");
        shots.large("ask");
        phone.answer(true);
        assertEquals(3, phone.films.counting());
        assertEquals(0, talk.opened, "not yet");
        finger.pause(300);
        shots.take("counting");
        finger.pause(900);
        shots.take("counting on");
        phone.shade.over = Shade.Over.NONE;
        finger.until("it begins", 5, () -> {
            phone.films.tick();
            return phone.films.records();
        });
        assertEquals(1, talk.opened);
        assertTrue(phone.hears());
        finger.pause(600);
        shots.take("recording");
        finger.drag(Canvas.MIDDLE, 130, Canvas.MIDDLE, 50, 0);
        // Somebody talks for a second.
        for (int i = 0; i < 25; i++) {
            talk.say(0.04);
            finger.pause(40);
        }
        finger.line();
        finger.pause(800);
        phone.films.record(false);
        assertFalse(phone.films.records() || phone.hears());
        assertNull(talk.ear, "the microphone is closed");
        finger.until("the recording is saved", 20, () -> !phone.films.saving());
        finger.pause(500);
        shots.take("saved");
        Path film = phone.photos.all().getFirst();
        assertTrue(Photos.video(film));
        Files.copy(film, TO.resolve("screen.mov"), StandardCopyOption.REPLACE_EXISTING);
        try (Reel reel = Reel.open(film)) {
            System.out.println("RECORDED " + reel.count() + " pictures, " + reel.seconds() + " s, " + reel.width + "x" + reel.height + ", " + Files.size(film) / 1000 + " KB");
            double said = 0;
            short[] all = new short[(int) reel.samples * 2];
            reel.sound(0, all, (int) reel.samples);
            for (short one : all) said = Math.max(said, Math.abs(one));
            assertTrue(said > 4000, "the voice is in it, " + said);
            for (int i = 1; i < 4; i++) Files.write(TO.resolve("screen-" + i + ".jpg"), reel.frame(reel.count() * i / 4));
        }

        // The camera's other ways.
        phone.open(App.CAMERA, "video");
        finger.close();
        CameraPage camera = (CameraPage) phone.page();
        finger.drag(20, 60, 50, 60, 0);
        finger.pause(500);
        finger.drag(20, 60, 50, 60, 0);
        finger.pause(500);
        shots.take("time lapse");
        phone.flip();
        for (int i = 0; i < 4; i++) {
            finger.draw("turning-" + i);
            Thread.sleep(60);
        }
        phone.flip();
        finger.pause(600);
        phone.shoot();
        finger.pause(2500);
        shots.take("in a time lapse");
        phone.shoot();
        finger.until("the time-lapse is saved", 20, () -> !phone.films.saving());
        try (Reel reel = Reel.open(phone.photos.all().getFirst())) {
            System.out.println("LAPSE " + reel.count() + " pictures, " + reel.seconds() + " s");
            assertTrue(reel.seconds() < 0.4);
        }
        phone.home();
        assertFalse(camera.selfie());
        shots.close();
    }
}
