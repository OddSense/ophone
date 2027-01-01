import java.io.*; import java.nio.file.*; import java.util.*; import java.util.jar.*; import java.util.stream.*;
import org.objectweb.asm.*; import org.objectweb.asm.tree.*;
/** KnotCheck version mod.jar : attaches every hook of the mod to the real game code, and starts the mod itself as early as the game does. No game is started, nothing opens. */
public class KnotCheck {
    public static void main(String[] a) throws Throwable {
        TreeMap<String, List<String>> targets = new TreeMap<>(); List<String> ours = new ArrayList<>(); Map<String,Integer> handlers = new TreeMap<>(); Set<String> others = new HashSet<>();
        try (JarFile j = new JarFile(a[1])) {
            for (JarEntry e : Collections.list(j.entries())) {
                if (!e.getName().endsWith(".class")) continue;
                ClassNode n = new ClassNode(); new ClassReader(j.getInputStream(e).readAllBytes()).accept(n, 0);
                boolean mixin = false;
                List<AnnotationNode> notes = Optional.ofNullable(n.invisibleAnnotations).orElse(List.of());
                // Hooks into another mod only count if that one is there.
                boolean other = notes.stream().anyMatch(an -> an.desc.endsWith("/Pseudo;"));
                for (AnnotationNode an : notes) if (an.desc.endsWith("/Mixin;")) {
                    mixin = true;
                    for (int i = 0; i < an.values.size(); i += 2) for (Object v : an.values.get(i + 1) instanceof List<?> l ? l : List.of()) {
                        String t = v instanceof Type ty ? ty.getClassName() : v.toString().replace('/', '.');
                        if (other) others.add(t);
                        targets.computeIfAbsent(t, k -> new ArrayList<>()).add(n.name);
                        for (MethodNode m : n.methods) if (m.name.startsWith("ophone$")) handlers.merge(t, 1, Integer::sum);
                    }
                }
                if (!mixin && !n.name.contains("/mixin/")) ours.add(n.name.replace('/', '.'));
            }
        }
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        ClassLoader cl = knot.init(new String[]{"--version", a[0], "--gameDir", "."});
        Thread.currentThread().setContextClassLoader(cl);
        int bad = 0, hooks = 0;
        for (var t : targets.entrySet()) try {
            if (others.contains(t.getKey()) && cl.getResource(t.getKey().replace('.', '/') + ".class") == null) { System.out.println("not here: " + t.getKey()); continue; }
            Class<?> c = Class.forName(t.getKey(), false, cl);
            int got = 0; for (var m : c.getDeclaredMethods()) if (m.getName().contains("ophone$") || m.getName().contains("$ophone_$")) got++;
            hooks += got;
            if (got < handlers.getOrDefault(t.getKey(), 0)) { bad++; System.out.println("MISSING in " + t.getKey() + ": " + got + " of " + handlers.get(t.getKey())); }
        } catch (Throwable e) { bad++; System.out.println("FAILED " + t); e.printStackTrace(System.out); }
        // This one is never touched without Simple Voice Chat.
        if (cl.getResource("de/maxhenkel/voicechat/net/Packet.class") == null) ours.removeIf(o -> o.endsWith(".SimpleVoice"));
        else System.out.println("Simple Voice Chat is here");
        // This one only ever runs in the phone's own Minecraft, where its window library is.
        ours.removeIf(o -> o.startsWith("com.studiobing.ophone.pocket.Inside"));
        for (String o : ours) try { Class.forName(o, false, cl).getDeclaredMethods(); } catch (Throwable e) { bad++; System.out.println("FAILED " + o + " " + e); }
        try { start(cl); System.out.println("started"); } catch (Throwable e) { bad++; while (e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null) e = e.getCause(); System.out.println("FAILED to start: " + e); e.printStackTrace(System.out); }
        System.out.println("RESULT " + targets.size() + " game classes, " + hooks + " hooks attached, " + ours.size() + " own classes, " + bad + " problems");
        if (a.length > 2) { Class<?> x = Class.forName(a[2], true, cl); x.getMethod("main", String[].class).invoke(null, (Object) Arrays.copyOfRange(a, 3, a.length)); }
        System.exit(bad);
    }
    /** What the game does with the mod before it has a window or graphics: anything that needs those too early fails here, and would stop the real game before its menu. */
    static void start(ClassLoader cl) throws Throwable {
        Class.forName("net.minecraft.class_155", true, cl).getMethod("method_36208").invoke(null);
        // From here on the game writes everything that's printed into its log.
        PrintStream out = System.out;
        Class.forName("net.minecraft.class_2966", true, cl).getMethod("method_12851").invoke(null);
        System.setOut(out);
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        Class<?> game = Class.forName("net.minecraft.class_310", true, cl);
        var unsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); unsafe.setAccessible(true);
        Object client = ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(game);
        for (var f : game.getDeclaredFields()) {
            boolean one = java.lang.reflect.Modifier.isStatic(f.getModifiers());
            if (one ? f.getType() != game : f.getType() != File.class) continue;
            f.setAccessible(true);
            f.set(one ? null : client, one ? client : loader.getGameDir().toFile());
        }
        for (String kind : List.of("main", "client")) for (var point : loader.getEntrypointContainers(kind, Object.class)) {
            if (!point.getProvider().getMetadata().getId().equals("ophone")) continue;
            Object mod = point.getEntrypoint();
            mod.getClass().getMethod(kind.equals("main") ? "onInitialize" : "onInitializeClient").invoke(mod);
        }
    }
}
