package com.studiobing.ophone.web;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;

/** Windows only: ties a program to the game, so it's closed with it even when the game crashes. Otherwise a video could go on playing forever. */
final class Leash {
    private interface Kernel extends StdCallLibrary {
        Pointer CreateJobObjectW(Pointer security, Pointer name);

        boolean SetInformationJobObject(Pointer job, int what, Pointer information, int length);

        boolean AssignProcessToJobObject(Pointer job, Pointer process);

        Pointer OpenProcess(int access, boolean inherit, int id);

        boolean CloseHandle(Pointer handle);
    }

    private static final int LIMITS = 9, SIZE = 144, FLAGS_AT = 16, KILL_WHEN_CLOSED = 0x2000, MAY_TIE_AND_END = 0x0101;

    static AutoCloseable on(Process process) {
        try {
            Kernel kernel = Native.load("kernel32", Kernel.class);
            Pointer job = kernel.CreateJobObjectW(null, null);
            if (job == null) return () -> {
            };
            Memory limits = new Memory(SIZE);
            limits.clear();
            limits.setInt(FLAGS_AT, KILL_WHEN_CLOSED);
            kernel.SetInformationJobObject(job, LIMITS, limits, SIZE);
            Pointer handle = kernel.OpenProcess(MAY_TIE_AND_END, false, (int) process.pid());
            if (handle != null) {
                if (!kernel.AssignProcessToJobObject(job, handle)) Web.LOG.warn("oPhone couldn't tie the browser to the game");
                kernel.CloseHandle(handle);
            }
            return () -> kernel.CloseHandle(job);
        } catch (Throwable e) {
            Web.LOG.warn("oPhone couldn't tie the browser to the game", e);
            return () -> {
            };
        }
    }

    private Leash() {
    }
}
