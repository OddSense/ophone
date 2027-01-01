package com.studiobing.ophone.pocket;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Nothing of the game itself is changed for the phone, only a few methods of the open library (LWJGL) between it and its window. They ask {@link Inside}
 * instead of the system. The changed ones are written into a small file of their own that Java looks into first.
 */
final class Patch {
    private enum How {
        /** The same method in {@link Inside} is asked instead. */
        ASK,
        /** That one is told first. */
        TELL,
        /** The last number goes through that one first. */
        CHANGE,
        /** It always works, and does nothing. */
        YES,
        /** A window that the phone knows nothing about. Better no game than one that suddenly pops up. */
        NO
    }

    /** @param needed without it, the game would be seen, or the phone would show nothing */
    private record Change(String type, String method, String shape, How how, String asks, boolean needed) {
    }

    private static final String SDL = "org/lwjgl/sdl/", GL = "org/lwjgl/opengl/", INSIDE = "com/studiobing/ophone/pocket/Inside";
    private static final String TWO_WHOLE = "(JLjava/nio/IntBuffer;Ljava/nio/IntBuffer;)Z", TWO = "(Ljava/nio/FloatBuffer;Ljava/nio/FloatBuffer;)I";
    private static final List<Change> CHANGES = new ArrayList<>();
    /** What runs inside the other game. */
    static final List<String> OWN = List.of("Inside", "Inside$1", "Inside$Told", "Inside$Copy", "Inside$Menu", "Line", "Line$Word", "Line$Listener", "Line$Out", "Side", "Awake", "Keys");

    private static void needs(String type, String method, String shape, How how, String asks) {
        CHANGES.add(new Change(type, method, shape, how, asks, true));
    }

    private static void may(String type, String method, String shape, How how, String asks) {
        CHANGES.add(new Change(type, method, shape, how, asks, false));
    }

    static {
        String video = SDL + "SDLVideo", mouse = SDL + "SDLMouse", keyboard = SDL + "SDLKeyboard", events = SDL + "SDLEvents", box = SDL + "SDLMessageBox";
        needs(video, "nSDL_CreateWindow", "(JIIJ)J", How.CHANGE, "flags");
        needs(video, "SDL_ShowWindow", "(J)Z", How.YES, null);
        needs(video, "SDL_GetWindowSizeInPixels", TWO_WHOLE, How.ASK, "size");
        needs(video, "SDL_GL_SwapWindow", "(J)Z", How.ASK, "swap");
        may(video, "SDL_GetWindowSize", TWO_WHOLE, How.ASK, "size");
        may(video, "SDL_GetWindowPosition", TWO_WHOLE, How.ASK, "place");
        may(video, "SDL_SetWindowFullscreen", "(JZ)Z", How.ASK, "full");
        for (String one : List.of("SDL_RaiseWindow", "SDL_MaximizeWindow", "SDL_MinimizeWindow", "SDL_RestoreWindow", "SDL_SyncWindow")) may(video, one, "(J)Z", How.YES, null);
        for (String one : List.of("SDL_SetWindowMouseGrab", "SDL_SetWindowKeyboardGrab", "SDL_SetWindowBordered", "SDL_SetWindowAlwaysOnTop", "SDL_SetWindowFocusable")) may(video, one, "(JZ)Z", How.YES, null);
        for (String one : List.of("SDL_SetWindowSize", "SDL_SetWindowPosition", "SDL_ShowWindowSystemMenu")) may(video, one, "(JII)Z", How.YES, null);
        may(video, "SDL_FlashWindow", "(JI)Z", How.YES, null);
        may(video, "SDL_GetWindowPixelDensity", "(J)F", How.YES, null);
        may(video, "SDL_GetWindowDisplayScale", "(J)F", How.YES, null);
        may(video, "SDL_GL_SetSwapInterval", "(I)Z", How.YES, null);
        may(video, "SDL_CreateWindowWithProperties", "(I)J", How.NO, null);
        may(video, "SDL_CreatePopupWindow", "(JIIIIJ)J", How.NO, null);

        needs(mouse, "SDL_SetWindowRelativeMouseMode", "(JZ)Z", How.ASK, "plays");
        needs(mouse, "SDL_WarpMouseInWindow", "(JFF)V", How.YES, null);
        may(mouse, "SDL_GetWindowRelativeMouseMode", "(J)Z", How.ASK, "plays");
        may(mouse, "SDL_WarpMouseGlobal", "(FF)Z", How.YES, null);
        may(mouse, "SDL_CaptureMouse", "(Z)Z", How.YES, null);
        may(mouse, "SDL_SetCursor", "(J)Z", How.YES, null);
        may(mouse, "SDL_ShowCursor", "()Z", How.YES, null);
        may(mouse, "SDL_HideCursor", "()Z", How.YES, null);
        may(mouse, "SDL_GetMouseState", TWO, How.ASK, "mouse");
        may(mouse, "SDL_GetGlobalMouseState", TWO, How.ASK, "mouse");

        needs(keyboard, "SDL_StartTextInput", "(J)Z", How.ASK, "writes");
        needs(keyboard, "SDL_StopTextInput", "(J)Z", How.ASK, "reads");
        needs(keyboard, "SDL_GetKeyboardState", "()Ljava/nio/ByteBuffer;", How.ASK, "keys");
        needs(keyboard, "SDL_GetModState", "()S", How.ASK, "with");
        may(keyboard, "SDL_StartTextInputWithProperties", "(JI)Z", How.ASK, "writes");
        may(keyboard, "SDL_TextInputActive", "(J)Z", How.ASK, "writing");
        may(keyboard, "SDL_ClearComposition", "(J)Z", How.YES, null);
        may(keyboard, "nSDL_SetTextInputArea", "(JJI)Z", How.YES, null);

        needs(events, "SDL_PollEvent", "(Lorg/lwjgl/sdl/SDL_Event;)Z", How.ASK, "poll");
        may(events, "SDL_FlushEvents", "(II)V", How.TELL, "forget");

        may(box, "SDL_ShowSimpleMessageBox", "(ILjava/lang/CharSequence;Ljava/lang/CharSequence;J)Z", How.ASK, "says");
        may(box, "nSDL_ShowSimpleMessageBox", "(IJJJ)Z", How.YES, null);
        may(box, "nSDL_ShowMessageBox", "(JJ)Z", How.YES, null);

        needs(GL + "GL30C", "glBindFramebuffer", "(II)V", How.ASK, "bind");
        for (String one : List.of("GL45C", "ARBDirectStateAccess")) needs(GL + one, "glBlitNamedFramebuffer", "(IIIIIIIIIIII)V", How.ASK, "blit");
    }

