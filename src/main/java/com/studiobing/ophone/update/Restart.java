package com.studiobing.ophone.update;

import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Closes the game and opens it again, the way the launcher has started it. Every launcher does that in its own way, but Java knows what came out of it. */
public final class Restart {
    /** Where Fabric starts. What launchers put in front of it waits for the launcher, which isn't there the second time. */
    private static final String GAME = "net.fabricmc.loader.impl.launch.knot.KnotClient";
    private static final boolean MAC = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("mac");

    private Restart() {
    }

    /** Whether it could be opened again from here. */
    public static boolean able() {
        try {
            Class.forName(GAME, false, ClassLoader.getSystemClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /**
     * Opens it again as soon as it has closed, which is up to whoever calls this.
     *
     * @param old a file to delete in between
     */
    public static boolean ready(@Nullable Path old) {
        try {
            Relaunch.after(ProcessHandle.current(), java(), command(GAME, game(List.of(FabricLoader.getInstance().getLaunchArguments(false)))), old);
            return true;
        } catch (IOException | RuntimeException e) {
            // Never how the game is started: that has the player's sign-in.
            LoggerFactory.getLogger("oPhone").warn("oPhone couldn't restart the game: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    private static String java() {
        return ProcessHandle.current().info().command().orElseGet(() -> Path.of(System.getProperty("java.home"), "bin", "java").toString());
    }

    public static List<String> command(String main, List<String> arguments) {
        List<String> all = new ArrayList<>();
        all.add(java());
        all.addAll(options(ManagementFactory.getRuntimeMXBean().getInputArguments(), List.of(ProcessHandle.current().info().arguments().orElse(new String[0])), MAC));
        all.add("-cp");
        all.add(System.getProperty("java.class.path"));
        all.add(main);
        all.addAll(arguments);
        return all;
    }

    /**
     * @param known what Java says it was started with
     * @param given what it was really started with, if the system tells. On a Mac, Java keeps a few of these to itself.
     */
    static List<String> options(List<String> known, List<String> given, boolean mac) {
        List<String> all = new ArrayList<>();
        for (String one : known) {
            // The way back to the launcher, and somebody who looks for mistakes in it. Both only work once.
            if (one.startsWith("-Dmodrinth.internal.ipc.") || one.startsWith("-agentlib:jdwp") || one.startsWith("-Xrunjdwp")) continue;
            all.add(one);
        }
        if (!mac) return all;
        for (String one : given) if (one.startsWith("-Xdock:") && !all.contains(one)) all.add(one);
        // Without it, no window ever opens there.
        if (!all.contains("-XstartOnFirstThread")) all.add("-XstartOnFirstThread");
        return all;
    }

    /** Fabric writes its name into one of them each time. */
    public static List<String> game(List<String> arguments) {
        List<String> all = new ArrayList<>(arguments);
        int at = all.indexOf("--versionType");
        if (at < 0 || at + 1 >= all.size()) return all;
        String type = all.get(at + 1);
        if (type.equals("Fabric")) all.set(at + 1, "release");
        else if (type.endsWith("/Fabric")) all.set(at + 1, type.substring(0, type.length() - 7));
        return all;
    }
}
