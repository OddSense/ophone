package com.studiobing.ophone.pocket;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_TextInputEvent;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.channels.SocketChannel;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * The game on the phone, seen from inside. It's the newest one just as it comes from Mojang and knows nothing about a phone: {@link Patch} has only changed
 * the library between it and its window. So whatever it wants from a window, a mouse or a keyboard ends up here.
 *
 * <p>This runs in the other game, so there's nothing in here of this one, and nothing of Fabric.
 */
public final class Inside implements Line.Listener {
    /** Pictures that are on their way at the same time. More would only be late. */
    private static final int FLYING = 2;
    /** Seconds it gets to save its world, once the phone is gone. */
    private static final int SAVES = 60;
    /** Milliseconds it goes on once nobody looks, so its menu can come up, and between two pictures after that. */
    private static final int STOPS = 1500, RESTS = 200;
    /** What the library calls the things that happen. */
    private static final int WINDOW = 0x200, DRAWN = 0x204, RESIZED = 0x206, PIXELS = 0x207, FOCUS = 0x20E, NO_FOCUS = 0x20F, CLOSE = 0x210, KEY_DOWN = 0x300, KEY_UP = 0x301, TEXT = 0x303, MOTION = 0x400, BUTTON_DOWN = 0x401,
        BUTTON_UP = 0x402, WHEEL = 0x403, LAST = 0x4FF;
    private static final long HIDDEN = 8, FULL = 1;
    private static Inside it;

    /** How large the game thinks its window is. */
    private static volatile int wide = 1280, high = 720;

    /** Something that happens in its window. */
    private record Told(int type, Consumer<SDL_Event> what) {
    }

    private record Copy(int buffer, int width, int height, long fence) {
    }

    private final Line line;
    private final ConcurrentLinkedQueue<Told> news = new ConcurrentLinkedQueue<>();
    private final ByteBuffer keys = ByteBuffer.allocateDirect(Keys.MOST);
    private final AtomicInteger flying = new AtomicInteger();
    private final Deque<ByteBuffer> rooms = new ConcurrentLinkedDeque<>();
    private final Deque<Copy> copies = new ArrayDeque<>();
    private final Deque<Integer> buffers = new ArrayDeque<>();
    private long window;
    private int id;
    private int buttons;
    private short with;
    private float mouseX, mouseY;
    private long letters;
    private boolean plays, writes, awake;
    private volatile float loud = 1;
    private float set = 1;
    private int turns, troubles;
    private double[] told = {};
    private volatile boolean away;
    private volatile long left;
    private int canvas, paint, canvasWide, canvasHigh;
    private final Menu menu = new Menu();

    private Inside(SocketChannel to) {
        line = new Line(to, this, "oPhone line");
    }

