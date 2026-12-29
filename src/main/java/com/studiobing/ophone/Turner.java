package com.studiobing.ophone;

import com.studiobing.ophone.web.Mill;
import com.studiobing.ophone.web.Site;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Turns the phone's videos into .mp4 files for everywhere else, and .mp4 files into videos of the phone. The hidden browser does the work, so it has to be there. */
final class Turner {
    private final Phone phone;
    private boolean ready;
    private long looked = -10_000;

    Turner(Phone phone) {
        this.phone = phone;
    }

    /** Whether there's a browser. That's a look at the files, so not with every frame. */
    boolean ready() {
        long now = Util.getMeasuringTimeMs();
        if (now - looked > 3000) {
            looked = now;
            ready = phone.web.ready();
        }
        return ready;
    }

    private Path folder() {
        return phone.photos.folder().resolve("mp4");
    }

    private void say(String key, Runnable open) {
        phone.notices.post(App.PHOTOS, "mp4", App.PHOTOS.title(), Canvas.say(key), open);
    }

    /** Next to the photos, where every other program can use it. */
    void save(Path video) {
        say("mp4_making", () -> phone.open(App.PHOTOS));
        make(video, made -> {
            if (made == null) say("mp4_failed", () -> phone.open(App.PHOTOS));
            else say("mp4_saved", () -> Sharing.reveal(made));
        });
    }

    /** Gives a website photos and videos. Few of them take the phone's own kind of video, so those are turned into another one first. */
    void give(Site site, List<Path> some) {
        if (some.stream().anyMatch(Photos::video)) say("mp4_making", () -> phone.open(App.of(site)));
        give(site, some, new ArrayList<>());
    }

    private void give(Site site, List<Path> some, List<Path> made) {
        if (made.size() == some.size()) {
            phone.web.files(site, made);
            return;
        }
        Path next = some.get(made.size());
        if (!Photos.video(next)) {
            made.add(next);
            give(site, some, made);
            return;
        }
        make(next, one -> {
            if (one == null) {
                say("mp4_failed", () -> phone.open(App.of(site)));
                return;
            }
            made.add(one);
            give(site, some, made);
        });
    }

    /** One that was made before is still good, as videos never change. */
    private void make(Path video, Consumer<@Nullable Path> then) {
        String name = video.getFileName().toString();
        Path to = folder().resolve(name.substring(0, name.lastIndexOf('.')) + ".mp4");
        phone.web.mill(mill -> {
            if (!Files.isRegularFile(to)) {
                String index;
                try (Reel reel = Reel.open(video)) {
                    index = reel.index();
                }
                mill.pack(video, index, to, false, part -> {
                });
            }
            MinecraftClient.getInstance().execute(() -> then.accept(to));
        }, wrong -> {
            OPhone.LOG.warn("oPhone couldn't make an .mp4", wrong);
            MinecraftClient.getInstance().execute(() -> then.accept(null));
        });
    }

    /** Another kind of video from the computer, which gets into the library as one of the phone's own. */
    void take(Path file, Consumer<@Nullable Path> then) {
        if (!ready()) {
            then.accept(null);
            return;
        }
        say("video_adding", () -> phone.open(App.PHOTOS));
        phone.web.mill(mill -> {
            Path to = phone.photos.fresh(".mov");
            Facts.Fact fact = new Facts.Fact();
            fact.imported = true;
            Reel.Writer[] writer = new Reel.Writer[1];
            try {
                int length = mill.unpack(file, new Mill.Taker() {
                    @Override
                    public void shape(int width, int height) throws IOException {
                        writer[0] = new Reel.Writer(to, width, height);
                    }

                    @Override
                    public void picture(byte[] jpeg, int milliseconds) throws IOException {
                        writer[0].frame(jpeg, milliseconds);
                    }

                    @Override
                    public void sound(short[] samples, int count) throws IOException {
                        writer[0].sound(samples, count);
                    }
                }, part -> {
                });
                writer[0].finish(length);
            } finally {
                if (writer[0] != null) writer[0].close();
            }
            MinecraftClient.getInstance().execute(() -> phone.photos.add(to, fact, then));
        }, wrong -> {
            OPhone.LOG.info("oPhone couldn't open {}: {}", file.getFileName(), wrong.toString());
            MinecraftClient.getInstance().execute(() -> then.accept(null));
        });
    }
}
