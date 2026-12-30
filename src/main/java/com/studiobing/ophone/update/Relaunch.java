package com.studiobing.ophone.update;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Starts the game again after it has closed. It runs as a small program of its own that outlives the game, so it knows nothing but Java itself, and all
 * of it has to be in this one class. How the game is started has the player's sign-in in it, which is why that's handed over directly and never saved.
 */
public final class Relaunch {
    private static final int CLOSES = 180, TRIES = 40;

    private Relaunch() {
    }

    /**
     * @param command what starts the game
     * @param old     a file to delete in between, or null
     */
    static void after(ProcessHandle game, String java, List<String> command, Path old) throws IOException {
        Path folder = Files.createTempDirectory("ophone-restart");
        String name = Relaunch.class.getName().replace('.', '/') + ".class";
        Path copy = folder.resolve(name);
        Files.createDirectories(copy.getParent());
        try (InputStream in = Relaunch.class.getResourceAsStream("Relaunch.class")) {
            if (in == null) throw new IOException("a part of oPhone is missing");
            Files.copy(in, copy);
        }
        Process helper = new ProcessBuilder(java, "-Xmx32m", "-Djava.awt.headless=true", "-cp", folder.toString(), Relaunch.class.getName(), folder.toString())
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (DataOutputStream to = new DataOutputStream(helper.getOutputStream())) {
            to.writeLong(game.pid());
            say(to, old == null ? "" : old.toString());
            to.writeInt(command.size());
            for (String one : command) say(to, one);
        }
    }

    private static void say(DataOutputStream to, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        to.writeInt(bytes.length);
        to.write(bytes);
    }

    private static String hear(DataInputStream from) throws IOException {
        return new String(from.readNBytes(from.readInt()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        long game;
        String old;
        List<String> command = new ArrayList<>();
        try (DataInputStream from = new DataInputStream(System.in)) {
            game = from.readLong();
            old = hear(from);
            for (int left = from.readInt(); left > 0; left--) command.add(hear(from));
        }
        var running = ProcessHandle.of(game);
        // It never comes to an end, and nobody wants it twice.
        if (running.isPresent()) running.get().onExit().get(CLOSES, TimeUnit.SECONDS);
        // Windows takes a moment until a file isn't in use anymore. If it stays, the new version deletes it.
        File file = old.isEmpty() ? null : new File(old);
        for (int i = 0; i < TRIES && file != null && file.exists() && !file.delete(); i++) Thread.sleep(250);
        new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        File own = new File(args[0], Relaunch.class.getName().replace('.', '/') + ".class");
        for (File at = own; at != null && !at.equals(new File(args[0]).getParentFile()); at = at.getParentFile()) at.delete();
    }
}
