package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The photos and videos: ordinary files in a folder next to the game's screenshots. Reading and writing them never holds up the game. What was thrown
 * away and what photos were before they were changed is in folders of its own in there.
 */
final class Photos {
    /** Every photo is three wide and four high. */
    static final float SHAPE = 0.75F;
    /** How long a deleted one can still be taken back, in days. */
    static final int KEPT = 30;
    private static final int SMALL = 160, LARGE = 1080, MOST = 320, FRAME = 96, LARGEST = 2048, WHOLE = 100_000;
    static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");

    record Shown(Identifier id, int width, int height) {
    }

    /** What's in the folder, newest first. */
    private record Found(List<Path> all, List<Path> deleted) {
    }

    private final Path folder, bin, originals, small, seen, live;
    final Facts facts;
    /** What changes something comes one after the other. */
    private final ExecutorService work = Executors.newSingleThreadExecutor(Photos::thread);
    /** What was asked for last is what somebody's looking at, so that comes first. */
    private final ExecutorService look = new ThreadPoolExecutor(2, 2, 1, TimeUnit.MINUTES, new LinkedBlockingDeque<>() {
        @Override
        public boolean offer(Runnable one) {
            return offerFirst(one);
        }
    }, Photos::thread);
    private volatile List<Path> all = List.of(), pictures = List.of(), deleted = List.of(), screenshots = List.of();
    /** What's on the graphics chip, the longest unused first. Null while it's being read. */
    private final Map<String, @Nullable Shown> shown = new LinkedHashMap<>(16, 0.75F, true);
    /** Counts up with every change of a photo, so what's still being read of the one before doesn't count anymore. */
    private final Map<String, Integer> versions = new HashMap<>();
    private final Map<Path, Long> times = new HashMap<>();
    private int number;
    private boolean read;
    /** Counts up whenever there are other ones or something else is known about one. */
    int changes;

    private static Thread thread(Runnable task) {
        Thread thread = new Thread(task, "oPhone photos");
        thread.setDaemon(true);
        return thread;
    }

    Photos(Path folder) {
        this.folder = folder;
        bin = folder.resolve("deleted");
        originals = folder.resolve("originals");
        small = folder.resolve(".small");
        seen = folder.resolve(".seen");
        live = folder.resolve(".live");
        facts = new Facts(folder);
    }

    /** Newest first, with the videos. */
    List<Path> all() {
        return all;
    }

    /** All of them that don't move. */
    List<Path> pictures() {
        return pictures;
    }

    /** What was thrown away, which is gone after a while. */
    List<Path> deleted() {
        return deleted;
    }

    /** The ones the game itself has taken. They're only looked at. */
    List<Path> screenshots() {
        return screenshots;
    }

    Path folder() {
        return folder;
    }

    static boolean video(Path photo) {
        return photo.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mov");
    }

    private static boolean picture(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg");
    }

    /** Whether it's one of the phone's own, that can be changed. */
    boolean mine(Path photo) {
        return folder.equals(photo.getParent());
    }

    // ---------------------------------------------------------------- when it was

    /** From the name of the file, or from the file if it has one of its own. In milliseconds. */
    long time(Path photo) {
        return times.computeIfAbsent(photo, one -> {
            LocalDateTime named = named(one);
            if (named != null) return named.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            try {
                return Files.getLastModifiedTime(one).toMillis();
            } catch (IOException e) {
                return 0L;
            }
        });
    }

