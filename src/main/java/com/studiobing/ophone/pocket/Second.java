package com.studiobing.ophone.pocket;

import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;

/**
 * A second game for the phone: the newest release, with worlds of its own. The phone only has its pictures, and tells it what the finger does. It has no
 * sign-in, because it only ever plays those worlds.
 */
public final class Second implements AutoCloseable {
    public enum State {
        OFF, STARTING, ON,
        /** It didn't start, or stopped without being asked to. */
        FAILED
    }

    /**
     * What's on it right now.
     *
     * @param world  whether there's one
     * @param plays  whether the mouse looks around, and there's no menu
     * @param writes whether letters go somewhere
     * @param title  whether it's the very first menu
     */
    public record Now(boolean world, boolean plays, boolean writes, boolean title) {
        static final Now NOTHING = new Now(false, false, false, false);
    }

    public interface Taker {
        void take(ByteBuffer pixels, int width, int height);
    }

    /** How much of it has been downloaded, in bytes. */
    public record Load(long have, long all) {
        public static final Load NOTHING = new Load(0, -1);

        /** Whether there's something to wait for. */
        public boolean is() {
            return all > 0;
        }
    }

    /** How to start one. */
    public interface Start {
        /** One that's this large, except for the door. May take as long as a download takes. */
        List<String> command(Path home, int wide, int high) throws IOException, InterruptedException;

        default Load gets() {
            return Load.NOTHING;
        }

        /** It has shown something. */
        default void works() {
        }

        /** It has ended without ever showing anything. Returns whether it may be different the next time. */
        default boolean failed() {
            return false;
        }

        /** Nobody needs it anymore. */
        default void clear() {
        }
    }

    private static final Logger LOG = LoggerFactory.getLogger("oPhone");
    /** Seconds until it has to have said something, and until one that's told to leave has to be gone. */
    private static final int KNOCKS = 180, LEAVES = 90;
    /** How many pictures it takes until it's clear that it runs. */
    private static final int PROOF = 120;
    /** For its window library, before it says anything itself: it's no program of its own in the dock, and never comes to the front. */
    private static final Map<String, String> QUIET = Map.of("SDL_MAC_BACKGROUND_APP", "1", "SDL_WINDOW_ACTIVATE_WHEN_SHOWN", "0", "SDL_WINDOW_ACTIVATE_WHEN_RAISED", "0", "SDL_VIDEO_ALLOW_SCREENSAVER", "1");

    private record Picture(ByteBuffer pixels, int width, int height) {
    }

    private final Path home;
    private final Start start;
    private final ConcurrentLinkedDeque<ByteBuffer> rooms = new ConcurrentLinkedDeque<>();
    private volatile State state = State.OFF;
    private volatile Now now = Now.NOTHING;
    private volatile @Nullable Line line;
    private volatile @Nullable Process process;
    private @Nullable Thread worker;
    /** Counts up with every start, so nothing that's left from one before gets in the way. */
    private volatile int turn;
    private int sizeWide, sizeHigh;
    private @Nullable Picture waiting;
    private long pictures;

    public Second(Path home, Start start) {
        this.home = home;
        this.start = start;
    }

    /** @param folder where all the profiles on this computer have it */
    public Second(Path home, Path folder) {
        this(home, new Newest(folder));
    }

    public State state() {
        return state;
    }

    public Now now() {
        return now;
    }

    public Load gets() {
        return state == State.STARTING ? start.gets() : Load.NOTHING;
    }

    /** How many pictures there have been. */
    public synchronized long pictures() {
        return pictures;
    }

    // ---------------------------------------------------------------- starting and ending

    /** Starts it if it isn't there. Returns right away. */
    public synchronized void open(int wide, int high) {
        if (state == State.STARTING || state == State.ON) return;
        state = State.STARTING;
        now = Now.NOTHING;
        pictures = 0;
        sizeWide = wide;
        sizeHigh = high;
        int which = ++turn;
        Thread thread = new Thread(() -> run(which, wide, high), "oPhone second game");
        thread.setDaemon(true);
        worker = thread;
        thread.start();
    }

