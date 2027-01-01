package com.studiobing.ophone;

import com.studiobing.ophone.far.Letter;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The photos and videos in messages, in a folder of their own, so they stay in a conversation whatever happens to the ones in Photos. Making them small,
 * reading and writing them never holds up the game.
 */
final class Media {
    /** What's only to be listened to: a voice message, a voicemail, and what somebody hears before they leave one. */
    enum Speech {
        NOTE(Letter.Parcel.Sort.VOICE, Packed.NOTE), MAIL(Letter.Parcel.Sort.VOICEMAIL, Packed.MAIL), GREETING(Letter.Parcel.Sort.GREETING, Packed.GREETING);

        final Letter.Parcel.Sort sort;
        /** How many seconds it can be. */
        final int longest;

        Speech(Letter.Parcel.Sort sort, int longest) {
            this.sort = sort;
            this.longest = longest;
        }

        static @Nullable Speech of(Letter.Parcel.Sort sort) {
            for (Speech one : values()) if (one.sort == sort) return one;
            return null;
        }
    }

    /** What's in a message. */
    static final class Shot {
        /** Its name in the folder, or null as long as it isn't there. */
        @Nullable String file;
        boolean video;
        int wide, high, seconds;
        /** What it looks like, very small, until it's there. */
        @Nullable String look;
        /** What's needed to get it. */
        com.google.gson.@Nullable JsonObject letter;
        /** It couldn't be brought here. */
        boolean gone;
        /** From somebody who isn't a contact, so it only shows when it's pressed. */
        boolean hidden;
        /** Whether it's a sticker, which has nothing around it. */
        boolean sticker;
        /** It has been put into Photos. */
        boolean saved;
        /** Which kind of talking it is, or null if there's something to see. What it looks like is a wave then, see {@link Packed#waves}. */
        @Nullable Speech speech;
        /** Whether it has been listened to, and the words in it. That's empty if there are none, and null until this phone has tried to understand it. */
        boolean heard;
        @Nullable String said;
        private transient byte @Nullable [] seen;

        byte[] look() {
            if (seen == null) {
                try {
                    seen = look == null ? new byte[0] : Base64.getDecoder().decode(look);
                } catch (IllegalArgumentException e) {
                    seen = new byte[0];
                }
            }
            return seen;
        }

        Letter.Parcel.Sort sort() {
            return speech != null ? speech.sort : video ? Letter.Parcel.Sort.VIDEO : Letter.Parcel.Sort.PHOTO;
        }
    }

    /** One that can be sent. */
    record Ready(Shot shot, Path send, byte[] look) {
    }

    /** What received ones may take up altogether, and what isn't touched for that. */
    private static final long MOST = 600L << 20;
    private static final int SMALL = 480, LARGE = 1280, STICKER = 360, SHOWN = 36, LOOK = 160, LOOK_SIZE = 9000;
    /** The most a video may be, so it still fits with what's around it. */
    static final long VIDEO = 15_500_000;
    private static final String PACKED = ".packed";

    private final Phone phone;
    private final Path folder;
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone message photos");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    /** What's on the graphics chip, the longest unused first. Null while it's being read. */
    private final Map<String, Photos.@Nullable Shown> shown = new LinkedHashMap<>(16, 0.75F, true);
    private int number;

    Media(Phone phone, Path folder) {
        this.phone = phone;
        this.folder = folder;
    }

    Path file(String name) {
        return folder.resolve(name);
    }

    /** Where the packed video of a message is on its way to or from here. */
    Path packed(String id) {
        return folder.resolve(id + PACKED);
    }

