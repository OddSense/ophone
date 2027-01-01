package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Everything the player has lifted out of a photo, to send it or to stick it onto something. Each one is a picture of its own with nothing around it, so
 * it stays when the photo it's from is deleted. The name of its file is when it was last used, as the newest is always the first.
 */
final class Stickers {
    /** How large one can be, and how many there are at most. */
    static final int LARGEST = 480, MOST = 200;
    private static final int SHOWN = 60;

    /** Where they are, and where those in messages are. */
    private final Path folder, messages;
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone stickers");
        thread.setDaemon(true);
        return thread;
    });
    /** Newest first. Null until somebody has looked. */
    private @Nullable List<Path> all;
    /** What's on the graphics chip, the longest unused first. Null while it's being read. */
    private final Map<Path, Photos.@Nullable Shown> shown = new LinkedHashMap<>(16, 0.75F, true);
    private int number;

    Stickers(Path folder, Path messages) {
        this.folder = folder;
        this.messages = messages;
    }

    /** Newest first. */
    List<Path> all() {
        if (all != null) return all;
        List<Path> found = new ArrayList<>();
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                files.filter(file -> file.getFileName().toString().matches("\\d{1,19}\\.png")).sorted((one, other) -> Long.compare(time(other), time(one))).forEach(found::add);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't read the stickers", e);
            }
        }
        return all = found;
    }

    private static long time(Path file) {
        String name = file.getFileName().toString();
        try {
            return Long.parseLong(name.substring(0, name.length() - 4));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private Path fresh() {
        long now = Math.max(System.currentTimeMillis(), all().isEmpty() ? 0 : time(all().getFirst()) + 1);
        return folder.resolve(now + ".png");
    }

    /** One more, cut out already, which belongs to nobody else anymore. Says what it's called, or null if it couldn't be saved. */
    void add(NativeImage cut, @Nullable Consumer<@Nullable Path> done) {
        Path file = fresh();
        all().addFirst(file);
        run(() -> {
            boolean fine = false;
            try (cut) {
                Files.createDirectories(folder);
                NativeImage fitting = fit(cut);
                try {
                    fitting.writeTo(file);
                } finally {
                    if (fitting != cut) fitting.close();
                }
                fine = true;
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save a sticker", e);
            }
            boolean there = fine;
            MinecraftClient.getInstance().execute(() -> {
                if (!there) all().remove(file);
                // It may have been asked for before it was there.
                shown.remove(file);
                while (all().size() > MOST) remove(all().getLast());
                if (done != null) done.accept(there ? file : null);
            });
        });
    }

    /** Whether that's the picture of a sticker, and not a photo. */
    boolean is(Path file) {
        return file.getFileName().toString().endsWith(".png") && (folder.equals(file.getParent()) || messages.equals(file.getParent()));
    }

    /** It was used, so it's the first one. Returns what it's called from now on. */
    Path used(Path one) {
        if (!all().remove(one)) return one;
        Path next = fresh();
        all().addFirst(next);
        if (shown.containsKey(one)) shown.put(next, shown.remove(one));
        run(() -> {
            try {
                Files.move(one, next);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't rename a sticker", e);
            }
        });
        return next;
    }

    void remove(Path one) {
        all().remove(one);
        Photos.Shown old = shown.remove(one);
        if (old != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(old.id());
        run(() -> {
            try {
                Files.deleteIfExists(one);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't delete a sticker", e);
            }
        });
    }

    /** Something with its file, after everything before it is done, and never on the game's own thread. */
    void run(Runnable what) {
        try {
            work.execute(what);
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    /** What there is to see of it, or null for the moment until it has been read. Where nothing is, it's clear. */
    Photos.@Nullable Shown shown(Path one) {
        if (shown.containsKey(one)) return shown.get(one);
        shown.put(one, null);
        run(() -> {
            try (var in = Files.newInputStream(one)) {
                NativeImage image = NativeImage.read(in);
                MinecraftClient.getInstance().execute(() -> {
                    if (!shown.containsKey(one) || shown.get(one) != null) {
                        image.close();
                        return;
                    }
                    var id = OPhone.id("sticker/" + number++);
                    MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "oPhone sticker", image));
                    shown.put(one, new Photos.Shown(id, image.getWidth(), image.getHeight()));
                });
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't open a sticker: {}", e.getClass().getSimpleName());
            }
        });
        var textures = MinecraftClient.getInstance().getTextureManager();
        while (shown.size() > SHOWN) {
            var oldest = shown.entrySet().iterator().next();
            if (oldest.getValue() != null) textures.destroyTexture(oldest.getValue().id());
            shown.remove(oldest.getKey());
        }
        return null;
    }

    /** No larger than one can be. Every new pixel is the average of the old ones it stands for, by how much of them is there. */
    static NativeImage fit(NativeImage from) {
        int wide = from.getWidth(), high = from.getHeight(), most = Math.max(wide, high);
        if (most <= LARGEST) return from;
        int width = Math.max(1, Math.round((float) wide * LARGEST / most)), height = Math.max(1, Math.round((float) high * LARGEST / most));
        NativeImage to = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            int y1 = (int) ((long) y * high / height), y2 = Math.max(y1 + 1, (int) ((long) (y + 1) * high / height));
            for (int x = 0; x < width; x++) {
                int x1 = (int) ((long) x * wide / width), x2 = Math.max(x1 + 1, (int) ((long) (x + 1) * wide / width)), count = (x2 - x1) * (y2 - y1);
                long red = 0, green = 0, blue = 0, there = 0;
                for (int j = y1; j < y2; j++) for (int i = x1; i < x2; i++) {
                    int color = from.getColorArgb(i, j), alpha = color >>> 24;
                    red += (long) (color >> 16 & 255) * alpha;
                    green += (long) (color >> 8 & 255) * alpha;
                    blue += (long) (color & 255) * alpha;
                    there += alpha;
                }
                to.setColorArgb(x, y, there == 0 ? 0 : (int) (there / count) << 24 | (int) (red / there) << 16 | (int) (green / there) << 8 | (int) (blue / there));
            }
        }
        return to;
    }
}
