package com.studiobing.ophone.pocket;

import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDLInit;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLMouse;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/** A small program that uses its window in the same way as the newest Minecraft, and knows just as little about a phone. Nobody may ever see it. */
public final class Plain {
    private static final Path SAID = Path.of("said.txt");
    private static int width, height, canvas, paint;

    private static void say(String line) throws java.io.IOException {
        Files.write(SAID, List.of(line), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private static void must(boolean is) {
        if (!is) throw new IllegalStateException(SDLError.SDL_GetError());
    }

    public static void main(String[] all) throws Exception {
        say("told " + String.join(" ", all));
        // It would be on the screen of whoever tests this.
        if (!SDLVideo.class.getProtectionDomain().getCodeSource().getLocation().getPath().contains("/window-")) System.exit(9);
        must(SDLInit.SDL_Init(SDLInit.SDL_INIT_VIDEO));
        must(SDLVideo.SDL_GL_LoadLibrary((ByteBuffer) null));
        GL.destroy();
        GL.create(SDLVideo::SDL_GL_GetProcAddress);
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_MAJOR_VERSION, 3);
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_MINOR_VERSION, 3);
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_PROFILE_MASK, SDLVideo.SDL_GL_CONTEXT_PROFILE_CORE);
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_FLAGS, SDLVideo.SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG);
        // Asks for a full screen without hiding it, which it must not get.
        long window = SDLVideo.SDL_CreateWindow("Plain", 1300, 600, SDLVideo.SDL_WINDOW_OPENGL | SDLVideo.SDL_WINDOW_RESIZABLE | SDLVideo.SDL_WINDOW_HIGH_PIXEL_DENSITY);
        must(window != 0);
        say("hidden " + ((SDLVideo.SDL_GetWindowFlags(window) & SDLVideo.SDL_WINDOW_HIDDEN) != 0));
        long context = SDLVideo.SDL_GL_CreateContext(window);
        must(context != 0);
        SDLVideo.SDL_GL_MakeCurrent(window, context);
        GL.createCapabilities();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer across = stack.mallocInt(1), down = stack.mallocInt(1);
            must(SDLVideo.SDL_GetWindowSizeInPixels(window, across, down));
            size(across.get(0), down.get(0));
        }
        must(SDLVideo.SDL_ShowWindow(window));
        say("full " + SDLVideo.SDL_SetWindowFullscreen(window, true) + " density " + SDLVideo.SDL_GetWindowPixelDensity(window));
        boolean runs = true;
        int turn = 0;
        Minecraft game = Minecraft.getInstance();
        try (SDL_Event event = SDL_Event.malloc()) {
            while (runs) {
                while (SDLEvents.SDL_PollEvent(event)) {
                    int type = event.type();
                    if (type >= 0x200 && SDLEvents.SDL_GetWindowFromEvent(event) != window && type < 0x500) say("nobody's " + type);
                    switch (type) {
                        case SDLEvents.SDL_EVENT_KEY_DOWN, SDLEvents.SDL_EVENT_KEY_UP -> {
                            var key = event.key();
                            say("key " + SDLKeyboard.SDL_GetScancodeName(key.scancode()) + " " + key.key() + " " + key.mod() + " " + key.down() + " " + key.repeat() + " " + SDLKeyboard.SDL_GetKeyboardState().get(key.scancode()) + " " + SDLKeyboard.SDL_GetModState());
                            if (!key.down()) break;
                            if (key.scancode() == 41) {
                                if (SDLKeyboard.SDL_TextInputActive(window)) SDLKeyboard.SDL_StopTextInput(window);
                                else {
                                    boolean now = SDLMouse.SDL_GetWindowRelativeMouseMode(window);
                                    SDLMouse.SDL_WarpMouseInWindow(window, 5, 5);
                                    must(SDLMouse.SDL_SetWindowRelativeMouseMode(window, !now));
                                    game.gui.shown = now ? "a menu" : null;
                                }
                            }
                            if (key.scancode() == 23) SDLKeyboard.SDL_StartTextInput(window);
                            if (key.scancode() == 69) throw new IllegalStateException("It was told to");
                        }
                        case SDLEvents.SDL_EVENT_TEXT_INPUT -> say("text " + event.text().textString());
                        case SDLEvents.SDL_EVENT_MOUSE_MOTION -> say("mouse " + event.motion().x() + " " + event.motion().y() + " " + event.motion().xrel() + " " + event.motion().yrel());
                        case SDLEvents.SDL_EVENT_MOUSE_WHEEL -> say("wheel " + event.wheel().x() + " " + event.wheel().y());
                        case SDLEvents.SDL_EVENT_MOUSE_BUTTON_DOWN, SDLEvents.SDL_EVENT_MOUSE_BUTTON_UP -> {
                            say("button " + event.button().button() + " " + event.button().down() + " " + event.button().x() + " " + event.button().y() + " " + SDLKeyboard.SDL_GetModState());
                            if (event.button().down() && game.level == null) {
                                game.level = "a world";
                                game.gui.shown = null;
                                must(SDLMouse.SDL_SetWindowRelativeMouseMode(window, true));
                            }
                        }
                        case SDLEvents.SDL_EVENT_WINDOW_RESIZED -> say("window " + event.window().data1() + " " + event.window().data2());
                        case SDLEvents.SDL_EVENT_WINDOW_PIXEL_SIZE_CHANGED -> {
                            size(event.window().data1(), event.window().data2());
                            say("pixels " + width + " " + height);
                        }
                        case SDLEvents.SDL_EVENT_WINDOW_FOCUS_GAINED -> say("focus true");
                        case SDLEvents.SDL_EVENT_WINDOW_FOCUS_LOST -> say("focus false");
                        case SDLEvents.SDL_EVENT_WINDOW_CLOSE_REQUESTED -> runs = false;
                        default -> {
                        }
                    }
                }
                draw(turn++);
                // Like the game, which first goes back to the window and then puts its own picture there.
                GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, 0);
                GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, canvas);
                GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, 0);
                GL30C.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11C.GL_COLOR_BUFFER_BIT, GL11C.GL_NEAREST);
                GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, 0);
                int trouble = GL11C.glGetError();
                if (trouble != 0) say("trouble " + trouble);
                must(SDLVideo.SDL_GL_SwapWindow(window));
                trouble = GL11C.glGetError();
                if (trouble != 0) say("trouble after " + trouble);
                if (turn == 30) say("still hidden " + ((SDLVideo.SDL_GetWindowFlags(window) & SDLVideo.SDL_WINDOW_HIDDEN) != 0));
                Thread.sleep(10);
            }
        }
        SDLVideo.SDL_DestroyWindow(window);
        SDLInit.SDL_Quit();
        say("left");
        System.exit(0);
    }

    private static void size(int wide, int high) {
        width = wide;
        height = high;
        if (canvas == 0) {
            canvas = GL30C.glGenFramebuffers();
            paint = GL30C.glGenRenderbuffers();
        }
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, paint);
        GL30C.glRenderbufferStorage(GL30C.GL_RENDERBUFFER, GL11C.GL_RGBA8, wide, high);
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, canvas);
        GL30C.glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL30C.GL_RENDERBUFFER, paint);
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, 0);
    }

    /** Blue at the top, green at the bottom, a red corner at the lower left, and nothing of it is quite solid. */
    private static void draw(int turn) {
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, canvas);
        GL11C.glClearColor(0, 0, 1, 0.5F);
        GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT);
        GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
        GL11C.glScissor(0, 0, width, height / 2);
        GL11C.glClearColor(0, 1, 0, 0);
        GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT);
        GL11C.glScissor(0, 0, 20, 10);
        GL11C.glClearColor(1, 0, (turn & 1), 0.2F);
        GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT);
        GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
    }
}
