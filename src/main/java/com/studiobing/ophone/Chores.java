package com.studiobing.ophone;

import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** What has to do with files happens one after the other on a thread of its own, so saving something never holds up the game. */
final class Chores {
    private static final int PATIENCE = 4;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone files");
        thread.setDaemon(true);
        return thread;
    });

    private Chores() {
    }

    static void later(Runnable what) {
        WORK.execute(() -> {
            try {
                what.run();
            } catch (RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't finish something in the background", e);
            }
        });
    }

    /** @param what nothing may change it anymore */
    static void write(Path file, Object what) {
        later(() -> Kept.write(file, what));
    }

    /** Waits for everything that's still being saved, but not forever. */
    static void finish() {
        try {
            WORK.submit(() -> {
            }).get(PATIENCE, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            OPhone.LOG.warn("oPhone couldn't save everything", e);
        }
    }
}
