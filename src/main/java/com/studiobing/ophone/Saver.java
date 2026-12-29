package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.JsonElement;

import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Saves files without the game waiting for the disk. What's in them is copied right away, so it can change again while it's being written. */
final class Saver {
    private static final Gson GSON = new Gson();
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(work -> {
        Thread thread = new Thread(work, "oPhone saver");
        thread.setDaemon(true);
        return thread;
    });

    static {
        // Closing the game right after changing something doesn't lose it.
        Runtime.getRuntime().addShutdownHook(new Thread(Saver::finish, "oPhone last save"));
    }

    private Saver() {
    }

    static void write(Path file, Object what) {
        JsonElement copy = GSON.toJsonTree(what);
        WRITER.execute(() -> Kept.write(file, copy));
    }

    /** Waits until everything so far is written. */
    static void finish() {
        try {
            WRITER.submit(() -> {
            }).get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            OPhone.LOG.warn("oPhone couldn't finish saving", e);
        }
    }
}
