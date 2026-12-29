package com.studiobing.ophone;

import io.github.givimad.whisperjni.WhisperContext;
import io.github.givimad.whisperjni.WhisperContextParams;
import io.github.givimad.whisperjni.WhisperFullParams;
import io.github.givimad.whisperjni.WhisperJNI;
import io.github.givimad.whisperjni.WhisperSamplingStrategy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Turns talking into text on the player's own computer. No sound ever leaves it, and none is kept. */
final class Ears {
    /** What it wants: one channel with this many numbers a second. */
    static final int RATE = 16_000;
    private static final String NAME = "ggml-base.en-q5_1.bin", FROM = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/" + NAME,
        PRINT = "4baf70dd0d7c4247ba2b81fafd9c01005ac77c2f9ef064e00dcf195d0e2fdd2f";
    static final int SIZE = 59_721_011;
    /** Words it should expect. The name isn't one of them, or it would hear that in plain noise. */
    private static final String HINT = "What time is it? Open Maps. How tall is Mount Everest? Text Kai, set a timer, turn on the flashlight. How do I find netherite in Minecraft?";

    private static WhisperJNI whisper;
    private static WhisperContext model;
    /** How much of the file is there, from 0 to 1, or -1 while nothing's being downloaded. */
    private static volatile float part = -1;

    private Ears() {
    }

    static float part() {
        return part;
    }

    static boolean there(Path folder) {
        try {
            return Files.size(folder.resolve(NAME)) == SIZE;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Gets ready, which takes a moment, and the first time also a download.
     *
     * @param others where another mod may already have the same file
     */
    static synchronized void open(Path folder, List<Path> others) throws Exception {
        if (model != null) return;
        if (!there(folder)) {
            Files.createDirectories(folder);
            try {
                fetch(folder, others);
            } finally {
                part = -1;
            }
        }
        WhisperJNI.loadLibrary();
        WhisperJNI.setLibraryLogger(null);
        whisper = new WhisperJNI();
        WhisperContextParams how = new WhisperContextParams();
        // The graphics chip, where there's a version for it. Next to a busy game the processor takes ten times as long.
        how.useGPU = true;
        model = whisper.init(folder.resolve(NAME), how);
        if (model == null) throw new IOException("the speech file couldn't be read");
        // It has to be let go before the game's process ends, or the Mac's graphics code crashes on the way out.
        Runtime.getRuntime().addShutdownHook(new Thread(Ears::close, "oPhone ears"));
        // The first time is slow.
        hear(new float[RATE]);
    }

    private static synchronized void close() {
        if (model != null) whisper.free(model);
        model = null;
    }

    static synchronized String hear(float[] sound) {
        if (model == null) return "";
        // Anything under a second confuses it, and so does a sentence that ends with the sound.
        float[] all = Arrays.copyOf(sound, Math.max(sound.length + RATE / 4, (int) (RATE * 1.1)));
        WhisperFullParams how = new WhisperFullParams(WhisperSamplingStrategy.GREEDY);
        how.language = "en";
        how.nThreads = Math.clamp(Runtime.getRuntime().availableProcessors() / 3, 2, 4);
        how.initialPrompt = HINT;
        // It would look through half a minute every time, however short the sentence was. With less than this it starts making words up. The graphics chip
        // only takes multiples of 8.
        how.audioCtx = Math.min(1500, (all.length / (RATE / 50) + 768 + 63) / 64 * 64);
        how.noTimestamps = how.singleSegment = how.noContext = how.suppressNonSpeechTokens = true;
        how.printProgress = how.printRealtime = how.printTimestamps = how.printSpecial = false;
        if (whisper.full(model, how, all, all.length) != 0) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < whisper.fullNSegments(model); i++) out.append(whisper.fullGetSegmentText(model, i));
        return out.toString().replaceAll("\\[[^]]*]|\\([^)]*\\)|\\*[^*]*\\*", " ").replaceAll("\\s+", " ").trim();
    }

    // ---------------------------------------------------------------- the file

    /** Goes on where it stopped the last time, and only takes the exact file it was tried with. */
    private static void fetch(Path folder, List<Path> others) throws Exception {
        Path to = folder.resolve(NAME), half = folder.resolve(NAME + ".part");
        for (Path other : others) {
            Path same = other.resolve(NAME);
            if (!Files.isRegularFile(same) || Files.size(same) != SIZE || !fine(same)) continue;
            Files.copy(same, to, StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        long have = Files.exists(half) ? Files.size(half) : 0;
        if (have > SIZE) have = 0;
        part = (float) have / SIZE;
        if (have < SIZE) {
            try (HttpClient web = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build()) {
                HttpRequest.Builder ask = HttpRequest.newBuilder(URI.create(FROM));
                if (have > 0) ask.header("Range", "bytes=" + have + "-");
                HttpResponse<InputStream> got = web.send(ask.build(), HttpResponse.BodyHandlers.ofInputStream());
                if (got.statusCode() != 200 && got.statusCode() != 206) throw new IOException("the speech file couldn't be downloaded: " + got.statusCode());
                boolean more = got.statusCode() == 206;
                if (!more) have = 0;
                try (InputStream in = got.body(); OutputStream out = Files.newOutputStream(half, StandardOpenOption.CREATE, more ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
                    byte[] some = new byte[1 << 16];
                    for (int n; (n = in.read(some)) > 0; ) {
                        out.write(some, 0, n);
                        have += n;
                        part = (float) have / SIZE;
                    }
                }
            }
        }
        if (!fine(half)) {
            Files.delete(half);
            throw new IOException("the speech file was damaged on the way");
        }
        Files.move(half, to, StandardCopyOption.REPLACE_EXISTING);
    }

    private static boolean fine(Path file) throws Exception {
        MessageDigest print = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] some = new byte[1 << 16];
            for (int n; (n = in.read(some)) > 0; ) print.update(some, 0, n);
        }
        return HexFormat.of().formatHex(print.digest()).equals(PRINT);
    }
}