    /**
     * @param libraries everything the game comes with
     * @param java      the version of Java it runs with
     * @return the file that has to be in front of them
     */
    static Path write(List<Path> libraries, int java, Path folder) throws IOException {
        Map<String, byte[]> all = new LinkedHashMap<>();
        for (String own : OWN) {
            try (InputStream in = Patch.class.getResourceAsStream(own + ".class")) {
                if (in == null) throw new IOException(own + " is missing in oPhone");
                all.put(INSIDE.substring(0, INSIDE.lastIndexOf('/') + 1) + own + ".class", in.readAllBytes());
            }
        }
        for (String type : CHANGES.stream().map(Change::type).distinct().toList()) {
            List<Change> mine = CHANGES.stream().filter(one -> one.type.equals(type)).toList();
            byte[] before = find(libraries, type + ".class", java);
            if (before == null) {
                if (mine.stream().anyMatch(Change::needed)) throw new IOException("This Minecraft has no " + type);
                continue;
            }
            all.put(type + ".class", change(before, mine));
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (var one : all.entrySet()) {
                ZipEntry entry = new ZipEntry(one.getKey());
                // The same content is always the same file.
                entry.setTimeLocal(LocalDateTime.of(2000, 1, 1, 0, 0));
                out.putNextEntry(entry);
                out.write(one.getValue());
            }
        }
        Path to = folder.resolve("window-" + print(bytes.toByteArray()) + ".jar");
        if (Files.isRegularFile(to) && Files.size(to) == bytes.size()) return to;
        Files.createDirectories(folder);
        Path half = Files.createTempFile(folder, "window", ".part");
        Files.write(half, bytes.toByteArray());
        Files.move(half, to, StandardCopyOption.REPLACE_EXISTING);
        return to;
    }

