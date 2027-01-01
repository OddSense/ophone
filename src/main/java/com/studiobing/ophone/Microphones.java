package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Line;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The microphones this computer has, by their names. To look for them opens none of them, but it can take a moment. */
final class Microphones {
    /** The one somebody has chosen, or null for the one that's chosen in the computer's own settings. */
    static volatile @Nullable String chosen;
    /** Tests have others. */
    static volatile Finder finder = Microphones::find;
    private static volatile List<String> names = List.of();
    private static volatile boolean looking;

    interface Finder {
        Map<String, Mixer.Info> find();
    }

    private Microphones() {
    }

    /** The ones that were there when somebody looked last. */
    static List<String> names() {
        return names;
    }

    /** Looks again, on another thread. */
    static void look() {
        if (looking) return;
        looking = true;
        Thread.ofVirtual().start(() -> {
            try {
                names = List.copyOf(finder.find().keySet());
            } catch (RuntimeException | LinkageError e) {
                OPhone.LOG.warn("oPhone can't look for microphones: {}", e.toString());
            } finally {
                looking = false;
            }
        });
    }

    /** Null if nobody has chosen one, or if it's unplugged. */
    static Mixer.@Nullable Info get() {
        String name = chosen;
        return name == null ? null : finder.find().get(name);
    }

    private static Map<String, Mixer.Info> find() {
        Map<String, Mixer.Info> all = new LinkedHashMap<>();
        for (Mixer.Info one : AudioSystem.getMixerInfo()) {
            if (!usual(one.getName()) && hears(AudioSystem.getMixer(one))) all.putIfAbsent(name(one.getName(), one.getDescription()), one);
        }
        return all;
    }

    private static boolean hears(Mixer mixer) {
        for (Line.Info line : mixer.getTargetLineInfo()) if (line.getLineClass() == TargetDataLine.class) return true;
        return false;
    }

    /** Whether it only stands for the one that's chosen in the computer's own settings. */
    static boolean usual(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).matches("default( .*)?|primary sound .*");
    }

    /** On Linux it's a number for programs, and what people call it is behind it. */
    static String name(String name, String about) {
        if (!name.matches(".* \\[\\w+:\\d+,\\d+]")) return name.strip();
        String[] parts = about.replaceFirst("^Direct Audio Device: ", "").split(", ");
        List<String> kept = new ArrayList<>();
        for (String part : parts) if (!part.isBlank() && !kept.contains(part.strip()) && kept.size() < 2) kept.add(part.strip());
        return kept.isEmpty() ? name.strip() : String.join(" ", kept);
    }
}