    /** @param all the game's own start, how large it is, and what it's told */
    public static void main(String[] all) throws Throwable {
        String[] size = all[1].split("x"), door = String.valueOf(System.getenv(Side.DOOR)).split(" ");
        try {
            wide = Integer.parseInt(size[0]);
            high = Integer.parseInt(size[1]);
            SocketChannel to = SocketChannel.open(new InetSocketAddress(InetAddress.getLoopbackAddress(), Integer.parseInt(door[0])));
            to.setOption(StandardSocketOptions.TCP_NODELAY, true);
            long secret = Long.parseUnsignedLong(door[1], 16);
            Inside inside = new Inside(to);
            inside.line.send(Line.Word.HELLO, secret >>> 32, secret & 0xFFFFFFFFL);
            it = inside;
        } catch (IOException | RuntimeException e) {
            // Nobody could ever see this one or close it.
            System.out.println("There's no phone for this game: " + e);
            Runtime.getRuntime().halt(3);
        }
        try {
            Class.forName(all[0]).getMethod("main", String[].class).invoke(null, (Object) Arrays.copyOfRange(all, 2, all.length));
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    // ---------------------------------------------------------------- its window, called by the library

    /** Nobody ever sees it. */
    public static long flags(long flags) {
        if (it != null && !it.awake) {
            it.awake = true;
            if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("mac")) try {
                Awake.stay();
            } catch (Throwable e) {
                System.out.println("The phone's game may be slow: " + e);
            }
        }
        return flags & ~FULL | HIDDEN;
    }

    public static boolean size(long window, IntBuffer across, IntBuffer down) {
        known(window);
        if (across != null) across.put(across.position(), wide);
        if (down != null) down.put(down.position(), high);
        return true;
    }

    public static boolean place(long window, IntBuffer x, IntBuffer y) {
        known(window);
        if (x != null) x.put(x.position(), 0);
        if (y != null) y.put(y.position(), 0);
        return true;
    }

    private static void known(long window) {
        Inside me = it;
        if (me == null || me.window == window) return;
        me.window = window;
        me.id = SDLVideo.SDL_GetWindowID(window);
    }

    /** It can't fill a screen, but it can stop doing so. */
    public static boolean full(long window, boolean is) {
        return !is;
    }

    /** Whether the mouse belongs to it, which is what it wants whenever there's no menu. */
    public static boolean plays(long window, boolean is) {
        if (it != null) it.plays = is;
        return true;
    }

    public static boolean plays(long window) {
        return it != null && it.plays;
    }

    public static boolean writes(long window) {
        if (it != null) it.writes = true;
        return true;
    }

    public static boolean writes(long window, int how) {
        return writes(window);
    }

    public static boolean reads(long window) {
        if (it != null) it.writes = false;
        return true;
    }

    public static boolean writing(long window) {
        return it != null && it.writes;
    }

    public static int mouse(FloatBuffer x, FloatBuffer y) {
        Inside me = it;
        if (me == null) return 0;
        if (x != null) x.put(x.position(), me.mouseX);
        if (y != null) y.put(y.position(), me.mouseY);
        return me.buttons;
    }

    public static ByteBuffer keys() {
        return it == null ? ByteBuffer.allocateDirect(Keys.MOST) : it.keys;
    }

    public static short with() {
        return it == null ? 0 : it.with;
    }

    public static boolean poll(SDL_Event event) {
        Inside me = it;
        if (me == null) return false;
        Told next = me.news.poll();
        if (next != null) {
            MemoryUtil.memSet(event.address(), 0, SDL_Event.SIZEOF);
            event.type(next.type);
            next.what.accept(event);
            return true;
        }
        while (SDLEvents.nSDL_PollEvent(event.address())) {
            int type = event.type();
            // What the system thinks of a window that nobody sees, or of a keyboard that's not for it.
            if (type < WINDOW || type > LAST) return true;
        }
        return false;
    }

    /** It wants nothing to do with what has happened until now. What's still down after that is known anyway. */
    public static void forget(int from, int to) {
        Inside me = it;
        if (me == null) return;
        try (SDL_Event nobody = SDL_Event.calloc()) {
            for (Told one : List.copyOf(me.news)) if (one.type >= from && one.type <= to && me.news.remove(one)) one.what.accept(nobody);
        }
    }

    /** Somebody has to read what it says, and that's only possible in its notes. */
    public static boolean says(int kind, CharSequence title, CharSequence what, long window) {
        System.out.println("The phone's game says: " + title + "\n" + what);
        return true;
    }

    // ---------------------------------------------------------------- its pictures, called by the library

    /** What it draws on its window goes to a place of its own, as there's no window to put it on. */
    public static void bind(int target, int canvas) {
        JNI.callV(target, canvas == 0 && it != null ? it.canvas() : canvas, GL.getCapabilities().glBindFramebuffer);
    }

    /** The newer way to do the same. */
    public static void blit(int from, int to, int x0, int y0, int x1, int y1, int toX0, int toY0, int toX1, int toY1, int what, int how) {
        int read = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING), draw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        bind(GL30C.GL_READ_FRAMEBUFFER, from);
        bind(GL30C.GL_DRAW_FRAMEBUFFER, to);
        GL30C.glBlitFramebuffer(x0, y0, x1, y1, toX0, toY0, toX1, toY1, what, how);
        long own = GL.getCapabilities().glBindFramebuffer;
        JNI.callV(GL30C.GL_READ_FRAMEBUFFER, read, own);
        JNI.callV(GL30C.GL_DRAW_FRAMEBUFFER, draw, own);
    }

