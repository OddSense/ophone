package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.MouseInput;
import org.joml.Vector2f;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Uses the phone like a player does: the mouse in the window, the keys, and a frame between everything. */
final class Finger {
    /** The user's own window, whose odd shape once broke the photos. */
    static final int WIDTH = 2940, HEIGHT = 1846, SCALE = 2;
    final Phone phone;
    final PhoneScreen screen;
    private final String name;

    Finger(Phone phone, String name) throws Exception {
        this.phone = phone;
        this.name = name;
        screen = new PhoneScreen(phone);
        TestWorld.putAny(net.minecraft.util.thread.ThreadExecutor.class, MinecraftClient.getInstance(), "tasks", new java.util.concurrent.ConcurrentLinkedQueue<>());
        set("locked", false);
        phone.lift = 1;
        close();
    }

    void set(String field, Object value) throws Exception {
        PictureTest.set(phone, Phone.class, field, value);
    }

    Phone.Where where() throws Exception {
        var f = Phone.class.getDeclaredField("where");
        f.setAccessible(true);
        return (Phone.Where) f.get(phone);
    }

    void close() throws Exception {
        set("where", Phone.Where.CLOSE);
        pause(700);
    }

    /** Like it's just been taken out. */
    void lock() throws Exception {
        set("locked", true);
        phone.lift = 0;
        phone.front.rest();
        set("pulled", false);
        close();
    }

    App app() {
        return phone.page() == null ? null : phone.page().app;
    }

    BufferedImage draw(String save) throws Exception {
        BufferedImage image = Studio.draw(WIDTH / SCALE, HEIGHT / SCALE, SCALE, 0xFF7FA6C9, context -> phone.draw(context, -1, -1));
        chores();
        String folder = System.getProperty("pictures");
        if (save != null && folder != null) Studio.save(image, new File(folder, name + "-" + save + ".png"));
        return image;
    }

    /** The same without looking at it, which would take longer than everything else together. */
    private void frame() throws Exception {
        Studio.show(WIDTH / SCALE, HEIGHT / SCALE, SCALE, context -> phone.draw(context, -1, -1));
        chores();
    }

    private void chores() throws Exception {
        RenderSystem.executePendingTasks();
        var tasks = net.minecraft.util.thread.ThreadExecutor.class.getDeclaredMethod("runTasks");
        tasks.setAccessible(true);
        tasks.invoke(MinecraftClient.getInstance());
        phone.siri.tick();
        if (phone.page() != null) phone.page().tick();
    }

