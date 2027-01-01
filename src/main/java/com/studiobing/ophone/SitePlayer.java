package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** The songs of a music site, such as Spotify. They go on while its app is closed, like on every phone. */
final class SitePlayer implements Player {
    private static final int SIZE = 256, MOST = 4_000_000;
    private static final long SHOWN = 5 * 60_000;

    private final Web web;
    /** The picture of the song, which one it is, and its color. */
    private @Nullable GpuTextureView picture;
    private String address = "";
    private int color = Canvas.WHITE;
    private long heard = -SHOWN;

    SitePlayer(Web web) {
        this.web = web;
    }

    /** Twenty times a second. */
    void tick() {
        Web.Song song = web.song();
        if (song == null) return;
        if (song.playing() || web.holds()) heard = Util.getMeasuringTimeMs();
        if (!song.cover().equals(address)) fetch(address = song.cover());
    }

    @Override
    public App app() {
        Web.Song song = web.song();
        return song == null ? App.JUKEBOX : App.of(song.site());
    }

    @Override
    public @Nullable String title() {
        Web.Song song = web.song();
        return song == null ? null : song.title().isBlank() ? app().title() : song.title();
    }

    @Override
    public String artist() {
        Web.Song song = web.song();
        return song == null || song.artist().isBlank() ? app().title() : song.artist();
    }

    @Override
    public boolean playing() {
        return web.sings();
    }

    @Override
    public boolean shows() {
        return web.song() != null && Util.getMeasuringTimeMs() - heard < SHOWN;
    }

    @Override
    public double length() {
        Web.Song song = web.song();
        return song == null ? 0 : song.length();
    }

    @Override
    public double position() {
        Web.Song song = web.song();
        return song == null ? 0 : song.position();
    }

    @Override
    public void cover(Canvas c, float x, float y, float size, float radius) {
        if (picture != null) c.art(picture, x, y, size, radius);
        // Until it's there, or without one, it's the app.
        else c.icon(app(), x, y, size);
    }

    @Override
    public int color() {
        return color;
    }

    @Override
    public void toggle() {
        web.sing(playing() ? Web.Sing.PAUSE : Web.Sing.PLAY);
    }

    @Override
    public void skip() {
        web.sing(Web.Sing.SKIP);
    }

    @Override
    public void rewind() {
        web.sing(Web.Sing.REWIND);
    }

    @Override
    public boolean skips() {
        Web.Song song = web.song();
        return song != null && song.skips();
    }

    @Override
    public boolean rewinds() {
        Web.Song song = web.song();
        return song != null && song.rewinds();
    }

    // ---------------------------------------------------------------- its picture

    /** Never waits for it. The one before is gone right away, as it belongs to another song. */
    private void fetch(String from) {
        show(null);
        if (!from.startsWith("https://")) return;
        Util.getDownloadWorkerExecutor().execute(() -> {
            NativeImage image = null;
            try {
                image = square(load(from));
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.info("oPhone couldn't get the picture of a song: {}", e.toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            NativeImage done = image;
            if (done != null) MinecraftClient.getInstance().execute(() -> {
                if (from.equals(address)) show(done);
                else done.close();
            });
        });
    }

    private void show(@Nullable NativeImage image) {
        if (picture != null) {
            picture.texture().close();
            picture.close();
            picture = null;
        }
        color = Canvas.WHITE;
        if (image == null) return;
        int strong = Faces.strongest(image);
        color = strong == 0 ? Canvas.WHITE : strong;
        picture = Art.upload("song", Art.sizes(image));
    }

    private static byte[] load(String from) throws IOException, InterruptedException {
        try (HttpClient web = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(8)).build()) {
            HttpResponse<InputStream> answer = web.send(HttpRequest.newBuilder(URI.create(from)).timeout(Duration.ofSeconds(15)).header("Accept", "image/jpeg,image/png").header("User-Agent", "oPhone").build(),
                HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = answer.body()) {
                if (answer.statusCode() != 200) throw new IOException("It says " + answer.statusCode());
                byte[] file = in.readNBytes(MOST + 1);
                if (file.length > MOST) throw new IOException("It's too large");
                return file;
            }
        }
    }

    /** The middle of a picture. Music videos have wide ones. */
    static NativeImage square(byte[] file) throws IOException {
        try (NativeImage from = Jpeg.read(file)) {
            int part = Math.min(from.getWidth(), from.getHeight()), left = (from.getWidth() - part) / 2, top = (from.getHeight() - part) / 2;
            NativeImage to = new NativeImage(SIZE, SIZE, false);
            for (int y = 0; y < SIZE; y++) {
                int y1 = y * part / SIZE, y2 = Math.max(y1 + 1, (y + 1) * part / SIZE);
                for (int x = 0; x < SIZE; x++) {
                    int x1 = x * part / SIZE, x2 = Math.max(x1 + 1, (x + 1) * part / SIZE), red = 0, green = 0, blue = 0, count = 0;
                    for (int py = y1; py < y2; py++) for (int px = x1; px < x2; px++, count++) {
                        int pixel = from.getColorArgb(left + px, top + py);
                        red += pixel >> 16 & 255;
                        green += pixel >> 8 & 255;
                        blue += pixel & 255;
                    }
                    to.setColorArgb(x, y, 0xFF000000 | red / count << 16 | green / count << 8 | blue / count);
                }
            }
            return to;
        }
    }
}
