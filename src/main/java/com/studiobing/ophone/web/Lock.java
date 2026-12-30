package com.studiobing.ophone.web;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Whether a Chrome is using a folder, and which one. The program that was started can't tell: when the game runs as an administrator on Windows, Chrome starts
 * itself once more without those rights, and the first one ends right away.
 */
final class Lock {
    private interface User extends StdCallLibrary {
        Pointer FindWindowExW(Pointer in, Pointer after, WString kind, WString title);

        int GetWindowThreadProcessId(Pointer window, IntByReference process);
    }

    /** Where windows are that nobody can see. */
    private static final long MESSAGES = -3;

    static boolean used(Path folder) {
        if (!Web.WINDOWS) return owner(folder) > 0;
        // Windows deletes it together with the program that has it open, and nobody else can before that. One that's left from a power cut can be deleted.
        File lock = folder.resolve("lockfile").toFile();
        return lock.exists() && !lock.delete();
    }

    /** The number of the program, or -1. */
    static long owner(Path folder) {
        try {
            long id = Web.WINDOWS ? window(folder) : note(folder);
            return id > 0 && ProcessHandle.of(id).map(ProcessHandle::isAlive).orElse(false) ? id : -1;
        } catch (IOException | RuntimeException | LinkageError e) {
            return -1;
        }
    }

    /** Chrome leaves one in its folder. It stays there after a crash. */
    private static long note(Path folder) throws IOException {
        String note = Files.readSymbolicLink(folder.resolve("SingletonLock")).toString();
        return Long.parseLong(note.substring(note.lastIndexOf('-') + 1));
    }

    /** On Windows it has a hidden window that's called like the folder. */
    private static long window(Path folder) {
        User user = Native.load("user32", User.class);
        Pointer window = user.FindWindowExW(Pointer.createConstant(MESSAGES), null, new WString("Chrome_MessageWindow"), new WString(folder.toString()));
        IntByReference id = new IntByReference();
        return window == null || user.GetWindowThreadProcessId(window, id) == 0 ? -1 : Integer.toUnsignedLong(id.getValue());
    }

    /** Waits until nobody uses it anymore. */
    static boolean free(Path folder, int seconds) throws InterruptedException {
        for (int i = 0; used(folder); i++) {
            if (i >= seconds * 10) return false;
            Thread.sleep(100);
        }
        return true;
    }

    private Lock() {
    }
}