    /** Waits like the game does: drawing all the time. */
    void until(String what, int seconds, BooleanSupplier done) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) {
                draw("failed");
                throw new AssertionError("Never happened: " + what + ", in " + app() + (phone.page() instanceof SitePage site ? " on " + site.sheet() : ""));
            }
            frame();
            Thread.sleep(5);
        }
    }

    void pause(int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        until("time passes", 60, () -> System.nanoTime() > end);
    }

    private Click at(double x, double y, int button) throws Exception {
        boolean wide = phone.sideways();
        Pose pose = wide ? Pose.wide(WIDTH, HEIGHT) : Pose.close(WIDTH, HEIGHT);
        Vector2f at = pose.show(pose.turn(), (float) x, (float) y, 0);
        return new Click(at.x / SCALE, at.y / SCALE, new MouseInput(button, 0));
    }

    /** Clicks somewhere on the phone. An app that's still opening isn't where it will be, so it waits for that. */
    void click(double x, double y) throws Exception {
        pause(300);
        Click click = at(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        screen.mouseClicked(click, false);
        screen.mouseReleased(click);
        frame();
    }

    /** One of the mouse's buttons, down or up, and nothing else. */
    void button(double x, double y, int button, boolean down) throws Exception {
        Click click = at(x, y, button);
        if (down) screen.mouseClicked(click, false);
        else screen.mouseReleased(click);
    }

    /** What the screen does before every picture. */
    void screens() {
        screen.draws();
    }

    void rightClick() throws Exception {
        pause(300);
        Click click = at(Canvas.MIDDLE, 80, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        screen.mouseClicked(click, false);
        screen.mouseReleased(click);
        frame();
    }

    /** The mouse wheel at a place on the phone, down with less than 0. */
    void wheel(double x, double y, double up) throws Exception {
        Click click = at(x, y, 0);
        screen.mouseScrolled(click.x(), click.y(), 0, up);
        frame();
    }

    void drag(double x1, double y1, double x2, double y2, int hold) throws Exception {
        pause(300);
        screen.mouseClicked(at(x1, y1, GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
        for (int i = 1; i <= 8; i++) {
            frame();
            screen.mouseDragged(at(x1 + (x2 - x1) * i / 8, y1 + (y2 - y1) * i / 8, GLFW.GLFW_MOUSE_BUTTON_LEFT), 0, 0);
        }
        if (hold > 0) pause(hold);
        screen.mouseReleased(at(x2, y2, GLFW.GLFW_MOUSE_BUTTON_LEFT));
        frame();
    }

    /** On whichever page it is. */
    void icon(App app) throws Exception {
        Layout.Item item = phone.home.layout().with(app);
        if (item != null && phone.home.layout().page(item) >= 0) {
            var page = Home.class.getDeclaredField("page");
            page.setAccessible(true);
            int on = phone.home.layout().page(item) / Home.SHOWN * Home.SHOWN;
            if (page.getInt(phone.home) != on) {
                page.setInt(phone.home, on);
                pause(500);
            }
        }
        Home.Place at = phone.home.place(app);
        click(at.x() + at.wide() / 2, at.y() + at.high() / 2);
    }

    /** From the line at the bottom to the home screen. */
    void line() throws Exception {
        drag(Canvas.MIDDLE, Canvas.BOTTOM - 2, Canvas.MIDDLE, Canvas.BOTTOM - 60, 0);
    }

    /** Comes down and moves there, and stays down for something to look at. */
    void pull(double x1, double y1, double x2, double y2) throws Exception {
        pause(300);
        screen.mouseClicked(at(x1, y1, GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
        for (int i = 1; i <= 8; i++) {
            frame();
            screen.mouseDragged(at(x1 + (x2 - x1) * i / 8, y1 + (y2 - y1) * i / 8, GLFW.GLFW_MOUSE_BUTTON_LEFT), 0, 0);
        }
        frame();
    }

    /** Holds something until everything shakes, takes it somewhere, and rests there before letting go. While it shakes already, it doesn't have to be held. */
    void carry(double x1, double y1, double x2, double y2, int rest) throws Exception {
        pause(300);
        screen.mouseClicked(at(x1, y1, GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
        if (!phone.home.editing()) pause(600);
        for (int i = 1; i <= 12; i++) {
            frame();
            screen.mouseDragged(at(x1 + (x2 - x1) * i / 12, y1 + (y2 - y1) * i / 12, GLFW.GLFW_MOUSE_BUTTON_LEFT), 0, 0);
        }
        pause(rest);
        screen.mouseReleased(at(x2, y2, GLFW.GLFW_MOUSE_BUTTON_LEFT));
        frame();
    }

    /** Moves the mouse there without pressing anything. */
    void hover(double x, double y) throws Exception {
        Click click = at(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        screen.mouseMoved(click.x(), click.y());
        frame();
    }

    /** Turns the wheel over a place, up when it's more than 0. */
    void scroll(double x, double y, double up) throws Exception {
        Click click = at(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        screen.mouseMoved(click.x(), click.y());
        frame();
        screen.mouseScrolled(click.x(), click.y(), 0, up);
        frame();
    }

    void press(double x, double y) throws Exception {
        pause(300);
        screen.mouseClicked(at(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
        frame();
    }

    /** While it's down, in so many steps with a picture of the game after each. */
    void move(double x1, double y1, double x2, double y2, int steps) throws Exception {
        for (int i = 1; i <= steps; i++) {
            screen.mouseDragged(at(x1 + (x2 - x1) * i / steps, y1 + (y2 - y1) * i / steps, GLFW.GLFW_MOUSE_BUTTON_LEFT), 0, 0);
            frame();
        }
    }

    void release(double x, double y) throws Exception {
        screen.mouseReleased(at(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
        frame();
    }

    void key(int key) {
        screen.keyPressed(new KeyInput(key, 0, 0));
    }

    void type(String text) {
        for (char letter : text.toCharArray()) {
            screen.keyPressed(new KeyInput(letter == ' ' ? GLFW.GLFW_KEY_SPACE : Character.isDigit(letter) ? letter : GLFW.GLFW_KEY_A + Character.toLowerCase(letter) - 'a', 0, 0));
            screen.charTyped(new CharInput(letter, 0));
        }
    }
}