    private int canvas() {
        if (canvas != 0 && canvasWide == wide && canvasHigh == high) return canvas;
        long bind = GL.getCapabilities().glBindFramebuffer;
        int read = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING), draw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING), was = GL11C.glGetInteger(GL30C.GL_RENDERBUFFER_BINDING);
        if (canvas == 0) {
            canvas = GL30C.glGenFramebuffers();
            paint = GL30C.glGenRenderbuffers();
        }
        canvasWide = wide;
        canvasHigh = high;
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, paint);
        GL30C.glRenderbufferStorage(GL30C.GL_RENDERBUFFER, GL11C.GL_RGBA8, canvasWide, canvasHigh);
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, was);
        JNI.callV(GL30C.GL_FRAMEBUFFER, canvas, bind);
        GL30C.glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL30C.GL_RENDERBUFFER, paint);
        JNI.callV(GL30C.GL_READ_FRAMEBUFFER, read, bind);
        JNI.callV(GL30C.GL_DRAW_FRAMEBUFFER, draw, bind);
        return canvas;
    }

    /** Instead of putting it on the window. */
    public static boolean swap(long window) {
        known(window);
        Inside me = it;
        if (me == null) return true;
        try {
            me.tell();
            me.loud();
            me.arrive();
            me.copy();
            GL11C.glFlush();
            if (me.away && System.currentTimeMillis() - me.left > STOPS) Thread.sleep(RESTS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | LinkageError e) {
            // The next one gets another try.
            if (me.troubles++ < 5) e.printStackTrace(System.out);
        }
        return true;
    }

    /** Those that the graphics card is done with go to the phone. */
    private void arrive() {
        // Never more than that many behind, as there's no window that would hold it back.
        while (!copies.isEmpty()) {
            Copy next = copies.peek();
            int is = GL32C.glClientWaitSync(next.fence, GL32C.GL_SYNC_FLUSH_COMMANDS_BIT, copies.size() > FLYING ? 100_000_000L : 0);
            if (is == GL32C.GL_TIMEOUT_EXPIRED && copies.size() <= FLYING + 1) return;
            copies.pop();
            GL32C.glDeleteSync(next.fence);
            if (next.buffer != 0) send(next);
        }
    }

    private void send(Copy from) {
        int bytes = from.width * from.height * 4;
        ByteBuffer pixels = rooms.poll();
        if (pixels == null || pixels.capacity() != bytes) pixels = ByteBuffer.allocateDirect(bytes);
        pixels.clear();
        int was = GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING);
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, from.buffer);
        long at = GL30C.nglMapBufferRange(GL21C.GL_PIXEL_PACK_BUFFER, 0, bytes, GL30C.GL_MAP_READ_BIT);
        if (at != 0) {
            opaque(at, MemoryUtil.memAddress(pixels), bytes);
            GL15C.glUnmapBuffer(GL21C.GL_PIXEL_PACK_BUFFER);
        }
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, was);
        buffers.push(from.buffer);
        if (at == 0) {
            flying.decrementAndGet();
            return;
        }
        ByteBuffer sent = pixels;
        line.send(sent, from.width, from.height, () -> rooms.offer(sent));
    }

    private void copy() {
        int buffer = 0;
        if (!away && canvas != 0 && canvasWide == wide && canvasHigh == high && flying.get() < FLYING) {
            flying.incrementAndGet();
            int was = GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING), read = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
            int row = GL11C.glGetInteger(GL11C.GL_PACK_ROW_LENGTH), lines = GL11C.glGetInteger(GL11C.GL_PACK_SKIP_ROWS), first = GL11C.glGetInteger(GL11C.GL_PACK_SKIP_PIXELS);
            buffer = buffers.isEmpty() ? GL15C.glGenBuffers() : buffers.pop();
            GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, buffer);
            GL15C.glBufferData(GL21C.GL_PIXEL_PACK_BUFFER, (long) canvasWide * canvasHigh * 4, GL15C.GL_STREAM_READ);
            bind(GL30C.GL_READ_FRAMEBUFFER, 0);
            pack(0, 0, 0);
            GL11C.glReadPixels(0, 0, canvasWide, canvasHigh, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, 0L);
            pack(row, lines, first);
            bind(GL30C.GL_READ_FRAMEBUFFER, read);
            GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, was);
        }
        copies.add(new Copy(buffer, canvasWide, canvasHigh, GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)));
    }

    private static void pack(int row, int lines, int first) {
        GL11C.glPixelStorei(GL11C.GL_PACK_ROW_LENGTH, row);
        GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_ROWS, lines);
        GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_PIXELS, first);
    }

    /** What the game leaves see-through is black on a window, and would show the phone here. */
    static void opaque(long from, long to, int bytes) {
        for (long i = 0, end = bytes & ~7L; i < end; i += 8) MemoryUtil.memPutLong(to + i, MemoryUtil.memGetLong(from + i) | 0xFF000000FF000000L);
        if ((bytes & 7) != 0) MemoryUtil.memPutInt(to + bytes - 4, MemoryUtil.memGetInt(from + bytes - 4) | 0xFF000000);
    }

    /** What the phone has to know. */
    private void tell() {
        menu.look();
        double[] now = {menu.world ? 1 : 0, plays ? 1 : 0, writes ? 1 : 0, menu.title ? 1 : 0};
        if (Arrays.equals(now, told)) return;
        told = now;
        line.send(Line.Word.NOW, now);
    }

    /** The phone's own volume, on top of what's set in the game. Another pair of headphones starts from the beginning. */
    private void loud() {
        float wanted = away ? 0 : loud;
        if (wanted == set && ++turns % 30 != 0) return;
        try {
            if (AL.getCapabilities() == null) return;
            AL10.alListenerf(AL10.AL_GAIN, wanted);
            set = wanted;
        } catch (IllegalStateException e) {
            // There's no sound yet.
        }
    }

    // ---------------------------------------------------------------- what it's told

    @Override
    public ByteBuffer room(int bytes) {
        throw new IllegalStateException("The phone has no pictures for this game");
    }

    @Override
    public void picture(ByteBuffer pixels, int width, int height) {
    }

    @Override
    public void hear(Line.Word word, double[] values) {
        try {
            act(word, values);
        } catch (ArrayIndexOutOfBoundsException e) {
            System.out.println("The phone said something strange: " + word);
        }
    }

    @Override
    public void gone() {
        leave();
        try {
            Thread.sleep(SAVES * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // Never one that nobody sees and that goes on forever.
        Runtime.getRuntime().halt(4);
    }

    private void leave() {
        up();
        add(CLOSE, event -> event.window().windowID(id));
    }

    private void add(int type, Consumer<SDL_Event> what) {
        news.add(new Told(type, what));
    }

    private void act(Line.Word word, double[] values) {
        switch (word) {
            case TAKEN -> flying.decrementAndGet();
            case SIZE -> {
                int across = (int) values[0], down = (int) values[1];
                add(RESIZED, event -> {
                    wide = across;
                    high = down;
                    event.window().windowID(id).data1(across).data2(down);
                });
                add(PIXELS, event -> event.window().windowID(id).data1(across).data2(down));
            }
            case MOUSE -> {
                float x = (float) values[0], y = (float) values[1];
                add(MOTION, event -> {
                    event.motion().windowID(id).state(buttons).x(x).y(y).xrel(x - mouseX).yrel(y - mouseY);
                    mouseX = x;
                    mouseY = y;
                });
            }
            case MOVE -> {
                float right = (float) values[0], down = (float) values[1];
                add(MOTION, event -> event.motion().windowID(id).state(buttons).x(mouseX).y(mouseY).xrel(right).yrel(down));
            }
            case BUTTON -> button(Keys.button((int) values[0]), values[1] != 0, Keys.with((int) values[2]));
            case WHEEL -> {
                float across = (float) values[0], up = (float) values[1];
                add(WHEEL, event -> event.wheel().windowID(id).x(across).y(up).mouse_x(mouseX).mouse_y(mouseY));
            }
            case KEY -> key(Keys.place((int) values[0]), values[2] != 0, Keys.with((int) values[3]));
            case LETTER -> {
                String letter = Character.toString((int) values[0]);
                add(TEXT, event -> {
                    event.text().windowID(id);
                    // The one before has been read by now.
                    if (letters != 0) MemoryUtil.nmemFree(letters);
                    letters = MemoryUtil.memAddress(MemoryUtil.memUTF8(letter));
                    MemoryUtil.memPutAddress(event.address() + SDL_TextInputEvent.TEXT, letters);
                });
            }
            case VOLUME -> loud = Math.min(1, Math.max(0, (float) values[0]));
            case THERE -> there(values[0] != 0);
            case LEAVE -> leave();
            default -> {
            }
        }
    }

    private void button(int button, boolean down, short mods) {
        add(down ? BUTTON_DOWN : BUTTON_UP, event -> {
            // The phone's finger doesn't know what's held next to it, and the game moves whole stacks with Shift.
            with = (short) (mods | Keys.held(keys));
            int mine = 1 << button - 1;
            buttons = down ? buttons | mine : buttons & ~mine;
            event.button().windowID(id).button((byte) button).down(down).clicks((byte) 1).x(mouseX).y(mouseY);
        });
    }

    private void key(int place, boolean down, short mods) {
        if (place == 0) return;
        add(down ? KEY_DOWN : KEY_UP, event -> {
            boolean was = keys.get(place) != 0;
            keys.put(place, (byte) (down ? 1 : 0));
            // Some systems still count Shift while it's let go, or don't yet while it's pressed.
            with = (short) (Keys.holds(place) ? Keys.held(keys) : mods | Keys.held(keys));
            event.key().windowID(id).scancode(place).key(SDLKeyboard.SDL_GetKeyFromScancode(place, (short) 0, false)).mod(with).down(down).repeat(down && was);
        });
    }

    /** Nothing stays pressed that nobody presses. */
    private void up() {
        add(DRAWN, event -> {
            // Nothing by itself, but by now it's known what's still down.
            event.window().windowID(id);
            for (int i = 1; i < Keys.MOST; i++) if (keys.get(i) != 0) key(i, false, (short) 0);
            for (int i = 1; i <= 5; i++) if ((buttons & 1 << i - 1) != 0) button(i, false, (short) 0);
        });
    }

    /** The phone looks at something else, or is in a pocket. It's like going to another window: the game opens its own menu then. */
    private void there(boolean is) {
        if (!is) {
            up();
            left = System.currentTimeMillis();
        }
        away = !is;
        add(is ? FOCUS : NO_FOCUS, event -> {
            event.window().windowID(id);
            told = new double[0];
        });
    }

    // ---------------------------------------------------------------- what it shows

    /** The only thing that's known about the game itself. If it's called something else one day, the phone can live without it. */
    private static final class Menu {
        private static final String GAME = "net.minecraft.client.Minecraft";
        private Method game, screen;
        private Field level, screens;
        private boolean lost;
        boolean world, title;

        void look() {
            if (lost) return;
            try {
                if (game == null) find();
                Object now = game.invoke(null);
                if (now == null) return;
                Object from = screens.get(now), shown = screen == null || from == null ? from : screen.invoke(from);
                world = level.get(now) != null;
                title = shown != null && shown.getClass().getSimpleName().equals("TitleScreen");
            } catch (ReflectiveOperationException | RuntimeException e) {
                lost = true;
                world = true;
                title = false;
                System.out.println("The phone doesn't know this game's menus: " + e);
            }
        }

        private void find() throws ReflectiveOperationException {
            Class<?> type = Class.forName(GAME);
            level = type.getField("level");
            try {
                screens = type.getField("gui");
                screen = screens.getType().getMethod("screen");
            } catch (ReflectiveOperationException e) {
                // Where it was before.
                screens = type.getField("screen");
                screen = null;
            }
            game = type.getMethod("getInstance");
        }
    }
}
