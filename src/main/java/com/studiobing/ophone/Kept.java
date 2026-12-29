package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Files that nobody wants to lose, like notes. */
final class Kept {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private Kept() {
    }

    /** What's the matter, for the log. The files of conversations have the names of players, and nobody else needs to know who's writing with whom. */
    private static void warn(String what, Path file, Exception why) {
        boolean quiet = file.getParent() != null && file.getParent().endsWith("talks");
        if (quiet) OPhone.LOG.warn("oPhone couldn't {} a conversation: {}", what, why.getClass().getSimpleName());
        else OPhone.LOG.warn("oPhone couldn't {} {}", what, file.getFileName(), why);
    }

    /** Null if there's none yet. One that can't be read stays next to the new one, so what's in it isn't gone. */
    static <T> @Nullable T read(Path file, Class<T> type) {
        if (!Files.isRegularFile(file)) return null;
        try {
            return GSON.fromJson(Files.readString(file), type);
        } catch (IOException | JsonParseException e) {
            warn("read", file, e);
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException also) {
                warn("put aside", file, also);
            }
            return null;
        }
    }

    /** All of it or nothing, also when the game stops in the middle of it. */
    static void write(Path file, Object what) {
        Path next = file.resolveSibling(file.getFileName() + ".new");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(next, GSON.toJson(what));
            try {
                Files.move(next, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            warn("save", file, e);
        }
    }
}
