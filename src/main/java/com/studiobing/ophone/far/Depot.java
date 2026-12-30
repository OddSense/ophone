package com.studiobing.ophone.far;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Flow;

/**
 * Public places that keep files for anybody without an account, found by what's in them (they call it Blossom). They only ever get something that's closed,
 * with a key they've never seen, and the phone takes it away again once it has arrived.
 */
final class Depot {
    /** The most that's sent at once, and what's small enough to be in two places. */
    static final int MOST = 16 << 20;
    private static final int SMALL = 1 << 20, PIECE = 16 << 10;
    private static final int KIND = 24242;

    interface Progress {
        /** @param part from 0 to 1 */
        void at(float part);
    }

    private final HttpClient http;
    private final List<String> places;

    Depot(HttpClient http, List<String> places) {
        this.http = http;
        this.places = places;
    }

    private static String allow(byte[] secret, String what, String hash) {
        long now = System.currentTimeMillis() / 1000;
        Event event = Event.of(secret, now - 5, KIND, List.of(List.of("t", what), List.of("x", hash), List.of("expiration", String.valueOf(now + 600))), what);
        return "Nostr " + Base64.getEncoder().encodeToString(event.json().toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Hands it over piece by piece, to know how much is on its way. */
    private static HttpRequest.BodyPublisher body(byte[] what, Progress progress) {
        return new HttpRequest.BodyPublisher() {
            @Override
            public long contentLength() {
                return what.length;
            }

            @Override
            public void subscribe(Flow.Subscriber<? super ByteBuffer> to) {
                to.onSubscribe(new Flow.Subscription() {
                    private int at;
                    private long wanted;
                    private boolean busy, over;

                    @Override
                    public void request(long more) {
                        wanted += more;
                        // It asks again while it's being handed something.
                        if (busy) return;
                        busy = true;
                        while (!over && wanted > 0) {
                            wanted--;
                            int length = Math.min(PIECE, what.length - at);
                            ByteBuffer piece = ByteBuffer.wrap(what, at, length).slice();
                            at += length;
                            progress.at((float) at / what.length);
                            to.onNext(piece);
                            if (at == what.length) {
                                over = true;
                                to.onComplete();
                            }
                        }
                        busy = false;
                    }

                    @Override
                    public void cancel() {
                        over = true;
                    }
                });
            }
        };
    }

    /**
     * @param secret a key that's only for this one, to take it away again
     * @return where it is now
     */
    List<String> bring(byte[] what, String hash, byte[] secret, Progress progress) throws IOException, InterruptedException {
        List<String> where = new ArrayList<>();
        IOException last = new IOException("No places");
        for (String place : places) {
            try {
                boolean first = where.isEmpty();
                HttpRequest request = HttpRequest.newBuilder(URI.create(place + "/upload")).timeout(Duration.ofSeconds(30 + what.length / 50_000)).header("Authorization", allow(secret, "upload", hash))
                    .header("Content-Type", "application/octet-stream").header("X-SHA-256", hash).PUT(body(what, first ? progress : part -> {
                    })).build();
                int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                if (status / 100 == 2) where.add(place + "/" + hash);
                else last = new IOException("Status " + status);
            } catch (IOException e) {
                last = e;
            }
            if (where.size() == (what.length < SMALL ? 2 : 1)) break;
        }
        if (where.isEmpty()) throw last;
        return where;
    }

    List<String> places() {
        return places;
    }

    /**
     * Something small that's only worth anything right now, at one place and without trying for long.
     *
     * @return where it is now
     */
    String leave(String place, byte[] what, String hash, byte[] secret) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(place + "/upload")).timeout(Duration.ofSeconds(10)).header("Authorization", allow(secret, "upload", hash))
            .header("Content-Type", "application/octet-stream").header("X-SHA-256", hash).PUT(HttpRequest.BodyPublishers.ofByteArray(what)).build();
        int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        if (status / 100 != 2) throw new IOException("Status " + status);
        return place + "/" + hash;
    }

    /** Only from the places this phone uses itself, so nobody can make it open just any address. */
    boolean trusts(String address) {
        return places.stream().anyMatch(place -> address.startsWith(place + "/") && address.length() == place.length() + 65);
    }

    /** Whether it's still there, as far as that place says. */
    boolean has(String address) throws InterruptedException {
        if (!trusts(address)) return false;
        try {
            return http.send(HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofSeconds(20)).method("HEAD", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding()).statusCode() / 100 == 2;
        } catch (IOException e) {
            // Nobody knows, and then it isn't brought again just because of that.
            return true;
        }
    }

    byte[] fetch(List<String> from, String hash, int size, Progress progress) throws IOException, InterruptedException {
        IOException last = new IOException("Nowhere to be found");
        for (String address : from) {
            if (!trusts(address)) continue;
            HttpRequest request = HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofSeconds(30)).build();
            try {
                HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = response.body()) {
                    if (response.statusCode() != 200) throw new IOException("Status " + response.statusCode());
                    ByteArrayOutputStream all = new ByteArrayOutputStream(size);
                    byte[] piece = new byte[PIECE];
                    for (int read; (read = in.read(piece)) >= 0; ) {
                        all.write(piece, 0, read);
                        if (all.size() > size) throw new IOException("Too long");
                        progress.at((float) all.size() / size);
                    }
                    byte[] what = all.toByteArray();
                    if (what.length != size || !HexFormat.of().formatHex(Curve.sha().digest(what)).equals(hash)) throw new IOException("Not what was sent");
                    return what;
                }
            } catch (IOException e) {
                last = e;
            }
        }
        throw last;
    }

    void remove(List<String> from, String hash, byte[] secret) throws InterruptedException {
        for (String address : from) {
            if (!trusts(address)) continue;
            try {
                http.send(HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofSeconds(20)).header("Authorization", allow(secret, "delete", hash)).DELETE().build(), HttpResponse.BodyHandlers.discarding());
            } catch (IOException ignored) {
                // They clean up on their own at some point.
            }
        }
    }
}
