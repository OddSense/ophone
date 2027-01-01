package com.studiobing.ophone;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/**
 * The phone at the side while the chat is open, which sets the mouse free. The chat is in front of the phone until the mouse is on it. Then the phone comes
 * forward, without the hand, and the mouse is the finger, just like in front of the face. Everything typed is for the chat, except while somebody writes on the phone.
 */
public final class Beside {
    /** How far around the phone still counts, in its own pixels. */
    private static final float NEAR = 2;
    private final Phone phone;
    private final PhoneScreen hand;
    private @Nullable Screen chat;
    private boolean front;
    /** The last click was on the phone and not on the chat. */
    private boolean picked;
    /** Whether the game has got to the phone's place in this picture. It never does while everything's hidden. */
    private boolean asked;
    private double lastX, lastY;

    Beside(Phone phone) {
        this.phone = phone;
        hand = new PhoneScreen(phone);
    }

    static void listen(Phone phone) {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof ChatScreen) phone.beside.watch(screen);
        });
    }

    private void watch(Screen screen) {
        chat = screen;
        ScreenEvents.remove(screen).register(gone -> leave());
        ScreenEvents.afterRender(screen).register((on, context, mouseX, mouseY, delta) -> draw(context));
        ScreenMouseEvents.allowMouseClick(screen).register((on, click) -> !click(click));
        ScreenMouseEvents.allowMouseRelease(screen).register((on, click) -> !release(click));
        ScreenMouseEvents.allowMouseDrag(screen).register((on, click, byX, byY) -> !drag(click, byX, byY));
        ScreenMouseEvents.allowMouseScroll(screen).register((on, x, y, sideways, up) -> !scroll(x, y, sideways, up));
        ScreenKeyboardEvents.allowKeyPress(screen).register((on, key) -> !key(key));
        ScreenKeyboardEvents.allowKeyRelease(screen).register((on, key) -> {
            if (front) hand.released(key);
            return true;
        });
    }

    /** Whether it's in front of the chat, so it can be used. */
    boolean front() {
        return front;
    }

    /** Where the mouse is, in the window's real pixels. */
    private static Vector2f mouse() {
        MinecraftClient client = MinecraftClient.getInstance();
        var window = client.getWindow();
        return new Vector2f((float) (client.mouse.getX() / window.getWidth() * window.getFramebufferWidth()), (float) (client.mouse.getY() / window.getHeight() * window.getFramebufferHeight()));
    }

    private boolean on(Vector2f mouse) {
        Vector2f at = phone.under(mouse.x, mouse.y);
        return at.x > Pose.LEFT - NEAR && at.x < Pose.right() + NEAR && at.y > Pose.TOP - NEAR && at.y < Pose.bottom() + NEAR;
    }

    /** Asked once for every picture, before the chat is drawn. Whether the phone waits until after that. */
    boolean look() {
        asked = true;
        if (chat == null || MinecraftClient.getInstance().currentScreen != chat || phone.where() != Phone.Where.HAND) {
            leave();
            return false;
        }
        // Whatever the finger has started ends on the phone, and nobody has to hold the mouse still to write.
        if (!hand.busy()) front = on(mouse()) || picked && hand.writes();
        return front;
    }

    private void draw(DrawContext context) {
        if (!asked) front = false;
        asked = false;
        if (!front) return;
        Vector2f at = mouse();
        double pixels = MinecraftClient.getInstance().getWindow().getScaleFactor();
        if (at.x != lastX || at.y != lastY) hand.mouseMoved(at.x / pixels, at.y / pixels);
        lastX = at.x;
        lastY = at.y;
        context.createNewRootLayer();
        hand.draws();
        phone.front(context, at.x, at.y);
    }

    /** The chat is gone, or the phone. */
    private void leave() {
        if (hand.busy()) hand.leave();
        front = picked = false;
        if (chat != MinecraftClient.getInstance().currentScreen) chat = null;
    }

    // ---------------------------------------------------------------- what the chat doesn't get

    private boolean click(Click click) {
        // Somebody who was writing on it has left it for something else.
        picked = front && on(mouse());
        if (picked) hand.mouseClicked(click, false);
        else front = false;
        return picked;
    }

    private boolean release(Click click) {
        return hand.busy() && hand.mouseReleased(click);
    }

    private boolean drag(Click click, double byX, double byY) {
        return hand.busy() && hand.mouseDragged(click, byX, byY);
    }

    private boolean scroll(double x, double y, double sideways, double up) {
        return front && hand.mouseScrolled(x, y, sideways, up);
    }

    /** Escape always closes the chat. */
    private boolean key(KeyInput key) {
        return front && picked && !key.isEscape() && hand.writes(key);
    }

    /** A letter, which the game only tells the chat about. */
    public boolean letter(CharInput letter) {
        return front && picked && hand.writes() && hand.charTyped(letter);
    }
}