    private static String print(byte[] all) {
        try {
            return HexFormat.of().formatHex(Arrays.copyOf(MessageDigest.getInstance("SHA-1").digest(all), 6));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Some files have another one for newer versions of Java inside, which would be taken instead. */
    private static byte[] find(List<Path> libraries, String name, int java) throws IOException {
        String own = name.startsWith(SDL) ? "sdl" : "opengl";
        for (Path library : libraries) {
            if (!library.getFileName().toString().contains(own)) continue;
            try (ZipFile zip = new ZipFile(library.toFile())) {
                ZipEntry entry = null;
                for (int version = java; version >= 9 && entry == null; version--) entry = zip.getEntry("META-INF/versions/" + version + "/" + name);
                if (entry == null) entry = zip.getEntry(name);
                if (entry == null) continue;
                try (InputStream in = zip.getInputStream(entry)) {
                    return in.readAllBytes();
                }
            }
        }
        return null;
    }

    private static byte[] change(byte[] before, List<Change> changes) throws IOException {
        List<Change> left = new ArrayList<>(changes);
        ClassWriter to = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        try {
            new ClassReader(before).accept(new ClassVisitor(Opcodes.ASM9, to) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String shape, String signature, String[] problems) {
                    Change mine = left.stream().filter(one -> one.method.equals(name) && one.shape.equals(shape)).findFirst().orElse(null);
                    if (mine == null) return super.visitMethod(access, name, shape, signature, problems);
                    left.remove(mine);
                    MethodVisitor out = super.visitMethod(access & ~Opcodes.ACC_NATIVE, name, shape, signature, problems);
                    return mine.how == How.TELL || mine.how == How.CHANGE ? first(out, mine) : instead(out, mine);
                }
            }, 0);
        } catch (RuntimeException e) {
            throw new IOException("This Minecraft's library can't be read: " + e, e);
        }
        for (Change one : left) if (one.needed) throw new IOException("This Minecraft has no " + one.method);
        return to.toByteArray();
    }

    private static MethodVisitor first(MethodVisitor out, Change change) {
        return new MethodVisitor(Opcodes.ASM9, out) {
            @Override
            public void visitCode() {
                super.visitCode();
                if (change.how == How.TELL) {
                    arguments(this, change.shape);
                    visitMethodInsn(Opcodes.INVOKESTATIC, INSIDE, change.asks, change.shape, false);
                    return;
                }
                Type[] all = Type.getArgumentTypes(change.shape);
                Type last = all[all.length - 1];
                int at = Arrays.stream(all).mapToInt(Type::getSize).sum() - last.getSize();
                visitVarInsn(last.getOpcode(Opcodes.ILOAD), at);
                visitMethodInsn(Opcodes.INVOKESTATIC, INSIDE, change.asks, Type.getMethodDescriptor(last, last), false);
                visitVarInsn(last.getOpcode(Opcodes.ISTORE), at);
            }
        };
    }

    private static void arguments(MethodVisitor out, String shape) {
        int at = 0;
        for (Type one : Type.getArgumentTypes(shape)) {
            out.visitVarInsn(one.getOpcode(Opcodes.ILOAD), at);
            at += one.getSize();
        }
    }

    /** What was in it isn't read anymore. */
    private static MethodVisitor instead(MethodVisitor out, Change change) {
        Type back = Type.getReturnType(change.shape);
        out.visitCode();
        switch (change.how) {
            case ASK -> {
                arguments(out, change.shape);
                out.visitMethodInsn(Opcodes.INVOKESTATIC, INSIDE, change.asks, change.shape, false);
                out.visitInsn(back.getOpcode(Opcodes.IRETURN));
            }
            case NO -> {
                out.visitTypeInsn(Opcodes.NEW, "java/lang/IllegalStateException");
                out.visitInsn(Opcodes.DUP);
                out.visitLdcInsn("There's no window like this on the phone");
                out.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "(Ljava/lang/String;)V", false);
                out.visitInsn(Opcodes.ATHROW);
            }
            default -> {
                if (back.getSort() == Type.FLOAT) out.visitInsn(Opcodes.FCONST_1);
                else if (back.getSort() != Type.VOID) out.visitInsn(Opcodes.ICONST_1);
                out.visitInsn(back.getOpcode(Opcodes.IRETURN));
            }
        }
        out.visitMaxs(0, 0);
        out.visitEnd();
        return null;
    }

    private Patch() {
    }
}
