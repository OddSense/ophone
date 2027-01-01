package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Boards by hand: putting things on them, moving and drawing with the finger, and what all of it looks like. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class FreeformTest {
    private static final float TOOLS = Canvas.END - 13.5F + 5.5F;

    private static FreeformPage page(Shots s) {
        return (FreeformPage) s.phone.page();
    }

    private static Boards.Board board(Shots s) {
        assertNotNull(page(s).desk, "no board is open");
        return page(s).desk.board;
    }

    /** One of the five at the bottom. */
    private static void tool(Shots s, int which) throws Exception {
        s.finger.click(Canvas.MIDDLE + (which - 2) * 10, TOOLS);
        s.finger.pause(200);
    }

    private static float[] on(Shots s, Boards.Item item) {
        BoardArt.View view = page(s).desk.view();
        return new float[]{view.glassX((item.left() + item.right()) / 2), view.glassY((item.top() + item.bottom()) / 2)};
    }

    private static void step(Shots s, boolean again) {
        int hold = Util.getOperatingSystem() == Util.OperatingSystem.OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL;
        s.finger.screen.keyPressed(new KeyInput(GLFW.GLFW_KEY_Z, 0, hold | (again ? GLFW.GLFW_MOD_SHIFT : 0)));
    }

    private static Boards.Item note(float x, float y, int color, String text) {
        Boards.Item item = new Boards.Item(Boards.Kind.NOTE, x, y, 26, 26);
        item.color = color;
        item.text = text;
        return item;
    }

    private static Boards.Item shape(Form form, float x, float y, float wide, float high, int color, String text) {
        Boards.Item item = new Boards.Item(Boards.Kind.SHAPE, x, y, wide, high);
        item.form = form;
        item.color = color;
        item.text = text;
        return item;
    }

    private static Boards.Item text(float x, float y, float wide, float size, boolean bold, String text) {
        Boards.Item item = new Boards.Item(Boards.Kind.TEXT, x, y, wide, 1);
        item.size = size;
        item.bold = bold;
        item.text = text;
        item.high = item.words().high();
        return item;
    }

    /** What somebody could have on their board: a plan of a base. */
    static void plan(Boards.Board board, String photo) {
        board.name("Base Plan");
        board.step();
        board.add(text(4, 26, 80, 1.1F, true, "Base plan"));
        board.add(note(5, 42, 0xFFFFD84F, "Mine iron before the End"));
        board.add(note(35, 40, 0xFF93C9FF, "Villagers go under the hall"));
        board.add(shape(Form.ROUNDED, 6, 76, 24, 14, 0xFF34C759, "Farm"));
        board.add(shape(Form.CIRCLE, 56, 74, 22, 22, 0xFFAF52DE, "Portal"));
        board.add(shape(Form.POINTER, 31, 83, 24, 2, 0, ""));
        board.add(shape(Form.STAR, 66, 24, 15, 15, 0xFFFFCC00, ""));
        if (photo != null) {
            Boards.Item one = new Boards.Item(Boards.Kind.PHOTO, 6, 97, 24, 32);
            one.photo = photo;
            board.add(one);
        }
        // A house, drawn by hand, and a marker over some words.
        Boards.Item house = new Boards.Item(Boards.Kind.INK, 36, 100, 40, 30);
        house.across = 40;
        house.ink = List.of(new Ink(0, 0.8F, false, new float[]{4, 28, 4.3F, 14, 4, 12, 12, 11.6F, 26, 12, 26.4F, 20, 26, 28, 15, 28.3F, 4, 28}),
            new Ink(0xFFFF3B30, 1, false, new float[]{1, 13, 8, 6, 15, 1, 22, 6.5F, 29, 13}),
            new Ink(0xFF007AFF, 0.8F, false, new float[]{12, 28, 12, 19, 14, 17.5F, 17, 18, 18, 20, 18, 28}),
            new Ink(0xFF34C759, 4, true, new float[]{0, 30, 12, 29.4F, 24, 30.2F, 39, 29.6F}));
        board.add(house);
    }

    /** Everything that a finger does with one, from the first one on. */
    @Test
    void hand() throws Exception {
        Shots s = new Shots("freeform");
        s.phone.open(App.FREEFORM);
        s.finger.pause(700);
        s.take("no boards");
        s.finger.click(Canvas.RIGHT - 9.5F, TOOLS);
        s.finger.pause(500);
        Boards.Board board = board(s);
        s.take("empty board");

        // A note, with something on it right away.
        tool(s, 1);
        assertTrue(page(s).typing());
        s.finger.type("Mine more iron");
        s.take("a note");
        assertEquals("Mine more iron", board.items().getFirst().text);
        // Next to it, so it's not chosen anymore.
        s.finger.click(20, 128);
        assertFalse(page(s).typing());
        // Dragging takes it along.
        Boards.Item note = board.items().getFirst();
        float[] at = on(s, note);
        s.finger.drag(at[0], at[1], at[0] - 20, at[1] - 25, 0);
        assertEquals(note.x - 20, board.items().getFirst().x, 1.2F);
        assertEquals(note.y - 25, board.items().getFirst().y, 1.2F);
        s.take("moved");
        step(s, false);
        assertEquals(note.x, board.items().getFirst().x, 0.001F);
        step(s, true);
        assertEquals(note.x - 20, board.items().getFirst().x, 1.2F);

        // A shape from the list, made larger by its lower right corner.
        tool(s, 2);
        s.take("shapes");
        s.finger.click(Canvas.MIDDLE + 11, Canvas.END - 13.5F - 3 - 35 + 11);
        s.finger.pause(200);
        assertEquals(2, board.items().size());
        Boards.Item shape = board.items().getLast();
        assertEquals(Boards.Kind.SHAPE, shape.kind);
        s.take("a shape");
        BoardArt.View view = page(s).desk.view();
        s.finger.drag(view.glassX(shape.right()), view.glassY(shape.bottom()), view.glassX(shape.right()) + 8, view.glassY(shape.bottom()) + 5, 0);
        assertEquals(shape.wide + 8, board.items().getLast().wide, 0.3F);
        assertEquals(shape.high + 5, board.items().getLast().high, 0.3F);
        assertEquals(shape.x, board.items().getLast().x, 0.001F);

        // A text, and then nothing in the next one, so that one never was.
        tool(s, 3);
        s.finger.type("Base");
        s.take("a text");
        s.finger.rightClick();
        s.finger.rightClick();
        tool(s, 3);
        assertEquals(4, board.items().size());
        s.finger.rightClick();
        assertEquals(3, board.items().size());

        // The paper moves, and the wheel makes everything larger around the mouse.
        float was = board.x;
        s.finger.drag(20, 128, 40, 128, 100);
        assertEquals(was - 20, board.x, 0.5F);
        view = page(s).desk.view();
        float under = view.boardX(30);
        s.finger.wheel(30, 90, 4);
        s.finger.pause(500);
        assertTrue(board.zoom > 1.5F, "it's at " + board.zoom);
        assertEquals(under, page(s).desk.view().boardX(30), 0.05F);
        s.take("larger");
        s.finger.wheel(30, 90, -9);
        s.finger.pause(500);
        assertTrue(board.zoom < 0.7F, "it's at " + board.zoom);
        s.take("smaller");

        // Drawing: two lines close together are one drawing, and the eraser takes the middle out of one.
        page(s).desk.fit();
        s.finger.pause(300);
        tool(s, 0);
        assertTrue(page(s).desk.draws);
        int before = board.items().size();
        s.finger.drag(15, 100, 60, 104, 0);
        s.finger.drag(15, 106, 60, 109, 0);
        assertEquals(before + 1, board.items().size());
        assertEquals(2, board.items().getLast().ink.size());
        s.take("drawing");
        s.finger.click(pen(2), Canvas.END - 9);
        s.finger.pause(200);
        s.finger.drag(40, 95, 40, 118, 0);
        assertEquals(4, board.items().getLast().ink.size(), "each line is two now");
        s.take("erased");
        step(s, false);
        assertEquals(2, board.items().getLast().ink.size());
        s.finger.click(pen(1), Canvas.END - 9);
        s.finger.click(pen(1), Canvas.END - 9);
        s.finger.pause(300);
        s.take("how thick");
        s.finger.click(pen(1), Canvas.END - 9);
        s.finger.click(Canvas.MIDDLE + 23, Canvas.END - 9);
        s.finger.pause(300);
        s.take("colors");
        s.finger.rightClick();
        s.finger.rightClick();
        assertFalse(page(s).desk.draws);

        // Out of it and in again: everything's still there.
        s.finger.rightClick();
        s.finger.pause(500);
        assertNull(page(s).desk);
        s.take("all boards");
        Boards again = new Boards(s.settings.folder().resolve("boards"));
        assertEquals(1, again.shown("").size());
        assertEquals(board.items().size(), again.shown("").getFirst().items().size());
        // One with nothing on it was never there.
        s.finger.click(Canvas.RIGHT - 9.5F, TOOLS);
        s.finger.pause(500);
        s.finger.rightClick();
        s.finger.pause(500);
        assertEquals(1, s.phone.boards.shown("").size());
        s.close();
    }

    private static float pen(int which) {
        float wide = Math.min(Canvas.WIDTH - 8, 76), step = (wide - 20) / 4;
        return Canvas.MIDDLE - wide / 2 + 5 + step * (which + 0.5F);
    }

    /** A picture for the board, as if it had been chosen in Photos. */
    private static String photo(Shots s) throws Exception {
        // Whatever isn't on a board is swept away when they're read, so that comes first.
        s.phone.boards.shown("");
        s.phone.photos.refresh();
        s.finger.until("the photos are there", 10, () -> !s.phone.photos.all().isEmpty());
        Path from = s.phone.photos.all().getFirst(), to = s.phone.boards.photo("0123456789ab.jpg");
        Files.createDirectories(to.getParent());
        Files.write(to, Jpeg.pack(Jpeg.read(Files.readAllBytes(from)), 90));
        return "0123456789ab.jpg";
    }

    @Test
    void looks() throws Exception {
        Shots s = new Shots("freeform-looks");
        String photo = photo(s);
        for (int i = 0; i < 5; i++) {
            Boards.Board one = s.phone.boards.add();
            plan(one, photo);
            one.changed -= i * 86_400_000L;
            if (i == 0) continue;
            one.name(List.of("Nether Hub", "Castle", "", "Redstone Door").get(i - 1));
            for (int k = 0; k < i * 2; k++) one.remove(one.items().get(k % one.items().size()).id);
            one.changed = System.currentTimeMillis() - i * 86_400_000L;
            if (i == 2) one.favorite(true);
        }
        for (boolean dark : new boolean[]{false, true}) {
            s.phone.look().dark = dark;
            s.phone.open(App.FREEFORM);
            s.finger.pause(1200);
            s.take(dark ? "boards, dark" : "boards");
            page(s).show(s.phone.boards.shown("Base Plan").getFirst());
            page(s).desk.fit();
            s.finger.pause(1200);
            s.take(dark ? "a board, dark" : "a board");
            s.large(dark ? "board-dark" : "board");
            float[] at = on(s, board(s).items().get(2));
            s.finger.click(at[0], at[1]);
            s.finger.pause(300);
            s.take("chosen");
            s.finger.rightClick();
            page(s).desk.pens(true);
            s.finger.pause(400);
            s.take("pens");
            s.large(dark ? "pens-dark" : "pens");
            page(s).desk.pens(false);
            page(s).leave();
            s.finger.pause(500);
            s.phone.home();
            s.finger.pause(700);
        }
        s.close();
    }

    /** On every other phone, and next to another app on the wide one. */
    @Test
    void models() throws Exception {
        Shots s = new Shots("freeform-models");
        String photo = photo(s);
        for (int i = 0; i < 7; i++) {
            Boards.Board one = s.phone.boards.add();
            plan(one, photo);
            one.name(List.of("Base Plan", "Nether Hub", "Castle", "Redstone Door", "Farm Ideas", "Map Room", "A very long name for a board").get(i));
        }
        s.phone.boards.shown("Base Plan").getFirst().changed += 5000;
        for (Handset what : List.of(Handset.ORIGINAL, Handset.SIX_S, Handset.DUO, Handset.DUO)) {
            boolean open = s.phone.look().handset == Handset.DUO;
            s.phone.become(what);
            s.phone.look().opened = open;
            s.finger.pause(500);
            s.wide = open ? 800 : 400;
            s.across = open ? 2 : 4;
            s.phone.open(App.FREEFORM);
            s.finger.pause(900);
            s.take(what + " boards");
            page(s).show(s.phone.boards.shown("Base Plan").getFirst());
            page(s).desk.fit();
            s.finger.pause(900);
            float[] at = on(s, board(s).items().get(1));
            s.finger.click(at[0], at[1]);
            s.finger.pause(300);
            s.take(what + " board");
            page(s).desk.pens(true);
            s.finger.click(pen(1), Canvas.END - 9);
            s.finger.click(pen(1), Canvas.END - 9);
            s.finger.pause(400);
            s.take(what + " pens");
            page(s).desk.pens(false);
            page(s).leave();
            if (!open) s.phone.home();
            s.finger.pause(700);
            if (!open) s.save();
        }
        // Half of the wide one, with notes in the other half.
        s.finger.click(Canvas.MIDDLE, Canvas.Y + 4);
        s.finger.pause(250);
        s.finger.click(Canvas.MIDDLE - 10, Canvas.Y + Pose.STATUS + 1.5F + 0.5F * 10.5F);
        s.finger.pause(250);
        Page notes = s.phone.beside(App.NOTES);
        assertNotNull(notes);
        int which = s.phone.split.choices().indexOf(App.NOTES);
        float step = 25;
        s.finger.click(Canvas.MIDDLE + 5 + (which % 4 + 0.5F) * step, Canvas.TOP + 20 + which / 4 * 25 + 6);
        s.finger.pause(500);
        assertTrue(s.phone.split.on(), "there are two now");
        s.finger.click(30, 60);
        assertEquals(App.FREEFORM, s.finger.app());
        s.finger.pause(500);
        s.take("next to notes");
        s.close();
    }

    /** As a picture for somebody else, and what's left of that. */
    @Test
    void shares() throws Exception {
        Shots s = new Shots("freeform-shares");
        String photo = photo(s);
        Boards.Board board = s.phone.boards.add();
        plan(board, photo);
        s.phone.open(App.FREEFORM);
        page(s).show(board);
        page(s).desk.fit();
        s.finger.pause(700);
        int before = s.phone.photos.all().size();
        // The button for it, and its first line.
        s.finger.click(Canvas.RIGHT - 4 - 9 - 5.5F, Canvas.TOP + 5);
        s.finger.pause(300);
        s.take("share");
        s.finger.click(Canvas.RIGHT - 24, Canvas.TOP + 18);
        s.finger.until("the picture is in Photos", 10, () -> s.phone.photos.all().size() == before + 1);
        s.finger.pause(900);
        s.take("the sheet");
        Path picture = s.phone.photos.all().getFirst();
        Path to = Path.of(System.getProperty("pictures"), "freeform-shared.png");
        Files.copy(picture, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        // Without having done anything with it, it's gone again.
        s.finger.rightClick();
        s.finger.until("it's gone", 10, () -> s.phone.photos.all().size() == before);
        assertFalse(Files.exists(picture));
        s.finger.pause(700);
        s.finger.click(Canvas.RIGHT - 4 - 9 - 5.5F, Canvas.TOP + 5);
        s.finger.pause(300);
        s.finger.click(Canvas.RIGHT - 24, Canvas.TOP + 28);
        s.finger.until("the picture stays in Photos", 10, () -> s.phone.photos.all().size() == before + 1);
        s.finger.pause(900);
        s.take("saved");
        s.close();
    }

    /** What's in the lists of things to do with one. */
    @Test
    void menus() throws Exception {
        Shots s = new Shots("freeform-menus");
        String photo = photo(s);
        plan(s.phone.boards.add(), photo);
        s.phone.open(App.FREEFORM);
        s.finger.pause(900);
        float wide = (Canvas.WIDTH - 12) / 2F, more = Canvas.X + 4 + wide - 4, y = Canvas.LARGE + 3 + wide * 0.74F + 8.3F;
        s.finger.click(more, y);
        s.finger.pause(300);
        s.take("one board");
        s.finger.click(more + 8, y + 4 + 1.5F + 15.7F);
        s.finger.pause(300);
        assertEquals(2, s.phone.boards.shown("").size());
        assertEquals("Base Plan Copy", s.phone.boards.shown("").getFirst().title());
        s.finger.click(more, y);
        s.finger.pause(300);
        s.finger.click(more + 8, y + 4 + 1.5F + 5);
        s.finger.pause(300);
        assertTrue(page(s).typing());
        s.finger.type("Castle");
        s.take("its name");
        s.finger.key(GLFW.GLFW_KEY_ENTER);
        s.finger.pause(300);
        assertEquals("Castle", s.phone.boards.shown("").getFirst().title());
        s.finger.click(more, y);
        s.finger.pause(300);
        s.finger.click(more + 8, y + 4 + 1.5F + 36.7F);
        s.finger.pause(300);
        s.take("delete");
        assertEquals(2, s.phone.boards.shown("").size());
        s.finger.rightClick();
        assertEquals(2, s.phone.boards.shown("").size());
        // Looking for one by what's written on it.
        s.finger.click(20, TOOLS);
        s.finger.type("villagers");
        s.finger.pause(200);
        s.take("search");
        s.finger.rightClick();
        page(s).show(s.phone.boards.shown("Castle").getFirst());
        page(s).desk.fit();
        s.finger.pause(600);
        s.finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5);
        s.finger.pause(300);
        s.take("inside");
        s.finger.rightClick();
        // All of what's next to something that's chosen.
        for (int i : new int[]{1, 0, 3, 5}) {
            float[] at = on(s, page(s).desk.board.items().get(i));
            s.finger.click(at[0], at[1]);
            s.finger.pause(300);
            s.take("item " + i);
            s.finger.rightClick();
        }
        // Another color, larger letters, and what's behind the three dots.
        Boards.Item note = page(s).desk.board.items().get(1);
        float[] at = on(s, note);
        float top = page(s).desk.view().glassY(note.top()) - 9, first = Math.max(at[0] - 38.6F / 2, Canvas.X + 3) + 5.2F;
        s.finger.click(at[0], at[1]);
        s.finger.click(first, top);
        s.finger.pause(300);
        s.take("its colors");
        s.finger.click(Math.max(first - 5.2F + 38.6F / 2 - 18.3F, Canvas.X + 3) + 1.5F + 8.4F * 2.5F, top + 4.5F + 2 + 1.5F + 4.2F);
        s.finger.pause(300);
        assertEquals(BoardDesk.PAPERS[2], page(s).desk.board.items().get(1).color);
        s.finger.click(first + 9.4F, top);
        s.finger.pause(300);
        s.take("its letters");
        s.finger.click(first + 18.8F, top);
        s.finger.pause(300);
        s.take("its menu");
        s.finger.rightClick();
        s.finger.rightClick();
        assertNotNull(page(s).desk);
        s.finger.click(Canvas.X + 10, Canvas.END - 20);
        s.finger.pause(300);
        s.take("how large");
        s.finger.rightClick();
        // A photo from Photos.
        int before = page(s).desk.board.items().size();
        tool(s, 4);
        s.finger.pause(700);
        s.take("photos");
        s.finger.click(Canvas.X + 12, 90);
        s.finger.pause(200);
        s.finger.click(Canvas.RIGHT - 8.5F, Canvas.BOTTOM - 98 + 7.5F);
        s.finger.pause(200);
        s.take("chosen photo");
        s.finger.until("the photo is on the board", 10, () -> page(s).desk.board.items().size() == before + 1);
        s.finger.pause(700);
        s.take("on the board");
        s.close();
    }

    /** One that somebody has been drawing on for hours. */
    @Test
    void heavy() throws Exception {
        Shots s = new Shots("freeform-heavy");
        for (int lines : new int[]{300, 2500}) {
            Boards.Board board = s.phone.boards.add();
            board.name(lines + " lines");
            java.util.Random random = new java.util.Random(4);
            for (int i = 0; i < lines / 100; i++) {
                Boards.Item item = new Boards.Item(Boards.Kind.INK, i % 5 * 30, i / 5 * 30, 40, 40);
                item.across = 40;
                item.ink = new java.util.ArrayList<>();
                for (int k = 0; k < 100; k++) {
                    float[] at = new float[240];
                    float x = random.nextFloat() * 40, y = random.nextFloat() * 40, turn = random.nextFloat() * 6;
                    for (int n = 0; n < at.length; n += 2) {
                        turn += (random.nextFloat() - 0.4F) * 0.9F;
                        at[n] = x += (float) Math.cos(turn) * 0.6F;
                        at[n + 1] = y += (float) Math.sin(turn) * 0.6F;
                    }
                    item.ink.add(new Ink(BoardDesk.INKS[random.nextInt(BoardDesk.INKS.length)], 0.5F, false, Ink.thin(at, 0.05F)));
                }
                board.add(item);
            }
            s.phone.open(App.FREEFORM);
            page(s).show(board);
            page(s).desk.fit();
            s.finger.pause(900);
            System.out.println("FREEFORM " + lines + " lines: all of them took " + page(s).desk.cost + " ms");
            s.finger.wheel(Canvas.MIDDLE, 80, 8);
            s.finger.pause(900);
            System.out.println("FREEFORM " + lines + " lines: from close by it took " + page(s).desk.cost + " ms");
            s.take(lines + " lines");
            s.finger.drag(20, 60, 50, 110, 0);
            s.finger.pause(500);
            s.take(lines + " lines, moved");
            page(s).leave();
            s.finger.pause(600);
        }
        s.take("previews");
        s.close();
    }
}