    LocalDateTime when(Path photo) {
        return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(time(photo)), ZoneId.systemDefault());
    }

    private static @Nullable LocalDateTime named(Path photo) {
        String name = photo.getFileName().toString();
        try {
            return name.length() < 19 ? null : LocalDateTime.parse(name.substring(0, 19), NAME);
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    /** Which one of the same second it is. */
    private static int which(Path photo) {
        String name = photo.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot > 20 && name.charAt(19) == '_') {
            try {
                return Integer.parseInt(name.substring(20, dot));
            } catch (NumberFormatException e) {
                return 1;
            }
        }
        return 1;
    }

    private List<Path> list(Path from) {
        try (Stream<Path> files = Files.list(from)) {
            List<Path> found = new ArrayList<>(files.filter(file -> picture(file) || video(file)).toList());
            Map<Path, Long> when = new HashMap<>();
            for (Path one : found) {
                LocalDateTime named = named(one);
                try {
                    when.put(one, named != null ? named.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() : Files.getLastModifiedTime(one).toMillis());
                } catch (IOException e) {
                    when.put(one, 0L);
                }
            }
            found.sort(Comparator.comparing((Path one) -> when.get(one)).thenComparing(Photos::which).reversed());
            return List.copyOf(found);
        } catch (IOException e) {
            // There are none yet.
            return List.of();
        }
    }

    // ---------------------------------------------------------------- what there is

    /** Looks what's in the folder, as they're the player's own files. */
    void refresh() {
        work.execute(() -> {
            if (!read) {
                read = true;
                facts.read();
                mend();
                films();
            }
            Found found = found();
            MinecraftClient.getInstance().execute(() -> set(found));
        });
    }

    private Found found() {
        List<Path> gone = new ArrayList<>(list(bin));
        long now = System.currentTimeMillis();
        gone.removeIf(photo -> {
            long since = facts.of(photo).deleted;
            if (since == 0 || now - since < TimeUnit.DAYS.toMillis(KEPT)) return false;
            erase(photo);
            return true;
        });
        gone.sort(Comparator.comparing((Path photo) -> facts.of(photo).deleted).reversed());
        return new Found(list(folder), List.copyOf(gone));
    }

    private void set(Found found) {
        all = found.all;
        deleted = found.deleted;
        pictures = found.all.stream().filter(photo -> !video(photo)).toList();
        changes++;
    }

    /** The game's own ones, which may be thousands. */
    void lookAround() {
        Path parent = folder.toAbsolutePath().getParent();
        if (parent == null || !parent.getFileName().toString().equals("screenshots")) return;
        work.execute(() -> {
            List<Path> found = list(parent);
            MinecraftClient.getInstance().execute(() -> {
                screenshots = found;
                changes++;
            });
        });
    }

    /** Videos that were being filmed when the game stopped. */
    private void mend() {
        try (Stream<Path> files = Files.list(folder)) {
            for (Path part : files.filter(file -> file.getFileName().toString().endsWith(".mov" + Reel.PART)).toList()) {
                Path mended = Reel.mend(part);
                if (mended != null) length(mended);
            }
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.info("oPhone found no videos to mend");
        }
    }

    /** What was still being made when the game stopped is made again once somebody needs it. And a film that's there makes a Live Photo, even if nobody had written that down yet. */
    private void films() {
        if (!Files.isDirectory(live)) return;
        boolean any = false;
        try (Stream<Path> files = Files.list(live)) {
            for (Path one : files.toList()) {
                String name = one.getFileName().toString();
                if (!name.endsWith(".mov")) {
                    Files.deleteIfExists(one);
                    continue;
                }
                Path photo = folder.resolve(name.substring(0, name.length() - 4));
                if (name.endsWith(MADE) || facts.of(photo).live != null || !exists(photo)) continue;
                Facts.Fact fact = facts.mine(photo);
                fact.live = Motion.LIVE;
                fact.still = LiveTape.AROUND;
                any = true;
            }
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.info("oPhone couldn't look through the Live Photos");
        }
        if (any) facts.write();
    }

    private void length(Path video) throws IOException {
        try (Reel reel = Reel.open(video)) {
            Facts.Fact fact = facts.mine(video);
            fact.length = reel.length;
            fact.width = reel.width;
            fact.height = reel.height;
        }
    }

    /** How long a video is, in milliseconds. One that was put into the folder by hand is looked at first. */
    int length(Path video, boolean now) {
        int known = facts.of(video).length;
        if (known > 0 || !now) return known;
        String key = "length/" + video.getFileName();
        if (shown.containsKey(key)) return 0;
        shown.put(key, null);
        look.execute(() -> {
            try {
                length(video);
            } catch (IOException e) {
                OPhone.LOG.info("{} isn't a video of the phone", video.getFileName());
            }
        });
        return 0;
    }

    // ---------------------------------------------------------------- new ones

    /** A name for right now that no other one has. */
    Path fresh(String ending) {
        String name = LocalDateTime.now().format(NAME);
        Path file = folder.resolve(name + ending);
        for (int i = 2; taken(file); i++) file = folder.resolve(name + "_" + i + ending);
        return file;
    }

    /** Also not one that's deleted, as it could come back. */
    private boolean taken(Path file) {
        String name = file.getFileName().toString();
        return Files.exists(file) || Files.exists(bin.resolve(name)) || Files.exists(folder.resolve(name + Reel.PART));
    }

    /** Which part of a window ends up on a photo: left, top, width and height. It's what the viewfinder shows, and rounding never takes it over an edge. */
    static int[] part(int window, int high, float zoom) {
        int height = Within.of(Math.round(Math.min(high, window / SHAPE) / zoom), 1, high), width = Within.of(Math.round(height * SHAPE), 1, window);
        return new int[]{(window - width) / 2, (high - height) / 2, width, height};
    }

    /**
     * Saves the middle of a picture of the whole window.
     *
     * @param light how much brighter or darker it is, from -1 to 1
     */
    void save(NativeImage window, float zoom, float light, Facts.Fact fact, Consumer<Path> done) {
        work.execute(() -> {
            try (window; NativeImage photo = middle(window, zoom)) {
                lit(photo, light);
                add(photo, fresh(".png"), fact, done);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save a photo", e);
            }
        });
    }

    private static NativeImage middle(NativeImage window, float zoom) {
        int[] part = part(window.getWidth(), window.getHeight(), zoom);
        NativeImage photo = new NativeImage(part[2], part[3], false);
        window.copyRect(photo, part[0], part[1], 0, 0, part[2], part[3], false, false);
        return photo;
    }

    private static void lit(NativeImage photo, float light) {
        Grade grade = new Grade();
        grade.set(Grade.Knob.EXPOSURE, light);
        grade.apply(photo.imageId(), photo.getWidth(), photo.getHeight());
    }

    /**
     * Saves a portrait. The finished one is an ordinary photo for everything else, and what it was made of is kept next to it.
     *
     * @param measured how far away everything in the window is, as {@link Gauge} writes it
     */
    void portrait(NativeImage window, NativeImage measured, float zoom, float light, Facts.Fact fact, Portrait how, Consumer<Path> done) {
        work.execute(() -> {
            try (window; measured; NativeImage photo = middle(window, zoom); NativeImage far = middle(measured, zoom)) {
                lit(photo, light);
                Depth depth = Depth.of(far);
                Files.createDirectories(originals);
                // The same name for all of it, even if the next second has begun by then.
                Path file = fresh(".png");
                photo.writeTo(originals.resolve(file.getFileName()));
                depth.write(seen, file);
                fact.portrait = how;
                try (NativeImage finished = Bokeh.make(photo, depth, how, how.style())) {
                    add(finished, file, fact, done);
                }
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save a portrait", e);
            }
        });
    }

    /** Saves a panorama, all of it. They're so large that they'd take forever as anything else than this. */
    void panorama(NativeImage photo, float light, Facts.Fact fact, Consumer<Path> done) {
        work.execute(() -> {
            try (photo) {
                lit(photo, light);
                add(photo, fresh(".jpg"), fact, done);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save a panorama", e);
            }
        });
    }

    /** All of a picture that's nobody else's anymore. */
    void keep(NativeImage photo, Facts.Fact fact, Consumer<Path> done) {
        work.execute(() -> {
            try (photo) {
                // Nothing on a screen is clear.
                for (long at = photo.imageId() + 3, end = photo.imageId() + 4L * photo.getWidth() * photo.getHeight(); at < end; at += 4) org.lwjgl.system.MemoryUtil.memPutByte(at, (byte) 255);
                add(photo, fresh(".png"), fact, done);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save a screenshot", e);
            }
        });
    }

    private void add(NativeImage photo, Path file, Facts.Fact fact, @Nullable Consumer<@Nullable Path> done) throws IOException {
        Files.createDirectories(folder);
        // Half of one never shows up.
        Path next = folder.resolve(file.getFileName() + ".new");
        write(photo, next, file);
        // First, or somebody who's very quick could open it before anything's known about it.
        if (fact.scene != null) fact.scene.write(seen, file);
        fact.scene = null;
        Files.move(next, file);
        fact.width = photo.getWidth();
        fact.height = photo.getHeight();
        added(file, fact, done);
    }

    private static void write(NativeImage photo, Path to, Path as) throws IOException {
        if (as.getFileName().toString().endsWith(".png")) photo.writeTo(to);
        else Files.write(to, Jpeg.pack(photo, 93));
    }

    /** A video that's in the folder already. One that can't be read is none. */
    void add(Path video, Facts.Fact fact, @Nullable Consumer<@Nullable Path> done) {
        work.execute(() -> {
            try {
                facts.put(video, fact);
                try {
                    if (fact.slow != null) slow(video, fact.slow);
                } catch (IOException | RuntimeException e) {
                    // As fast as it was is better than nothing.
                    OPhone.LOG.warn("oPhone couldn't make a video slower", e);
                    fact.slow = null;
                }
                length(video);
                added(video, fact, done);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't add a video", e);
                if (done != null) MinecraftClient.getInstance().execute(() -> done.accept(null));
            }
        });
    }

    /** Makes the video that everybody sees out of what was filmed, which moves to the originals first. */
    private void slow(Path video, Slow how) throws IOException {
        Path filmed = originals.resolve(video.getFileName()), next = originals.resolve(video.getFileName() + ".new");
        Files.createDirectories(originals);
        how.make(Files.exists(filmed) ? filmed : video, next);
        if (!Files.exists(filmed)) Files.move(video, filmed);
        Files.move(next, video, StandardCopyOption.REPLACE_EXISTING);
        Files.deleteIfExists(tiny(video));
    }

    /** Another part of a video is slow from now on. */
    void slow(Path video, Slow how, Runnable done) {
        work.execute(() -> {
            try {
                slow(video, how);
                facts.mine(video).slow = how;
                length(video);
                facts.write();
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't make a video slower", e);
            }
            MinecraftClient.getInstance().execute(() -> {
                forget(video);
                changes++;
                done.run();
            });
        });
    }

    private void added(Path file, Facts.Fact fact, @Nullable Consumer<@Nullable Path> done) {
        facts.put(file, fact);
        facts.write();
        Found found = found();
        MinecraftClient.getInstance().execute(() -> {
            set(found);
            if (done != null) done.accept(file);
        });
    }

    // ---------------------------------------------------------------- the player's own pictures

    private volatile boolean choosing;
    /** Gets told how many pictures and videos were added. */
    @Nullable Consumer<Integer> onAdded;

    private static final String[] KINDS = {"*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp", "*.webp", "*.heic", "*.mov", "*.mp4", "*.m4v"};

    /** Opens the computer's own window to choose pictures that should be on the phone too. */
    void choose() {
        if (choosing) return;
        choosing = true;
        Thread window = new Thread(() -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer kinds = stack.mallocPointer(KINDS.length);
                for (String kind : KINDS) kinds.put(stack.UTF8(kind));
                kinds.flip();
                String chosen = TinyFileDialogs.tinyfd_openFileDialog(Canvas.say("add_photos"), "", kinds, Canvas.say("photos_videos"), true);
                if (chosen == null || chosen.isEmpty()) return;
                List<Path> files = new ArrayList<>();
                for (String one : chosen.split("\\|")) files.add(Path.of(one));
                MinecraftClient.getInstance().execute(() -> bring(files));
            } catch (RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't ask for pictures", e);
            } finally {
                choosing = false;
            }
        }, "oPhone files");
        window.setDaemon(true);
        window.start();
    }

    /** Turns other videos into ones the phone can play, if there's a way to. It gets the file, where to put it, and what to run after that. */
    @Nullable BiConsumer<Path, Consumer<@Nullable Path>> turner;

    /** Copies files from the computer into the library. */
    void bring(List<Path> files) {
        List<Path> videos = files.stream().filter(file -> file.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(mp4|m4v|webm)")).toList();
        List<Path> others = files.stream().filter(file -> !videos.contains(file) && Files.isRegularFile(file)).toList();
        for (Path video : videos) if (turner != null) turner.accept(video, made -> {
            tell(made == null ? 0 : 1);
        });
        if (others.isEmpty()) {
            if (videos.isEmpty() || turner == null) tell(0);
            return;
        }
        work.execute(() -> {
            int count = 0;
            for (Path file : others) if (bring(file)) count++;
            facts.write();
            Found found = found();
            int added = count;
            MinecraftClient.getInstance().execute(() -> {
                set(found);
                if (added > 0 || videos.isEmpty()) tell(added);
            });
        });
    }

    private void tell(int count) {
        if (onAdded != null) onAdded.accept(count);
    }

    private boolean bring(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        Facts.Fact fact = new Facts.Fact();
        fact.imported = true;
        try {
            Files.createDirectories(folder);
            if (name.endsWith(".mov")) {
                try (Reel reel = Reel.open(file)) {
                    fact.length = reel.length;
                    fact.width = reel.width;
                    fact.height = reel.height;
                } catch (IOException e) {
                    // Another kind of video in the same kind of file.
                    BiConsumer<Path, Consumer<@Nullable Path>> to = turner;
                    if (to != null) MinecraftClient.getInstance().execute(() -> to.accept(file, made -> {
                        tell(made == null ? 0 : 1);
                    }));
                    return false;
                }
                Path to = fresh(".mov"), next = folder.resolve(to.getFileName() + ".new");
                Files.copy(file, next, StandardCopyOption.REPLACE_EXISTING);
                Files.move(next, to);
                facts.put(to, fact);
                return true;
            }
            if (Files.size(file) > 200_000_000) return false;
            byte[] data = Files.readAllBytes(file);
            NativeImage image = Jpeg.tried(data);
            if (image == null) image = foreign(file);
            if (image == null) return false;
            image = Jpeg.upright(image, Jpeg.turned(data));
            try {
                int longer = Math.max(image.getWidth(), image.getHeight());
                if (longer > LARGEST) {
                    NativeImage fitting = shrink(image, Math.max(1, Math.round((float) image.getWidth() * LARGEST / longer)));
                    image.close();
                    image = fitting;
                }
                fact.width = image.getWidth();
                fact.height = image.getHeight();
                // A photo from a real camera is much smaller this way.
                boolean photo = name.matches(".*\\.(jpe?g|heic|webp)");
                Path to = fresh(photo ? ".jpg" : ".png"), next = folder.resolve(to.getFileName() + ".new");
                if (photo) Files.write(next, Jpeg.pack(image, 92));
                else image.writeTo(next);
                Files.move(next, to);
                facts.put(to, fact);
                return true;
            } finally {
                image.close();
            }
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't add {}", name, e);
            return false;
        }
    }

    /** Kinds of pictures the game can't read, but a Mac can. */
    private static @Nullable NativeImage foreign(Path file) throws IOException {
        Path program = Path.of("/usr/bin/sips");
        if (!Files.isExecutable(program)) return null;
        Path to = Files.createTempFile("ophone", ".png");
        try {
            Process process = new ProcessBuilder(program.toString(), "-s", "format", "png", file.toAbsolutePath().toString(), "--out", to.toString())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!process.waitFor(20, TimeUnit.SECONDS)) process.destroyForcibly();
            return Files.size(to) == 0 ? null : Jpeg.tried(Files.readAllBytes(to));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            Files.deleteIfExists(to);
        }
    }

    // ---------------------------------------------------------------- what's done with them

    /** Changes what's known about some of them, and saves that. */
    void change(List<Path> photos, Consumer<Facts.Fact> how) {
        synchronized (facts) {
            for (Path photo : photos) how.accept(facts.mine(photo));
        }
        changes++;
        keep();
    }

    void keep() {
        work.execute(facts::write);
    }

    void delete(Path photo) {
        delete(List.of(photo));
    }

    /** It's still there for a while. */
    void delete(List<Path> photos) {
        move(photos, bin, System.currentTimeMillis());
    }

    void recover(List<Path> photos) {
        move(photos, folder, 0);
    }

    private void move(List<Path> photos, Path to, long deleted) {
        List<Path> own = photos.stream().filter(photo -> !to.equals(photo.getParent())).toList();
        Found now = new Found(all.stream().filter(photo -> !own.contains(photo)).toList(), this.deleted.stream().filter(photo -> !own.contains(photo)).toList());
        set(now);
        work.execute(() -> {
            for (Path photo : own) {
                try {
                    Files.createDirectories(to);
                    Files.move(photo, to.resolve(photo.getFileName()));
                    facts.mine(photo).deleted = deleted;
                } catch (IOException e) {
                    OPhone.LOG.warn("oPhone couldn't move a photo", e);
                }
            }
            facts.write();
            Found found = found();
            MinecraftClient.getInstance().execute(() -> set(found));
        });
    }

    /** For good. */
    void erase(List<Path> photos) {
        set(new Found(all, deleted.stream().filter(photo -> !photos.contains(photo)).toList()));
        work.execute(() -> {
            photos.forEach(this::erase);
            facts.write();
        });
    }

    private void erase(Path photo) {
        try {
            Files.deleteIfExists(photo);
            Files.deleteIfExists(originals.resolve(photo.getFileName()));
            Files.deleteIfExists(tiny(photo));
            Files.deleteIfExists(Scene.file(seen, photo));
            Files.deleteIfExists(Depth.file(seen, photo));
            Files.deleteIfExists(Cutouts.file(seen, photo));
            Files.deleteIfExists(film(photo, false));
            Files.deleteIfExists(film(photo, true));
            facts.forget(photo);
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't delete a photo", e);
        }
    }

    /** A second one that's the same. */
    void duplicate(List<Path> photos, Runnable done) {
        work.execute(() -> {
            for (Path photo : photos) {
                try {
                    String name = photo.getFileName().toString();
                    Path to = fresh(name.substring(name.lastIndexOf('.')));
                    Files.copy(photo, to);
                    Facts.Fact from = facts.of(photo), fact = new Facts.Fact();
                    fact.home = from.home;
                    fact.biome = from.biome;
                    fact.dimension = from.dimension;
                    fact.x = from.x;
                    fact.y = from.y;
                    fact.z = from.z;
                    fact.with = new ArrayList<>(from.with);
                    // Something that's made of two pictures or videos can only be changed later if the copy has both.
                    boolean whole = (from.portrait != null || from.slow != null || from.live != null) && Files.exists(originals.resolve(photo.getFileName()));
                    if (whole) {
                        Files.copy(originals.resolve(photo.getFileName()), originals.resolve(to.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                        if (Files.exists(Depth.file(seen, photo))) Files.copy(Depth.file(seen, photo), Depth.file(seen, to), StandardCopyOption.REPLACE_EXISTING);
                        fact.portrait = from.portrait;
                        fact.slow = from.slow;
                        fact.edit = from.edit == null ? null : from.edit.copy();
                    }
                    if (from.live != null && Files.exists(film(photo, false))) {
                        Files.copy(film(photo, false), film(to, false), StandardCopyOption.REPLACE_EXISTING);
                        fact.live = from.live;
                        fact.still = from.still;
                    }
                    fact.around = from.around;
                    fact.lapse = from.lapse;
                    fact.seen = new ArrayList<>(whole ? from.seen : from.tags());
                    if (whole || from.edit == null || from.height == 0) fact.shape = from.shape;
                    else fact.shape = (float) from.width / from.height;
                    fact.selfie = from.selfie;
                    fact.screen = from.screen;
                    fact.made = from.made;
                    fact.zoom = from.zoom;
                    fact.length = from.length;
                    fact.width = from.width;
                    fact.height = from.height;
                    facts.put(to, fact);
                    // It's as if the copy had been taken the way it looks now.
                    Scene scene = Scene.read(seen, photo);
                    if (scene != null) (whole || from.edit == null ? scene : scene.edited(from.edit, from.shape)).write(seen, to);
                    if ((whole || from.edit == null) && Files.exists(Cutouts.file(seen, photo))) Files.copy(Cutouts.file(seen, photo), Cutouts.file(seen, to), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    OPhone.LOG.warn("oPhone couldn't copy a photo", e);
                }
            }
            facts.write();
            Found found = found();
            MinecraftClient.getInstance().execute(() -> {
                set(found);
                done.run();
            });
        });
    }

    // ---------------------------------------------------------------- changing one

    /** Reads what a photo was before anybody changed it, as large as it is. Close it after that. */
    void original(Path photo, int width, Consumer<@Nullable NativeImage> then) {
        look.execute(() -> {
            NativeImage image = null;
            try {
                Path before = originals.resolve(photo.getFileName());
                image = Jpeg.read(Files.readAllBytes(Files.exists(before) ? before : photo));
                if (Files.exists(before)) image = exposed(photo, image);
                image = fit(image, width);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't open a photo", e);
            }
            NativeImage opened = image;
            MinecraftClient.getInstance().execute(() -> then.accept(opened));
        });
    }

    /** Reads a photo as it is now or the start of a video, with other colors. Close it after that. */
    void now(Path photo, int width, Grade grade, Consumer<@Nullable NativeImage> then) {
        look.execute(() -> {
            NativeImage image = null;
            try {
                image = fit(Jpeg.read(still(photo, 0)), width);
                grade.apply(image.imageId(), image.getWidth(), image.getHeight());
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't open a photo", e);
            }
            NativeImage opened = image;
            MinecraftClient.getInstance().execute(() -> then.accept(opened));
        });
    }

    /** Saves it with its changes. Without any it's what it was. */
    void edit(Path photo, Edit edit, Runnable done) {
        Edit how = edit.copy();
        work.execute(() -> {
            try {
                edit(photo, how);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't change a photo", e);
            }
            MinecraftClient.getInstance().execute(() -> {
                forget(photo);
                done.run();
            });
        });
    }

    private void edit(Path photo, Edit how) throws IOException {
        Path before = originals.resolve(photo.getFileName());
        Facts.Fact fact = facts.mine(photo);
        if (fact.live == Motion.EXPOSURE) {
            Files.createDirectories(originals);
            if (!Files.exists(before)) Files.copy(photo, before);
            try (NativeImage from = exposed(photo, Jpeg.read(Files.readAllBytes(before))); NativeImage to = how.make(from)) {
                put(photo, to, fact);
            }
            fact.edit = how.plain() ? null : how;
        } else if (fact.portrait != null && Files.exists(before)) {
            // Even without any changes there's something to do.
            try (NativeImage from = Jpeg.read(Files.readAllBytes(before)); NativeImage soft = developed(photo, from, fact.portrait, how); NativeImage to = how.make(soft == null ? from : soft)) {
                put(photo, to, fact);
            }
            fact.edit = how.plain() ? null : how;
        } else if (how.plain()) {
            if (Files.exists(before)) Files.move(before, photo, StandardCopyOption.REPLACE_EXISTING);
            fact.edit = null;
            try (NativeImage image = Jpeg.read(Files.readAllBytes(photo))) {
                fact.width = image.getWidth();
                fact.height = image.getHeight();
            }
        } else {
            Files.createDirectories(originals);
            if (!Files.exists(before)) Files.copy(photo, before);
            try (NativeImage from = Jpeg.read(Files.readAllBytes(before)); NativeImage to = how.make(from)) {
                put(photo, to, fact);
            }
            fact.edit = how;
        }
        Files.deleteIfExists(tiny(photo));
        // It's made again when somebody looks at it.
        Files.deleteIfExists(film(photo, true));
        facts.write();
    }

    private void put(Path photo, NativeImage image, Facts.Fact fact) throws IOException {
        Path next = folder.resolve(photo.getFileName() + ".new");
        write(image, next, photo);
        Files.move(next, photo, StandardCopyOption.REPLACE_EXISTING);
        fact.width = image.getWidth();
        fact.height = image.getHeight();
    }

    /** The soft picture out of the sharp one, or null if that's all there is or all that somebody wants. */
    private @Nullable NativeImage developed(Path photo, NativeImage sharp, Portrait how, Edit edit) {
        Portrait.Style style = edit.portrait != null ? edit.portrait : how.style();
        Depth depth = style.on() ? depth(photo) : null;
        return depth == null ? null : Bokeh.make(sharp, depth, how, style);
    }

    /** How far away everything in a portrait was. Never on the game's own thread. */
    @Nullable Depth depth(Path photo) {
        return Depth.read(seen, photo);
    }

    private record Known(@Nullable Scene scene, @Nullable Edit edit) {
    }

    private final Map<Path, Known> scenes = new java.util.LinkedHashMap<>();
    private final java.util.Set<Path> reading = new java.util.HashSet<>();

    /** Everything that was in front of the camera, where it is in the photo now. Null for one that nobody knows that about, and for a moment until it has been read. */
    @Nullable Scene scene(Path photo) {
        Facts.Fact fact = facts.of(photo);
        Known known = scenes.get(photo);
        if (known != null && known.edit == fact.edit) return known.scene;
        if (video(photo) || !mine(photo) || !reading.add(photo)) return null;
        Edit edit = fact.edit;
        float shape = fact.shape;
        look.execute(() -> {
            Scene read = Scene.read(seen, photo), scene = read == null || edit == null || edit.plain() ? read : read.edited(edit, shape);
            MinecraftClient.getInstance().execute(() -> {
                reading.remove(photo);
                scenes.put(photo, new Known(scene, edit));
                if (scenes.size() > 12) scenes.remove(scenes.keySet().iterator().next());
            });
        });
        return null;
    }

    private final Map<Path, Object[]> cutouts = new java.util.LinkedHashMap<>();

    /** Who and what can be lifted out of a photo, where that is in it now. Null if there's nobody, and for a moment until it has been read. */
    @Nullable Cutouts cutouts(Path photo) {
        Facts.Fact fact = facts.of(photo);
        Object[] known = cutouts.get(photo);
        if (known != null && known[1] == fact.edit) return (Cutouts) known[0];
        if (video(photo) || !mine(photo) || known != null && known[1] == cutouts) return null;
        Object[] now = {null, cutouts};
        cutouts.put(photo, now);
        Edit edit = fact.edit;
        float shape = fact.shape;
        look.execute(() -> {
            Cutouts read = Cutouts.read(seen, photo, Cutouts.SEEN), cut = read == null || edit == null || edit.plain() ? read : read.edited(edit, shape);
            MinecraftClient.getInstance().execute(() -> {
                now[0] = cut;
                now[1] = edit;
                if (cutouts.size() > 12) cutouts.remove(cutouts.keySet().iterator().next());
            });
        });
        return null;
    }

    /** Remembers what of a new photo is whom. */
    void cutouts(Path photo, NativeImage which) {
        work.execute(() -> {
            try (which) {
                Cutouts all = Cutouts.of(which);
                if (all == null || !exists(photo)) return;
                all.write(seen, photo);
                MinecraftClient.getInstance().execute(() -> cutouts.remove(photo));
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't remember who's where in a photo", e);
            }
        });
    }

    /**
     * Cuts somebody or something out of a photo, as sharp as it is.
     *
     * @param which the number it has in {@link Cutouts}
     */
    void cut(Path photo, int which, Consumer<@Nullable Cut> then) {
        Facts.Fact fact = facts.of(photo);
        Edit edit = fact.edit;
        float shape = fact.shape;
        look.execute(() -> {
            Cut made = null;
            Cutouts all = Cutouts.read(seen, photo, Cutouts.LARGEST);
            if (all != null && edit != null && !edit.plain()) all = all.edited(edit, shape);
            if (all != null) try (NativeImage image = Jpeg.read(Files.readAllBytes(photo))) {
                made = Cut.of(image, all, which);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't cut something out of a photo", e);
            }
            Cut cut = made;
            MinecraftClient.getInstance().execute(() -> then.accept(cut));
        });
    }

    // ---------------------------------------------------------------- what moves

    private static final String MADE = ".made.mov";
    /** What plays of each, or null inside if there's nothing yet. */
    private final Map<Path, java.util.Optional<Path>> plays = new HashMap<>();

    /** Where the film of a Live Photo is: the one that was filmed, or what was made out of it. */
    private Path film(Path photo, boolean made) {
        return live.resolve(photo.getFileName() + (made ? MADE : ".mov"));
    }

    private boolean exists(Path photo) {
        return Files.exists(folder.resolve(photo.getFileName())) || Files.exists(bin.resolve(photo.getFileName()));
    }

    /** What happened around a photo, which makes it a Live Photo. */
    void live(Path photo, LiveFilm film) {
        work.execute(() -> {
            // It could be gone again already.
            if (!exists(photo)) return;
            try {
                film.write(film(photo, false));
                Facts.Fact fact = facts.mine(photo);
                fact.live = Motion.LIVE;
                fact.still = film.still();
                facts.write();
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save what's around a photo", e);
            }
            MinecraftClient.getInstance().execute(() -> {
                plays.remove(photo);
                changes++;
            });
        });
    }

    /** What plays for a Live Photo, or null if nothing does, and for the moment until it's made. */
    @Nullable Path film(Path photo) {
        Facts.Fact fact = facts.of(photo);
        Motion how = fact.live;
        if (how == null || !how.plays() || video(photo)) return null;
        var known = plays.get(photo);
        if (known != null) return known.orElse(null);
        plays.put(photo, java.util.Optional.empty());
        work.execute(() -> {
            Path film = made(photo, how);
            MinecraftClient.getInstance().execute(() -> {
                if (film != null && facts.of(photo).live == how) plays.put(photo, java.util.Optional.of(film));
            });
        });
        return null;
    }

    /** The film as it should play, which is made first if that hasn't happened since something changed. */
    private @Nullable Path made(Path photo, Motion how) {
        Path filmed = film(photo, false), made = film(photo, true);
        if (!Files.exists(filmed)) return null;
        Edit edit = facts.of(photo).edit;
        if (LiveFilm.plain(edit, how)) return filmed;
        if (Files.exists(made)) return made;
        try {
            LiveFilm.make(filmed, made, edit, how);
            return made;
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't make a Live Photo move", e);
            return null;
        }
    }

    /** The photo as if it had been taken all the time, if that's what somebody wants. It gives back what should be used, and closes what shouldn't. */
    private NativeImage exposed(Path photo, NativeImage sharp) {
        if (facts.of(photo).live != Motion.EXPOSURE || !Files.exists(film(photo, false))) return sharp;
        try {
            NativeImage long_ = LiveFilm.exposure(sharp, film(photo, false));
            sharp.close();
            return long_;
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't take a photo for longer", e);
            return sharp;
        }
    }

    /** A Live Photo does something else from now on. */
    void motion(Path photo, Motion to, Runnable done) {
        Motion was = facts.of(photo).live;
        if (was == null || was == to) return;
        facts.mine(photo).live = to;
        plays.remove(photo);
        changes++;
        work.execute(() -> {
            try {
                if (was == Motion.EXPOSURE || to == Motion.EXPOSURE) {
                    Edit edit = facts.of(photo).edit;
                    edit(photo, edit == null ? new Edit() : edit);
                } else Files.deleteIfExists(film(photo, true));
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't change a Live Photo", e);
            }
            facts.write();
            MinecraftClient.getInstance().execute(() -> {
                if (was == Motion.EXPOSURE || to == Motion.EXPOSURE) renew(photo);
                plays.remove(photo);
                done.run();
            });
        });
    }

    /** Makes a video of its own out of what plays, for somebody who can't hold a photo. */
    void filmed(Path photo, Consumer<@Nullable Path> done) {
        Facts.Fact from = facts.of(photo);
        Motion how = from.live == null || !from.live.plays() ? Motion.LIVE : from.live;
        work.execute(() -> {
            Path film = made(photo, how);
            try {
                if (film == null) throw new IOException("There's no film");
                Path to = fresh(".mov"), next = folder.resolve(to.getFileName() + ".new");
                Files.copy(film, next, StandardCopyOption.REPLACE_EXISTING);
                Files.move(next, to);
                // What was made for another way to play isn't what plays.
                if (from.live != null && how != from.live && film.equals(film(photo, true))) Files.deleteIfExists(film);
                Facts.Fact fact = new Facts.Fact();
                fact.home = from.home;
                fact.biome = from.biome;
                fact.dimension = from.dimension;
                fact.x = from.x;
                fact.y = from.y;
                fact.z = from.z;
                fact.with = new ArrayList<>(from.with);
                // In a video nobody has a place.
                for (var one : from.tags()) fact.seen.add(one.at(-1, -1));
                fact.selfie = from.selfie;
                fact.zoom = from.zoom;
                add(to, fact, done);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't make a video out of a Live Photo", e);
                MinecraftClient.getInstance().execute(() -> done.accept(null));
            }
        });
    }

    boolean edited(Path photo) {
        return facts.of(photo).edit != null;
    }

    /** What's on the graphics chip of it isn't right anymore. */
    private void forget(Path photo) {
        String name = "/" + photo;
        plays.remove(photo);
        versions.merge(photo.toString(), 1, Integer::sum);
        var textures = MinecraftClient.getInstance().getTextureManager();
        shown.entrySet().removeIf(one -> {
            if (!one.getKey().endsWith(name)) return false;
            if (one.getValue() != null) textures.destroyTexture(one.getValue().id);
            return true;
        });
    }

    /** It looks different now, and until that has been read it stays what it was. */
    private void renew(Path photo) {
        int version = versions.merge(photo.toString(), 1, Integer::sum);
        for (int width : new int[]{LARGE, SMALL}) {
            String key = width + ".0/" + photo;
            if (shown.get(key) == null) shown.remove(key);
            else look.execute(() -> read(photo, width, 0, key, version));
        }
        away(photo);
    }

    // ---------------------------------------------------------------- looking at them

    @Nullable Path named(@Nullable String name) {
        return name == null || name.contains("/") || name.contains("\\") ? null : folder.resolve(name);
    }

    @Nullable Shown small(Path photo) {
        return get(photo, SMALL);
    }

    /** Of a video, it's the first picture. */
    @Nullable Shown large(Path photo) {
        return get(photo, LARGE);
    }

    /** A small one of the pictures of a video, for the strip that shows all of it. */
    @Nullable Shown frame(Path video, int number) {
        return get(video, FRAME, number);
    }

    /** All of a very wide one, as sharp as it is, for somebody who looks closer. It takes a lot of memory, so it has to be given back. */
    @Nullable Shown whole(Path photo) {
        return get(photo, WHOLE);
    }

    void away(Path photo) {
        String key = WHOLE + ".0/" + photo;
        Shown one = shown.remove(key);
        if (one != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(one.id);
    }

    private @Nullable Shown get(Path photo, int width) {
        return get(photo, width, 0);
    }

    private @Nullable Shown get(Path photo, int width, int frame) {
        String key = width + "." + frame + "/" + photo;
        if (shown.containsKey(key)) return shown.get(key);
        shown.put(key, null);
        int version = versions.getOrDefault(photo.toString(), 0);
        look.execute(() -> read(photo, width, frame, key, version));
        var textures = MinecraftClient.getInstance().getTextureManager();
        while (shown.size() > MOST) {
            var oldest = shown.entrySet().iterator().next();
            if (oldest.getValue() != null) textures.destroyTexture(oldest.getValue().id);
            shown.remove(oldest.getKey());
        }
        return null;
    }

    private Path tiny(Path photo) {
        return small.resolve((mine(photo) || bin.equals(photo.getParent()) ? "" : "game_") + photo.getFileName() + ".jpg");
    }

    private static byte[] still(Path photo, int frame) throws IOException {
        if (!video(photo)) return Files.readAllBytes(photo);
        try (Reel reel = Reel.open(photo)) {
            return reel.frame(Math.min(frame, reel.count() - 1));
        }
    }

    private void read(Path photo, int width, int frame, String key, int version) {
        try {
            NativeImage fitting = null;
            Path tiny = tiny(photo);
            // Unpacking large ones takes long, so the small ones are kept.
            boolean kept = width == SMALL && Files.exists(tiny) && Files.getLastModifiedTime(tiny).compareTo(Files.getLastModifiedTime(photo)) >= 0;
            if (kept) fitting = Jpeg.tried(Files.readAllBytes(tiny));
            if (fitting == null) {
                fitting = fit(Jpeg.read(still(photo, frame)), width);
                if (width == SMALL) {
                    Files.createDirectories(small);
                    Files.write(tiny, Jpeg.pack(fitting, 88));
                }
            }
            NativeImage image = fitting;
            MinecraftClient.getInstance().execute(() -> {
                if (!shown.containsKey(key) || version != versions.getOrDefault(photo.toString(), 0)) {
                    image.close();
                    return;
                }
                Identifier id = OPhone.id("photo/" + number++);
                MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "oPhone photo", image));
                Shown old = shown.put(key, new Shown(id, image.getWidth(), image.getHeight()));
                if (old != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(old.id);
            });
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't open the photo {}", photo.getFileName(), e);
        }
    }

    /** So that it's as large as it has to be to fill something this wide. The one that was given is closed if it's another one. */
    private static NativeImage fit(NativeImage full, int width) {
        // Wide ones are cut off at their sides in places that are higher than wide, so their height counts.
        int wanted = full.getWidth() > full.getHeight() * SHAPE ? Math.round(width / SHAPE * full.getWidth() / full.getHeight()) : width;
        // A panorama is almost only width, and it has to fill the same places.
        wanted = Math.min(wanted, (width == SMALL && full.getWidth() > full.getHeight() * 2 ? 6 : 2) * width);
        if (wanted >= full.getWidth()) return full;
        NativeImage fitting = shrink(full, wanted);
        full.close();
        return fitting;
    }

    /** Every new pixel is the average of the old ones it stands for. */
    static NativeImage shrink(NativeImage from, int width) {
        int height = Math.max(1, Math.round((float) from.getHeight() * width / from.getWidth())), wide = from.getWidth(), high = from.getHeight();
        NativeImage to = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            int y1 = (int) ((long) y * high / height), y2 = Math.max(y1 + 1, (int) ((long) (y + 1) * high / height));
            for (int x = 0; x < width; x++) {
                int x1 = (int) ((long) x * wide / width), x2 = Math.max(x1 + 1, (int) ((long) (x + 1) * wide / width)), red = 0, green = 0, blue = 0, count = 0;
                for (int j = y1; j < y2; j++) {
                    for (int i = x1; i < x2; i++) {
                        int color = from.getColorArgb(i, j);
                        red += color >> 16 & 255;
                        green += color >> 8 & 255;
                        blue += color & 255;
                        count++;
                    }
                }
                to.setColorArgb(x, y, 0xFF000000 | red / count << 16 | green / count << 8 | blue / count);
            }
        }
        return to;
    }
}
