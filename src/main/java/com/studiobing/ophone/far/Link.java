package com.studiobing.ophone.far;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The connection to one relay. When it's lost it comes back by itself, after a longer wait each time. Everything in here happens on the one thread that
 * all of them share.
 */
final class Link {
    interface Ear {
        /** It's connected, so whatever should be asked can be asked. */
        void up(Link link);

        void event(Link link, String question, Event event);

        /** That was everything it had, and from now on it's only what's new. */
        void all(Link link, String question);

        void answer(Link link, String id, boolean taken, String why);
    }

    /** No letter is longer than this. */
    private static final int LONGEST = 100_000;
    private static final int FIRST = 2, LAST = 300, PING = 45;
    /** Relays don't like more than a few at once. */
    private static final int BURST = 12, EACH = 200;

    final String address;
    private final HttpClient http;
    private final ScheduledExecutorService work;
    private final Ear ear;
    /** For the relays that want to know who's asking for letters. */
    private final byte[] box;
    private final Map<String, String> questions = new LinkedHashMap<>();
    private final Deque<String> waiting = new ArrayDeque<>();
    private int left = BURST;
    private @Nullable WebSocket socket;
    /** Counts the connections, so nothing from an old one is mistaken for something from the new one. */
    private int number, failed;
    private boolean wanted, sending, heard, asked;
    private String challenge = "", proof = "";
    private @Nullable ScheduledFuture<?> pulse, refill;

    Link(String address, HttpClient http, ScheduledExecutorService work, Ear ear, byte[] box) {
        this.address = address;
        this.http = http;
        this.work = work;
        this.ear = ear;
        this.box = box;
    }

    boolean up() {
        return socket != null;
    }

    void open() {
        if (wanted) return;
        wanted = true;
        failed = 0;
        connect();
    }

    void close() {
        wanted = false;
        questions.clear();
        drop();
    }

    private void drop() {
        number++;
        if (socket != null) socket.abort();
        socket = null;
        sending = false;
        challenge = proof = "";
        asked = false;
        waiting.clear();
        if (pulse != null) pulse.cancel(false);
        if (refill != null) refill.cancel(false);
        pulse = refill = null;
    }

    private void later(Runnable what) {
        try {
            work.execute(what);
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    private void connect() {
        if (!wanted) return;
        int mine = ++number;
        Executor here = this::later;
        http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(15)).buildAsync(URI.create(address), new Listener(mine)).whenCompleteAsync((to, error) -> {
            if (mine != number) {
                if (to != null) to.abort();
                return;
            }
            if (error != null) {
                lost(mine);
                return;
            }
            socket = to;
            heard = true;
            left = BURST;
            pulse = work.scheduleWithFixedDelay(this::pulse, PING, PING, TimeUnit.SECONDS);
            refill = work.scheduleWithFixedDelay(this::refill, EACH, EACH, TimeUnit.MILLISECONDS);
            ear.up(this);
        }, here);
    }

    private void lost(int which) {
        if (which != number) return;
        drop();
        if (!wanted) return;
        // Not all phones at the same moment after a relay was away.
        double wait = Math.min(LAST, FIRST * Math.pow(2, Math.min(failed++, 10))) * (0.75 + 0.5 * Math.random());
        int mine = number;
        try {
            work.schedule(() -> {
                if (mine == number) connect();
            }, (long) (wait * 1000), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) {
        }
    }

    /** A connection can be gone without anybody noticing. */
    private void pulse() {
        if (socket == null) return;
        if (!heard) {
            lost(number);
            return;
        }
        heard = false;
        int mine = number;
        if (!sending) socket.sendPing(ByteBuffer.allocate(0)).exceptionally(error -> {
            later(() -> lost(mine));
            return null;
        });
    }

    private void refill() {
        if (left < BURST) left++;
        pump();
    }

    private void send(String text) {
        if (socket == null) return;
        waiting.add(text);
        pump();
    }

    private void pump() {
        if (sending || socket == null || waiting.isEmpty() || left <= 0) return;
        left--;
        sending = true;
        int mine = number;
        socket.sendText(waiting.poll(), true).whenCompleteAsync((to, error) -> {
            if (mine != number) return;
            sending = false;
            if (error != null) lost(mine);
            else pump();
        }, this::later);
    }

    void publish(Event event) {
        send("[\"EVENT\"," + event.json() + "]");
    }

    /** Asks for something, and for whatever comes later. The same question again takes the place of the one before. */
    void ask(String question, JsonObject filter) {
        String text = "[\"REQ\",\"" + question + "\"," + filter + "]";
        questions.put(question, text);
        send(text);
    }

    boolean asks(String question) {
        return questions.containsKey(question);
    }

    void forget(String question) {
        if (questions.remove(question) != null) send("[\"CLOSE\",\"" + question + "\"]");
    }

    // ---------------------------------------------------------------- what it says

    private final class Listener implements WebSocket.Listener {
        private final int mine;
        private final StringBuilder parts = new StringBuilder();

        Listener(int mine) {
            this.mine = mine;
        }

        @Override
        public @Nullable CompletionStage<?> onText(WebSocket from, CharSequence data, boolean last) {
            if (parts.length() + data.length() > LONGEST) {
                from.abort();
                later(() -> lost(mine));
                return null;
            }
            parts.append(data);
            if (!last) {
                from.request(1);
                return null;
            }
            String text = parts.toString();
            parts.setLength(0);
            later(() -> {
                if (mine == number) {
                    heard = true;
                    read(text);
                }
                // The next one only now, so a relay can't be faster than the phone.
                from.request(1);
            });
            return null;
        }

        @Override
        public @Nullable CompletionStage<?> onPong(WebSocket from, ByteBuffer message) {
            later(() -> heard |= mine == number);
            from.request(1);
            return null;
        }

        @Override
        public @Nullable CompletionStage<?> onClose(WebSocket from, int status, String reason) {
            later(() -> lost(mine));
            return null;
        }

        @Override
        public void onError(WebSocket from, Throwable error) {
            later(() -> lost(mine));
        }
    }

    private void read(String text) {
        try {
            JsonArray said = JsonParser.parseString(text).getAsJsonArray();
            // It works, so the next time it's gone doesn't have to wait long.
            failed = 0;
            switch (said.get(0).getAsString()) {
                case "EVENT" -> {
                    Event event = Event.read(said.get(2).getAsJsonObject());
                    if (event != null) ear.event(this, said.get(1).getAsString(), event);
                }
                case "EOSE" -> ear.all(this, said.get(1).getAsString());
                case "OK" -> {
                    String id = said.get(1).getAsString();
                    boolean taken = said.get(2).getAsBoolean();
                    if (!id.equals(proof)) ear.answer(this, id, taken, said.size() > 3 ? said.get(3).getAsString() : "");
                    else if (taken) List.copyOf(questions.values()).forEach(this::send);
                }
                case "AUTH" -> {
                    challenge = said.get(1).getAsString();
                    if (asked) prove();
                }
                case "CLOSED" -> {
                    if (!said.toString().contains("auth-required")) return;
                    asked = true;
                    if (proof.isEmpty()) prove();
                }
                default -> {
                }
            }
        } catch (RuntimeException ignored) {
            // Whatever that was, it isn't for a phone.
        }
    }

    /** Shows that the letters it asks for are its own (NIP-42). */
    private void prove() {
        if (challenge.isEmpty() || challenge.length() > 200) return;
        Event event = Event.of(box, System.currentTimeMillis() / 1000, 22242, List.of(List.of("relay", address), List.of("challenge", challenge)), "");
        proof = event.id();
        send("[\"AUTH\"," + event.json() + "]");
    }
}