    private void run(Runnable what) {
        try {
            work.execute(what);
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    private static void game(Runnable what) {
        MinecraftClient.getInstance().execute(what);
    }

    /** On the game's own thread, once everything before it is done. */
    void after(Runnable what) {
        run(() -> game(what));
    }

    // ---------------------------------------------------------------- getting one ready

    /** Makes a small copy. Says null if there's nothing to send. */
    void prepare(Path photo, Consumer<@Nullable Ready> then) {
        run(() -> {
            Ready ready = null;
            try {
                ready = VideoLink.is(photo) ? video(photo) : photo(photo);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't get a photo ready: {}", e.getClass().getSimpleName());
            }
            Ready done = ready;
            game(() -> then.accept(done));
        });
    }

    private Ready photo(Path photo) throws IOException {
        BufferedImage image = Prints.read(Files.readAllBytes(photo), Prints.LONGEST);
        Shot shot = new Shot();
        shot.wide = image.getWidth();
        shot.high = image.getHeight();
        shot.file = Letter.newId() + ".jpg";
        write(file(shot.file), Prints.jpeg(image, Prints.LARGEST));
        return new Ready(shot, file(shot.file), look(image));
    }

    /** The same for a sticker, which keeps that there's nothing around it. */
    void sticker(Path sticker, Consumer<@Nullable Ready> then) {
        // It may only just have been made, or got another name.
        phone.stickers.run(() -> run(() -> {
            Ready ready = null;
            try {
                BufferedImage image = clear(Files.readAllBytes(sticker));
                Shot shot = new Shot();
                shot.sticker = true;
                shot.wide = image.getWidth();
                shot.high = image.getHeight();
                shot.file = Letter.newId() + ".png";
                write(file(shot.file), png(image));
                ready = new Ready(shot, file(shot.file), new byte[0]);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't get a sticker ready: {}", e.getClass().getSimpleName());
            }
            Ready done = ready;
            game(() -> then.accept(done));
        }));
    }

    /** A picture with everything that's clear in it, small enough for a message. */
    private static BufferedImage clear(byte[] what) throws IOException {
        // So nobody can send one that takes all the memory.
        try (var in = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(what))) {
            var readers = javax.imageio.ImageIO.getImageReadersByFormatName("png");
            if (in == null || !readers.hasNext()) throw new IOException("No way to read it");
            var reader = readers.next();
            try {
                reader.setInput(in);
                int wide = reader.getWidth(0), high = reader.getHeight(0);
                if (wide < 1 || high < 1 || wide > 2048 || high > 2048) throw new IOException("Too large");
                BufferedImage image = reader.read(0);
                float by = Math.min(1, (float) STICKER / Math.max(wide, high));
                int width = Math.max(1, Math.round(wide * by)), height = Math.max(1, Math.round(high * by));
                BufferedImage to = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                var g = to.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
                g.drawImage(image, 0, 0, width, height, null);
                g.dispose();
                return to;
            } finally {
                reader.dispose();
            }
        }
    }

    private static byte[] png(BufferedImage image) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** The same for something that was said. It's a file of the conversation afterwards. Says null if it can't be read. */
    void speech(Path recording, Speech what, Consumer<@Nullable Ready> then) {
        // Whatever still has to be written into it comes first.
        Chores.later(() -> run(() -> {
            Ready ready = null;
            try {
                short[] sound = Packed.read(recording, what.longest);
                String id = Letter.newId();
                write(packed(id), Packed.pack(sound, sound.length));
                Shot shot = spoken(id, sound);
                shot.speech = what;
                ready = new Ready(shot, packed(id), shot.look());
                Files.deleteIfExists(recording);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't get a voice message ready: {}", e.getClass().getSimpleName());
            }
            Ready done = ready;
            game(() -> then.accept(done));
        }));
    }

    private Shot spoken(String id, short[] sound) throws IOException {
        Shot shot = new Shot();
        shot.file = id + ".wav";
        shot.wide = shot.high = 1;
        shot.seconds = Math.max(1, Math.round((float) sound.length / Packed.RATE));
        shot.look = Base64.getEncoder().encodeToString(Packed.waves(Packed.levels(sound)));
        Packed.write(file(shot.file), sound);
        return shot;
    }

    /** What a photo or the start of a video looks like, very small. Says nothing if it can't be read. */
    void look(Path photo, Consumer<byte[]> then) {
        run(() -> {
            byte[] look = new byte[0];
            try {
                VideoLink.Cover cover = VideoLink.is(photo) ? VideoLink.cover(photo) : null;
                look = look(Prints.read(cover == null ? Files.readAllBytes(photo) : cover.picture(), LARGE));
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't read a photo to send: {}", e.getClass().getSimpleName());
            }
            byte[] done = look;
            game(() -> then.accept(done));
        });
    }

    /** Everything in a file, or null. */
    void bytes(Path file, Consumer<byte @Nullable []> then) {
        run(() -> {
            byte[] what = null;
            try {
                what = Files.readAllBytes(file);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't read a photo to send: {}", e.getClass().getSimpleName());
            }
            byte[] done = what;
            game(() -> then.accept(done));
        });
    }

    /** Puts something that has come in where {@link #arrived} looks for it. */
    void write(Path to, byte[] what, Consumer<Boolean> then) {
        run(() -> {
            boolean fine = true;
            try {
                write(to, what);
            } catch (IOException e) {
                fine = false;
                OPhone.LOG.warn("oPhone couldn't save a photo: {}", e.getClass().getSimpleName());
            }
            boolean done = fine;
            game(() -> then.accept(done));
        });
    }

    private static byte[] look(BufferedImage image) throws IOException {
        return Prints.jpeg(Prints.shrink(image, LOOK), LOOK_SIZE);
    }

    /** A small picture of something that's ready to be sent, for wherever there are many. */
    void small(Shot shot, Path to, int most, java.util.function.BiConsumer<Integer, Integer> then) {
        run(() -> {
            int wide = 0, high = 0;
            try {
                BufferedImage image = Prints.shrink(Prints.read(Files.readAllBytes(shot.video ? poster(shot) : file(shot.file)), LARGE), SMALL);
                write(to, Prints.jpeg(image, most));
                wide = image.getWidth();
                high = image.getHeight();
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't make a photo small: {}", e.getClass().getSimpleName());
            }
            int w = wide, h = high;
            game(() -> then.accept(w, h));
        });
    }

    /** What it looks like in as few bytes as possible, for something that's in a public place. */
    void blur(Shot shot, Consumer<byte[]> then) {
        run(() -> {
            byte[] look = new byte[0];
            try {
                look = Prints.jpeg(Prints.shrink(Prints.read(Files.readAllBytes(shot.video ? poster(shot) : file(shot.file)), LARGE), 40), 1500);
            } catch (IOException | RuntimeException ignored) {
                // Then there's nothing until the picture is there.
            }
            byte[] done = look;
            game(() -> then.accept(done));
        });
    }

    private Ready video(Path video) throws IOException {
        VideoLink.Cover cover = VideoLink.cover(video);
        if (cover == null) throw new IOException("Not a video");
        String id = Letter.newId();
        // A short one doesn't need all of the room, and is there sooner.
        VideoLink.pack(video, packed(id), Math.min(VIDEO, 3_000_000 + 250_000L * Math.min(60, cover.seconds())));
        Shot shot = unpacked(id);
        return new Ready(shot, packed(id), look(Prints.read(Files.readAllBytes(poster(shot)), LARGE)));
    }

    /** Both phones have the same video afterwards. */
    private Shot unpacked(String id) throws IOException {
        Files.createDirectories(folder);
        Path to = file(id + ".mov");
        VideoLink.unpack(packed(id), to);
        VideoLink.Cover cover = VideoLink.cover(to);
        if (cover == null) throw new IOException("Not a video");
        Shot shot = new Shot();
        shot.video = true;
        shot.file = to.getFileName().toString();
        shot.wide = cover.wide();
        shot.high = cover.high();
        shot.seconds = cover.seconds();
        write(poster(shot), Prints.jpeg(Prints.read(cover.picture(), LARGE), Prints.LARGEST));
        return shot;
    }

    private Path poster(Shot video) {
        return file(video.file.replace(".mov", ".jpg"));
    }

    private static void write(Path to, byte[] what) throws IOException {
        Files.createDirectories(to.getParent());
        Path next = to.resolveSibling(to.getFileName() + ".new");
        Files.write(next, what);
        Files.move(next, to, StandardCopyOption.REPLACE_EXISTING);
    }

    // ---------------------------------------------------------------- getting one

    /** Where one that's being fetched goes first. */
    Path arriving(String id) {
        return folder.resolve(id + ".arriving");
    }

    /** Looks whether what has come in really is a photo or a video, and turns it into a file that surely is one. */
    void arrived(String id, Shot shot, Consumer<Boolean> then) {
        run(() -> {
            boolean fine = false;
            Shot video = null;
            Path from = arriving(id);
            try {
                if (shot.speech != null) {
                    short[] sound = Files.size(from) > Packed.most(shot.speech.longest) ? null : Packed.open(Files.readAllBytes(from), shot.speech.longest);
                    if (sound == null) throw new IOException("Not talking");
                    video = spoken(id, sound);
                } else if (shot.video) {
                    Files.move(from, packed(id), StandardCopyOption.REPLACE_EXISTING);
                    video = unpacked(id);
                    Files.deleteIfExists(packed(id));
                } else if (shot.sticker) {
                    BufferedImage image = clear(Files.readAllBytes(from));
                    write(file(id + ".png"), png(image));
                    shot.wide = image.getWidth();
                    shot.high = image.getHeight();
                } else write(file(id + ".jpg"), Prints.jpeg(Prints.read(Files.readAllBytes(from), Prints.LONGEST * 2), 0.92F));
                fine = true;
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't open a photo from a message: {}", e.getClass().getSimpleName());
            }
            try {
                Files.deleteIfExists(from);
                Files.deleteIfExists(packed(id));
            } catch (IOException ignored) {
                // It's tidied up later.
            }
            boolean there = fine;
            Shot found = video;
            game(() -> {
                if (there) {
                    shot.file = id + (shot.speech != null ? ".wav" : shot.video ? ".mov" : shot.sticker ? ".png" : ".jpg");
                    // What talking looks like is only a wave, and now it's surely the right one.
                    shot.look = shot.speech == null ? null : found.look;
                    shot.seen = null;
                    shot.letter = null;
                    if (found != null) {
                        shot.wide = found.wide;
                        shot.high = found.high;
                        shot.seconds = found.seconds;
                    }
                }
                shot.gone = !there;
                then.accept(there);
            });
        });
        run(this::tidy);
    }

    /** The oldest ones go when all of them together get too large. */
    private void tidy() {
        try (Stream<Path> files = Files.list(folder)) {
            record One(Path file, long size, long time) {
            }
            List<One> all = new ArrayList<>();
            long size = 0;
            for (Path file : files.toList()) {
                One one = new One(file, Files.size(file), Files.getLastModifiedTime(file).toMillis());
                all.add(one);
                size += one.size;
            }
            all.sort(Comparator.comparingLong(One::time));
            for (One one : all) {
                if (size <= MOST) break;
                Files.deleteIfExists(one.file);
                size -= one.size;
            }
        } catch (IOException ignored) {
            // The next time, then.
        }
    }

    void delete(Shot shot) {
        String file = shot.file;
        if (file == null) return;
        run(() -> {
            try {
                Files.deleteIfExists(file(file));
                if (shot.video) Files.deleteIfExists(poster(shot));
                Files.deleteIfExists(packed(file.replaceAll("\\.\\w+$", "")));
            } catch (IOException ignored) {
                // It goes with the oldest ones at some point.
            }
        });
    }

    /** Only needed until it's been sent. */
    void sent(Shot shot) {
        String file = shot.file;
        if ((shot.video || shot.speech != null) && file != null) run(() -> {
            try {
                Files.deleteIfExists(packed(file.replaceAll("\\.\\w+$", "")));
            } catch (IOException ignored) {
                // It goes with the oldest ones at some point.
            }
        });
    }

    /** Puts a copy into Photos. */
    void save(Shot shot) {
        String file = shot.file;
        if (file == null || shot.saved || shot.speech != null) return;
        shot.saved = true;
        if (shot.sticker) {
            run(() -> {
                try (var in = Files.newInputStream(file(file))) {
                    NativeImage image = NativeImage.read(in);
                    game(() -> phone.stickers.add(image, null));
                } catch (IOException | RuntimeException e) {
                    OPhone.LOG.warn("oPhone couldn't save a sticker from a message: {}", e.getClass().getSimpleName());
                }
            });
            return;
        }
        run(() -> {
            try {
                String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")), end = shot.video ? ".mov" : ".png";
                Path to = phone.photos.named(name + end);
                for (int i = 2; Files.exists(to); i++) to = phone.photos.named(name + "_" + i + end);
                Files.createDirectories(to.getParent());
                if (shot.video) Files.copy(file(file), to);
                else try (NativeImage image = Prints.image(Prints.read(Files.readAllBytes(file(file)), Prints.LONGEST * 2))) {
                    image.writeTo(to);
                }
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save a photo from a message: {}", e.getClass().getSimpleName());
            }
            game(phone.photos::refresh);
        });
    }

    // ---------------------------------------------------------------- showing one

    /** What there is to see of it by now, as large as a message or as large as the glass. */
    Photos.@Nullable Shown shown(Shot shot, boolean large) {
        String file = shot.file;
        if (file == null) return shot.look().length == 0 ? null : get("look/" + System.identityHashCode(shot), shot.look(), null, LOOK);
        Path from = shot.video ? poster(shot) : file(file);
        Photos.Shown best = get((large ? LARGE : SMALL) + "/" + file, null, from, large ? LARGE : SMALL);
        return best == null && large ? get(SMALL + "/" + file, null, from, SMALL) : best;
    }

    /** The small picture of a map in a message. */
    Photos.@Nullable Shown map(Chats.Line line) {
        byte[] map = line.map();
        return map == null ? null : get("map/" + System.identityHashCode(line), map, null, SMALL);
    }

    private Photos.@Nullable Shown get(String key, byte @Nullable [] data, @Nullable Path from, int size) {
        if (shown.containsKey(key)) return shown.get(key);
        shown.put(key, null);
        run(() -> read(key, data, from, size));
        var textures = MinecraftClient.getInstance().getTextureManager();
        while (shown.size() > SHOWN) {
            var oldest = shown.entrySet().iterator().next();
            if (oldest.getValue() != null) textures.destroyTexture(oldest.getValue().id());
            shown.remove(oldest.getKey());
        }
        return null;
    }

    private void read(String key, byte @Nullable [] data, @Nullable Path from, int size) {
        try {
            byte[] file = data != null ? data : Files.readAllBytes(from);
            NativeImage image = from != null && from.getFileName().toString().endsWith(".png") ? NativeImage.read(new java.io.ByteArrayInputStream(file)) : Prints.image(Prints.read(file, size));
            game(() -> {
                if (!shown.containsKey(key)) {
                    image.close();
                    return;
                }
                var id = OPhone.id("message/" + number++);
                MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "oPhone message photo", image));
                shown.put(key, new Photos.Shown(id, image.getWidth(), image.getHeight()));
            });
        } catch (IOException | RuntimeException e) {
            // There's only an empty frame then, and it was already said why when it came in.
        }
    }
}