    private void run(int which, int wide, int high) {
        long secret = new SecureRandom().nextLong();
        try (ServerSocketChannel door = ServerSocketChannel.open().bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))) {
            Files.createDirectories(home);
            List<String> command = start.command(home, wide, high);
            if (which != turn) return;
            ProcessBuilder builder = new ProcessBuilder(command).directory(home.toFile()).redirectErrorStream(true).redirectOutput(home.resolve("start.log").toFile());
            // Java would add these to what it's told, for example a helper of the launcher.
            for (String more : List.of("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS")) builder.environment().remove(more);
            builder.environment().putAll(QUIET);
            builder.environment().put(Side.DOOR, ((InetSocketAddress) door.getLocalAddress()).getPort() + " " + Long.toHexString(secret));
            Process started = builder.start();
            synchronized (this) {
                if (which != turn) {
                    started.destroy();
                    return;
                }
                process = started;
            }
            started.onExit().thenAccept(gone -> ended(which, gone.exitValue()));
            Thread late = new Thread(() -> {
                try {
                    if (!started.waitFor(KNOCKS, TimeUnit.SECONDS) && which == turn && line == null) started.destroyForcibly();
                    door.close();
                } catch (IOException | InterruptedException e) {
                    // Nobody waits for it anymore.
                }
            }, "oPhone second game waits");
            late.setDaemon(true);
            late.start();
            started.onExit().thenRun(() -> shut(door));
            while (line == null && which == turn) {
                SocketChannel guest = door.accept();
                if (!knows(guest, secret)) {
                    guest.close();
                    continue;
                }
                guest.setOption(StandardSocketOptions.TCP_NODELAY, true);
                synchronized (this) {
                    if (which != turn) {
                        guest.close();
                        return;
                    }
                    line = new Line(guest, new Ear(which), "oPhone game");
                    state = State.ON;
                    if (sizeWide != wide || sizeHigh != high) say(Line.Word.SIZE, sizeWide, sizeHigh);
                }
            }
        } catch (InterruptedException e) {
            // Somebody has changed their mind.
        } catch (IOException | RuntimeException e) {
            // Never the command itself.
            if (which != turn || line != null) return;
            LOG.warn("The game on the phone didn't start: {}", e.toString());
            Process started = process;
            if (started != null) started.destroy();
            ended(which, 1);
        }
    }

    private static void shut(ServerSocketChannel door) {
        try {
            door.close();
        } catch (IOException e) {
            // It's only not needed anymore.
        }
    }

    /** Whether it's the one that was started here, and not just any program on this computer. */
    private static boolean knows(SocketChannel guest, long secret) throws IOException {
        ByteBuffer said = ByteBuffer.allocate(24).order(ByteOrder.nativeOrder());
        guest.socket().setSoTimeout(5000);
        var in = guest.socket().getInputStream();
        byte[] bytes = in.readNBytes(24);
        if (bytes.length < 24) return false;
        said.put(bytes).flip();
        return said.getInt() == Line.Word.HELLO.ordinal() && said.getInt() == 16 && said.getDouble() == (double) (secret >>> 32) && said.getDouble() == (double) (secret & 0xFFFFFFFFL);
    }

    private synchronized void ended(int which, int how) {
        if (which != turn || state == State.OFF || state == State.FAILED) return;
        LOG.info("The game on the phone has ended with {}", how);
        // One that never got as far as a picture isn't one that somebody has left.
        boolean never = process != null && pictures == 0;
        state = how == 0 && !never ? State.OFF : State.FAILED;
        clear();
        if (!never || !start.failed()) return;
        state = State.OFF;
        open(sizeWide, sizeHigh);
    }

    private void clear() {
        line = null;
        process = null;
        now = Now.NOTHING;
        waiting = null;
        rooms.clear();
    }

    /** It saves its world and leaves by itself. */
    @Override
    public synchronized void close() {
        Process leaves = process;
        Line last = line;
        // It may still be downloading.
        if (leaves == null && worker != null) worker.interrupt();
        worker = null;
        turn++;
        state = State.OFF;
        clear();
        if (last != null) {
            last.send(Line.Word.LEAVE);
            last.close();
        } else if (leaves != null) leaves.destroy();
        if (leaves == null) return;
        Thread thread = new Thread(() -> {
            try {
                if (!leaves.waitFor(LEAVES, TimeUnit.SECONDS)) leaves.destroyForcibly();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "oPhone second game leaves");
        thread.setDaemon(true);
        thread.start();
    }

    /** What went wrong the last time isn't asked about again. */
    public synchronized void forgive() {
        if (state == State.FAILED) state = State.OFF;
    }

    // ---------------------------------------------------------------- talking

    private final class Ear implements Line.Listener {
        private final int which;

        Ear(int which) {
            this.which = which;
        }

        @Override
        public void hear(Line.Word word, double[] all) {
            if (word != Line.Word.NOW || all.length < 4 || which != turn) return;
            now = new Now(all[0] != 0, all[1] != 0, all[2] != 0, all[3] != 0);
        }

        @Override
        public ByteBuffer room(int bytes) {
            ByteBuffer room = rooms.poll();
            return room != null && room.capacity() == bytes ? room : ByteBuffer.allocateDirect(bytes);
        }

        @Override
        public void picture(ByteBuffer pixels, int width, int height) {
            Picture old;
            synchronized (Second.this) {
                if (which != turn) return;
                old = waiting;
                waiting = new Picture(pixels, width, height);
                if (++pictures == PROOF) {
                    Thread thread = new Thread(start::works, "oPhone second game works");
                    thread.setDaemon(true);
                    thread.start();
                }
            }
            // Nobody has seen that one, but it's not on its way anymore.
            if (old != null) done(old);
        }

        @Override
        public void gone() {
        }
    }

    private void done(Picture picture) {
        rooms.offer(picture.pixels);
        say(Line.Word.TAKEN);
    }

    /** Hands over the newest picture, if there's one that hasn't been taken yet. */
    public boolean take(Taker taker) {
        Picture next;
        synchronized (this) {
            next = waiting;
            waiting = null;
        }
        if (next == null) return false;
        taker.take(next.pixels, next.width, next.height);
        done(next);
        return true;
    }

    private void say(Line.Word word, double... values) {
        Line to = line;
        if (to != null) to.send(word, values);
    }

    /** It can also be told while it's still starting, and hears it as soon as it's there. */
    public synchronized void size(int wide, int high) {
        sizeWide = wide;
        sizeHigh = high;
        say(Line.Word.SIZE, wide, high);
    }

    /** In pixels of its picture. */
    public void mouse(double x, double y) {
        say(Line.Word.MOUSE, x, y);
    }

    public void move(double right, double down) {
        say(Line.Word.MOVE, right, down);
    }

    public void button(int button, boolean down, int with) {
        say(Line.Word.BUTTON, button, down ? 1 : 0, with);
    }

    public void wheel(double sideways, double up) {
        say(Line.Word.WHEEL, sideways, up);
    }

    public void key(int key, int code, boolean down, int with) {
        say(Line.Word.KEY, key, code, down ? 1 : 0, with);
    }

    public void letter(int letter, int with) {
        say(Line.Word.LETTER, letter, with);
    }

    public void volume(float volume) {
        say(Line.Word.VOLUME, volume);
    }

    /** Whether somebody looks at it. */
    public void there(boolean is) {
        say(Line.Word.THERE, is ? 1 : 0);
    }

    // ---------------------------------------------------------------- how it's started

    /** Whoever's changing the mod doesn't get a whole game with every start. */
    public static boolean able() {
        return !FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    /** Frees what it takes on the disk. Its worlds stay. */
    public void remove() {
        close();
        Thread thread = new Thread(start::clear, "oPhone second game goes");
        thread.setDaemon(true);
        thread.start();
    }

    /** What this game here knows is only asked for once it's there. */
    private static final class Newest implements Start {
        private final Path folder;
        private @Nullable Shelf shelf;

        Newest(Path folder) {
            this.folder = folder;
        }

        private synchronized Shelf shelf() {
            if (shelf != null) return shelf;
            FabricLoader loader = FabricLoader.getInstance();
            List<String> own = List.of(loader.getLaunchArguments(true));
            int at = own.indexOf("--assetsDir");
            var client = net.minecraft.client.MinecraftClient.getInstance();
            var who = client == null ? null : client.getSession();
            Shelf.Player player = who == null || who.getUuidOrNull() == null ? null : new Shelf.Player(who.getUsername(), who.getUuidOrNull().toString().replace("-", ""));
            String version = loader.getModContainer("ophone").map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("0");
            return shelf = new Shelf(folder, at < 0 || at + 1 >= own.size() ? null : Path.of(own.get(at + 1)), Shelf.Source.MOJANG, player, version);
        }

        @Override
        public List<String> command(Path home, int wide, int high) throws IOException, InterruptedException {
            settings(FabricLoader.getInstance().getGameDir().resolve("options.txt"), home.resolve("options.txt"));
            return shelf().command(home, wide, high);
        }

        @Override
        public synchronized Load gets() {
            return shelf == null ? Load.NOTHING : shelf.gets();
        }

        @Override
        public void works() {
            shelf().works();
        }

        @Override
        public boolean failed() {
            return shelf().failed();
        }

        @Override
        public void clear() {
            Shelf.clear(folder);
        }
    }

    private static final String FLAT = "renderClouds:\"fast\"", FLUFFY = "renderClouds:\"true\"";

    /** The very first time it's set up like the other one, but for a phone. After that it has its own. */
    static void settings(Path from, Path to) throws IOException {
        // Flat clouds were what it had at first. Whoever still has them gets the others once, and can change them back.
        Path fluffy = to.resolveSibling("clouds.txt");
        if (Files.exists(to)) {
            if (Files.exists(fluffy)) return;
            String now = Files.readString(to);
            if (now.contains(FLAT)) Files.writeString(to, now.replace(FLAT, FLUFFY));
            Files.createFile(fluffy);
            return;
        }
        List<String> all = new ArrayList<>();
        if (Files.isRegularFile(from)) for (String line : Files.readAllLines(from)) {
            String name = line.split(":", 2)[0];
            if (name.startsWith("key_") && !name.contains(".ophone.") || name.startsWith("modelPart_")
                || Set.of("version", "lang", "mouseSensitivity", "invertYMouse", "invertXMouse", "mainHand", "soundDevice", "fov", "bobView", "autoJump", "chatOpacity").contains(name)) all.add(line);
        }
        all.addAll(List.of("onboardAccessibility:false", "tutorialStep:none", "skipMultiplayerWarning:true", "joinedFirstServer:true", "pauseOnLostFocus:true", "fullscreen:false", "enableVsync:false", "maxFps:60",
            "renderDistance:7", "simulationDistance:5", "entityDistanceScaling:0.75", "mipmapLevels:2", "guiScale:0", "narrator:0", "inactivityFpsLimit:\"minimized\"", "realmsNotifications:false", "telemetryOptInExtra:false",
            "particles:1", "biomeBlendRadius:1", FLUFFY, "graphicsPreset:\"custom\"", "preferredGraphicsBackend:\"opengl\""));
        Files.write(to, all);
        if (!Files.exists(fluffy)) Files.createFile(fluffy);
    }
}
