package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.CubitTest;
import com.studiobing.ophone.far.TestAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The emoji everywhere in Cubit, with the pictures that every computer without Apple's gets. Opening them once ended the game for some players. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class CubitEmojiTest {
    private static final double FACE = Canvas.RIGHT - 9, LINE = Canvas.END - 7;

    @BeforeEach
    void others() {
        EmojiArt.apple = false;
    }

    @AfterEach
    void own() {
        EmojiArt.apple = true;
    }

    private static Bit.Tag tag(String name, float x, float y) {
        return new Bit.Tag(UUID.nameUUIDFromBytes(name.getBytes()), name, x, y);
    }

    /** Goes through all kinds of them, chooses a few, and closes them again. */
    private static void faces(CubitPageTest.Scene scene, String what) throws Exception {
        Finger finger = scene.finger;
        finger.click(FACE, LINE);
        scene.wait(900);
        scene.shots.take(what);
        for (int i = 0; i < 9; i++) {
            finger.click(Canvas.X + 10.8 + (i + 0.5) * (Canvas.WIDTH - 13.2) / 10, Canvas.BOTTOM - 8.6);
            scene.wait(350);
            finger.click(Canvas.X + 6, Canvas.BOTTOM - EmojiPanel.HIGH + 18.6);
        }
        scene.wait(300);
        scene.shots.take(what + ", some chosen");
    }

    @Test
    void newPost() throws Exception {
        try (CubitPageTest.Scene scene = new CubitPageTest.Scene("cubit-emoji-post", new TestAccount("Robin"))) {
            Phone phone = scene.phone;
            phone.look().cubit = true;
            Path photo = phone.photos.all().stream().filter(one -> !Photos.video(one)).findFirst().orElseThrow();
            for (List<Bit.Tag> tags : List.of(List.<Bit.Tag>of(), List.of(tag("Kai", 0.4F, 0.3F)), List.of(tag("WWWWWWWWWWWWWWWW", 0.6F, 0.4F), tag("xX_LongPlayer_Xx", 0.02F, 0.9F)))) {
                Facts.Fact fact = phone.photos.facts.of(photo);
                fact.seen = new java.util.ArrayList<>(tags);
                phone.photos.facts.put(photo, fact);
                phone.open(App.CUBIT, "new:" + photo.getFileName());
                scene.wait(900);
                assertInstanceOf(ComposeView.class, scene.page().view());
                scene.shots.take(tags.size() + " players");
                faces(scene, tags.size() + " players, emoji");
                // As many words as there's room for.
                scene.finger.type("so many words ".repeat(12));
                scene.wait(500);
                scene.shots.take(tags.size() + " players, a long text");
                assertInstanceOf(ComposeView.class, scene.page().view(), "still there");
                phone.back();
                scene.wait(300);
                phone.back();
                scene.wait(500);
            }
        }
    }

    @Test
    void comments() throws Exception {
        try (CubitPageTest.Scene scene = new CubitPageTest.Scene("cubit-emoji-comments", new TestAccount("Robin"))) {
            Phone phone = scene.phone;
            phone.look().cubit = true;
            Feed feed = scene.feed;
            CubitTest.Someone zuri = scene.other("Zuri");
            String post = scene.post(zuri, 0, "Look at this \uD83D\uDE0D");
            phone.open(App.CUBIT);
            scene.until("the post", () -> feed.post(post) != null);
            scene.until("allowed to say something", feed::able);
            scene.page().talk(feed.post(post));
            scene.wait(900);
            faces(scene, "comments");
            scene.finger.type("so many words ".repeat(12));
            scene.wait(500);
            scene.shots.take("a long comment");
            scene.finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
            scene.until("it's there", () -> feed.comments(post).size() == 1);
            scene.wait(500);
            scene.shots.take("sent");
        }
    }

    /** Whatever goes wrong in an app, the game goes on. */
    @Test
    void anAppFails() throws Exception {
        Shots shots = new Shots("app-fails");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        @SuppressWarnings("unchecked") java.util.Map<App, Page> pages = (java.util.Map<App, Page>) LibraryTest.get(phone, "pages");
        Phone.strict = false;
        try {
            for (String when : new String[]{"drawn", "pressed", "ticked"}) {
                pages.put(App.NOTES, new Page(phone, App.NOTES) {
                    @Override
                    void draw(Canvas c) {
                        c.back();
                        if (when.equals("drawn")) throw new IllegalArgumentException("this is a test, drawn");
                    }

                    @Override
                    boolean touches(org.joml.Vector2f at) {
                        return true;
                    }

                    @Override
                    void down(org.joml.Vector2f at) {
                        if (when.equals("pressed")) throw new IllegalStateException("this is a test, pressed");
                    }

                    @Override
                    void tick() {
                        if (when.equals("ticked")) throw new NullPointerException("this is a test, ticked");
                    }
                });
                phone.open(App.NOTES);
                if (when.equals("ticked")) phone.safely(phone.page()::tick);
                else finger.pause(700);
                if (when.equals("pressed")) finger.click(Canvas.MIDDLE, 80);
                finger.pause(300);
                assertNull(finger.app(), when);
                assertEquals(Phone.Where.CLOSE, finger.where(), "the phone's still up");
                shots.take(when);
                // The next time it starts from the beginning.
                phone.open(App.NOTES);
                finger.pause(700);
                assertInstanceOf(NotesPage.class, phone.page());
                shots.take("open again");
                phone.home();
                finger.pause(600);
            }
        } finally {
            Phone.strict = true;
            shots.close();
        }
    }

    @Test
    void words() throws Exception {
        try (CubitPageTest.Scene scene = new CubitPageTest.Scene("cubit-emoji-words", new TestAccount("Robin"))) {
            scene.phone.look().cubit = true;
            scene.phone.open(App.CUBIT);
            scene.until("ready", scene.feed::able);
            scene.page().go(new BioView(scene.page()));
            scene.wait(900);
            faces(scene, "about a player");
            scene.finger.type("so many words ".repeat(12));
            scene.wait(500);
            scene.shots.take("a lot about them");
        }
    }
}
