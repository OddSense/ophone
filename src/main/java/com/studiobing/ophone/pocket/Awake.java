package com.studiobing.ophone.pocket;

import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.macosx.ObjCRuntime;

/** A Mac slows down programs that nobody sees, and nobody sees the second game's own window. */
final class Awake {
    /** Something the user is waiting for that has to be on time, but the computer itself may sleep. */
    private static final long WAITS = 0x00FFFFFFL & ~(1L << 20) | 0xFF00000000L;

    private Awake() {
    }

    static void stay() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
            long why = JNI.invokePPPP(ObjCRuntime.objc_getClass("NSString"), ObjCRuntime.sel_getUid("stringWithUTF8String:"), org.lwjgl.system.MemoryUtil.memAddress(stack.UTF8("oPhone")), send);
            long process = JNI.invokePPP(ObjCRuntime.objc_getClass("NSProcessInfo"), ObjCRuntime.sel_getUid("processInfo"), send);
            long activity = JNI.invokePPPPP(process, ObjCRuntime.sel_getUid("beginActivityWithOptions:reason:"), WAITS, why, send);
            // Would end as soon as nobody holds it.
            JNI.invokePPP(activity, ObjCRuntime.sel_getUid("retain"), send);
        }
    }
}
