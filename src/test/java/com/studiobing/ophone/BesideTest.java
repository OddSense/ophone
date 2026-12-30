package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.MouseInput;
import net.minecraft.client.network.ClientCommandSource;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The phone at the side with the game's own chat open: whoever has the mouse is in front, and gets the clicks and the keys. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class BesideTest {
    private static final int W = 2560, H = 1440, SCALE = 4;
    private Phone phone;
    private Shots shots;
    private ChatScreen chat;
    private double x = W - 200, y = 300;

    /** One picture, in the game's own order. */
    private void frame(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        try {
            TestWorld.putDouble(Mouse.class, client.mouse, "x", x);
            TestWorld.putDouble(Mouse.class, client.mouse, "y", y);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        int mouseX = (int) (x / SCALE), mouseY = (int) (y / SCALE);
        if (phone.beside.look()) phone.hand(context);
        else phone.draw(context, -1, -1);
        if (chat == null) {
            context.createNewRootLayer();
            client.inGameHud.getChatHud().render(context, client.textRenderer, 60, mouseX, mouseY, false, false);
            return;
        }
        chat.renderWithTooltip(context, mouseX, mouseY, 0);
        ScreenEvents.afterRender(chat).invoker().afterRender(chat, context, mouseX, mouseY, 0);
    }

    private BufferedImage draw(String name) throws Exception {
        wait(500);
        BufferedImage image = Studio.draw(W / SCALE, H / SCALE, SCALE, 0xFF000000, this::frame);
        if (name != null) Studio.save(image, new File(System.getProperty("pictures"), "beside-" + name + ".png"));
        return image;
    }

    private void wait(int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        do {
            Studio.show(W / SCALE, H / SCALE, SCALE, this::frame);
            if (phone.page() != null) phone.page().tick();
            Thread.sleep(8);
        } while (System.nanoTime() < end);
    }

    /** Where something on the phone is in the window. */
    private Vector2f place(double px, double py) throws Exception {
        var field = Phone.class.getDeclaredField("pose");
        field.setAccessible(true);
        Pose pose = (Pose) field.get(phone);
        return pose.show(pose.turn(), (float) px, (float) py, 0);
    }

    private void to(double px, double py) throws Exception {
        Vector2f at = place(px, py);
        x = at.x;
        y = at.y;
        wait(60);
    }

    private Click click(int button) {
        return new Click(x / SCALE, y / SCALE, new MouseInput(button, 0));
    }

    /** Whether the chat gets to know about it. */
    private boolean down() {
        return ScreenMouseEvents.allowMouseClick(chat).invoker().allowMouseClick(chat, click(GLFW.GLFW_MOUSE_BUTTON_LEFT));
    }

    private boolean up() {
        return ScreenMouseEvents.allowMouseRelease(chat).invoker().allowMouseRelease(chat, click(GLFW.GLFW_MOUSE_BUTTON_LEFT));
    }

    private boolean tap(double px, double py) throws Exception {
        to(px, py);
        wait(300);
        boolean chats = down();
        wait(40);
        chats |= up();
        wait(400);
        return chats;
    }

    /** Whether the chat gets the letters, which it then has to write itself. */
    private boolean type(String text) {
        boolean chats = false;
        for (int i = 0; i < text.length(); i++) if (!phone.beside.letter(new CharInput(text.charAt(i), 0))) chats = true;
        return chats;
    }

    private boolean key(int key) {
        return ScreenKeyboardEvents.allowKeyPress(chat).invoker().allowKeyPress(chat, new KeyInput(key, 0, 0));
    }

    private static double different(BufferedImage a, BufferedImage b, Vector2f from, Vector2f to) {
        double all = 0;
        int count = 0;
        for (int py = (int) from.y; py < to.y; py += 3) for (int px = (int) from.x; px < to.x; px += 3, count++) {
            int p = a.getRGB(px, py), q = b.getRGB(px, py);
            for (int shift = 0; shift < 24; shift += 8) all += Math.abs((p >> shift & 255) - (q >> shift & 255)) / 3.0;
        }
        return all / count;
    }

    @Test
    void takesTurns() throws Exception {
        shots = new Shots("beside");
        phone = shots.phone;
        MinecraftClient client = MinecraftClient.getInstance();
        String behind = System.getProperty("behind");
        BufferedImage world = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        var g = world.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        if (behind != null) g.drawImage(javax.imageio.ImageIO.read(new File(behind)), 0, 0, W, H, null);
        g.dispose();
        GpuTexture texture = RenderSystem.getDevice().createTexture("world", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, W, H, 1, 1);
        try (NativeImage image = new NativeImage(W, H, false)) {
            for (int py = 0; py < H; py++) for (int px = 0; px < W; px++) image.setColorArgb(px, H - 1 - py, world.getRGB(px, py) | 0xFF000000);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image);
        }
        Studio.behind = () -> RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(texture, MinecraftClient.getInstance().getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, W, H);

        // What the chat needs from the game.
        Studio.put("mouse", TestWorld.make(Mouse.class));
        Studio.put("messageHandler", new net.minecraft.client.network.message.MessageHandler(client));
        Studio.put("advanceValidatingTextRenderer", client.textRenderer);
        Studio.put("commandHistoryManager", new net.minecraft.client.util.CommandHistoryManager(shots.folder));
        // Nobody reads anything out loud here.
        var narrator = TestWorld.make(net.minecraft.client.util.NarratorManager.class);
        TestWorld.putAny(net.minecraft.client.util.NarratorManager.class, narrator, "narrator", com.mojang.text2speech.Narrator.EMPTY);
        TestWorld.putAny(net.minecraft.client.util.NarratorManager.class, narrator, "client", client);
        Studio.put("narratorManager", narrator);
        // Without a window no key is down, but the game has to ask for one that isn't nothing.
        TestWorld.putLong(net.minecraft.client.util.Window.class, client.getWindow(), "handle", 1);
        Studio.put("navigationType", net.minecraft.client.gui.navigation.GuiNavigationType.NONE);
        Studio.put("keyboard", TestWorld.make(net.minecraft.client.Keyboard.class));
        ClientPlayNetworkHandler server = client.player.networkHandler;
        TestWorld.putAny(ClientPlayNetworkHandler.class, server, "commandSource", new ClientCommandSource(server, client, net.minecraft.command.permission.PermissionPredicate.NONE));
        InGameHud hud = TestWorld.make(InGameHud.class);
        Studio.put("inGameHud", hud);
        ChatHud lines = new ChatHud(client);
        TestWorld.putAny(InGameHud.class, hud, "chatHud", lines);

        Beside.listen(phone);
        shots.finger.set("where", Phone.Where.HAND);
        shots.finger.set("close", 0F);
        wait(1200);
        BufferedImage alone = draw("alone");
        Vector2f top = place(0, 0), bottom = place(Pose.WIDTH, Pose.HEIGHT);
        // Words that come in without the chat open are over the phone too.
        for (String line : new String[]{"Noor joined the game", "<Noor> anyone near spawn?", "<Efe> building the bridge right now, come and help me carry some oak logs over there", "<Kai> brb", "<Noor> found a village with three blacksmiths",
            "Efe has made the advancement [Hot Stuff]", "<Efe> nice", "<Kai> back, who has spare iron", "<Noor> check the chest next to the big tree"}) lines.addMessage(Text.literal(line));
        draw("words");
        System.out.printf("BESIDE the phone is %.0f%% of the window high%n", 100.0 * (place(Pose.WIDTH / 2.0, Pose.HEIGHT).y - place(Pose.WIDTH / 2.0, 0).y) / H);

        chat = new ChatScreen("", false);
        Studio.put("currentScreen", chat);
        chat.init(W / SCALE, H / SCALE);
        BufferedImage behindChat = draw("chat-in-front");
        assertFalse(phone.beside.front());
        assertTrue(different(alone, behindChat, place(12, 118), place(66, 150)) > 4, "the chat covers the phone");
        assertTrue(down(), "a click next to the phone is for the chat");
        up();
        assertTrue(key(GLFW.GLFW_KEY_A));

        to(40, 60);
        BufferedImage before = draw("phone-in-front");
        assertTrue(phone.beside.front());
        assertTrue(different(alone, before, place(12, 118), place(66, 150)) < 2, "nothing of the chat is on the phone: " + different(alone, before, place(12, 118), place(66, 150)));
        // The hand is next to the phone's lower edge, where the line for writing goes across.
        Vector2f from = place(Pose.WIDTH - 40, Pose.HEIGHT + 6), to = new Vector2f(place(Pose.WIDTH, 0).x, H - 6);
        assertTrue(different(alone, behindChat, from, to) > 2, "the chat covers the hand");
        assertTrue(different(behindChat, before, from, to) < 0.5, "and still does: " + different(behindChat, before, from, to));
        assertTrue(key(GLFW.GLFW_KEY_A), "nobody writes on the phone, so it's for the chat");
        assertFalse(phone.beside.letter(new CharInput('a', 0)));

        // Opens an app, without coming to the front of the face.
        Home.Place at = phone.home.place(App.NOTES);
        assertFalse(tap(at.x() + at.wide() / 2, at.y() + at.high() / 2));
        assertEquals(App.NOTES, phone.page().app);
        assertEquals(Phone.Where.HAND, phone.where());
        assertEquals(chat, client.currentScreen);
        tap(Canvas.RIGHT - 9, Canvas.END - 8);
        assertTrue(phone.page().typing(), "a new note");
        assertFalse(type("Bridge"));
        assertFalse(key(GLFW.GLFW_KEY_ENTER), "and it isn't sent");
        assertFalse(type("30 oak logs"));
        // The mouse may leave while somebody's writing.
        x = W - 300;
        y = 500;
        draw("writes");
        assertTrue(phone.beside.front());
        assertFalse(type("!"));
        assertEquals("Bridge\n30 oak logs!", String.join("\n", phone.notes.shown().getFirst().lines.stream().map(line -> line.text).toList()));
        assertTrue(down(), "a click on the chat goes there");
        up();
        wait(100);
        assertFalse(phone.beside.front());
        assertTrue(type("x"), "and so do the letters");
        assertTrue(key(GLFW.GLFW_KEY_ENTER));

        // Up from the bottom, home, with the finger leaving the phone on the way.
        to(Canvas.MIDDLE, Canvas.BOTTOM - 2);
        wait(300);
        assertFalse(down());
        for (int i = 1; i <= 10; i++) {
            Vector2f way = place(Canvas.MIDDLE, Canvas.BOTTOM - 2 - i * 8);
            x = way.x;
            y = way.y;
            assertFalse(ScreenMouseEvents.allowMouseDrag(chat).invoker().allowMouseDrag(chat, click(GLFW.GLFW_MOUSE_BUTTON_LEFT), 0, 0));
            wait(16);
        }
        up();
        wait(600);
        assertNull(phone.page(), "home again");

        // The wheel is for whatever is in front.
        phone.open(App.SETTINGS);
        to(40, 80);
        wait(500);
        BufferedImage still = draw(null);
        assertFalse(ScreenMouseEvents.allowMouseScroll(chat).invoker().allowMouseScroll(chat, x / SCALE, y / SCALE, 0, -3));
        assertTrue(different(still, draw("settings"), place(8, 40), place(70, 140)) > 2, "the list has moved");
        x = W - 300;
        wait(60);
        assertTrue(ScreenMouseEvents.allowMouseScroll(chat).invoker().allowMouseScroll(chat, x / SCALE, y / SCALE, 0, -3));

        // The camera doesn't take the mouse away from the chat.
        phone.open(App.CAMERA);
        to(40, 80);
        wait(500);
        draw("camera");
        assertEquals(Phone.Where.HAND, phone.where());
        assertEquals(chat, client.currentScreen);
        assertTrue(phone.beside.front());

        // The chat closes, and there's no finger anymore.
        to(40, 80);
        assertTrue(phone.beside.front());
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE), "always closes the chat");
        ScreenEvents.remove(chat).invoker().onRemove(chat);
        Studio.put("currentScreen", null);
        chat = null;
        wait(60);
        assertFalse(phone.beside.front());
        assertFalse(phone.used());
        assertEquals(Phone.Where.HAND, phone.where());
        TestWorld.putLong(net.minecraft.client.util.Window.class, client.getWindow(), "handle", 0);
        Studio.behind = null;
        texture.close();
        shots.close();
    }
}
