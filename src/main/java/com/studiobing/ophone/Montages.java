package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/** Everything that's being put together in Clips, one file each. */
final class Montages {
    private final Path folder;
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone clips");
        thread.setDaemon(true);
        return thread;
    });
    /** The one that was changed last comes first. */
    private List<Montage> all = List.of();
    private boolean read;

    Montages(Path folder) {
        this.folder = folder;
    }

    List<Montage> all() {
        if (!read) {
            read = true;
            work.execute(() -> {
                List<Montage> found = new ArrayList<>();
                try (Stream<Path> files = Files.list(folder)) {
                    for (Path file : files.filter(one -> one.getFileName().toString().endsWith(".json")).toList()) {
                        Montage one = Kept.read(file, Montage.class);
                        String name = file.getFileName().toString();
                        if (one != null) found.add(one.mended(name.substring(0, name.length() - 5)));
                    }
                } catch (IOException e) {
                    // There are none yet.
                }
                MinecraftClient.getInstance().execute(() -> {
                    found.addAll(all);
                    all = sorted(found);
                });
            });
        }
        return all;
    }

    private static List<Montage> sorted(List<Montage> some) {
        return some.stream().sorted(Comparator.comparingLong((Montage one) -> one.changed).reversed()).toList();
    }

    void keep(Montage one) {
        one.changed = System.currentTimeMillis();
        if (one.id.isEmpty()) {
            String id = Long.toString(one.changed, 36);
            int more = 0;
            while (find(id + (more == 0 ? "" : "_" + more)) != null) more++;
            one.id = id + (more == 0 ? "" : "_" + more);
        }
        List<Montage> now = new ArrayList<>(all);
        if (!now.contains(one)) now.add(one);
        all = sorted(now);
        // It goes on changing while this is written.
        Montage copy = one.copy();
        work.execute(() -> Kept.write(folder.resolve(copy.id + ".json"), copy));
    }

    private @Nullable Montage find(String id) {
        for (Montage one : all) if (one.id.equals(id)) return one;
        return null;
    }

    void delete(Montage one) {
        all = all.stream().filter(other -> other != one).toList();
        work.execute(() -> {
            try {
                Files.deleteIfExists(folder.resolve(one.id + ".json"));
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't delete a project", e);
            }
        });
    }

    Montage duplicate(Montage one) {
        Montage copy = one.copy();
        copy.id = "";
        keep(copy);
        return copy;
    }
}
