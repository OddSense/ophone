package com.studiobing.ophone.far;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** A made-up relay on this computer, and a place for photos next to it, both of which can be difficult when they're told to. */
public final class TestRelay implements AutoCloseable {
    private final ServerSocket door = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
    private final HttpServer depot = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    public final List<JsonObject> events = new CopyOnWriteArrayList<>();
    public final List<Guest> guests = new CopyOnWriteArrayList<>();
    public final Map<String, byte[]> blobs = new ConcurrentHashMap<>();
    public final List<String> uploads = new CopyOnWriteArrayList<>();
    /** What was only passed on. */
    public final List<JsonObject> passed = new CopyOnWriteArrayList<>();
    /** Says no to everything, says no to photos, wants to know who's asking, and lets nobody in. */
    public volatile boolean refuses, full, strict, shut;
    /** Loses the next letter together with the connection it came over. */
    public volatile boolean drops;
    /** The most it hands over at once. */
    public volatile int most = 500;
    public volatile int proofs;

    public final class Guest {
        private final Socket socket;
        private final Map<String, JsonObject> questions = new java.util.concurrent.ConcurrentHashMap<>();
        private boolean proven;

        Guest(Socket socket) {
            this.socket = socket;
        }

        synchronized void say(String text) {
            try {
                byte[] all = text.getBytes(StandardCharsets.UTF_8);
                OutputStream out = socket.getOutputStream();
                out.write(0x81);
                if (all.length < 126) out.write(all.length);
                else if (all.length < 65536) out.write(new byte[]{126, (byte) (all.length >> 8), (byte) all.length});
                else out.write(new byte[]{127, 0, 0, 0, 0, (byte) (all.length >> 24), (byte) (all.length >> 16), (byte) (all.length >> 8), (byte) all.length});
                out.write(all);
                out.flush();
            } catch (IOException ignored) {
            }
        }

        public void throwOut() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }

        private void serve() throws Exception {
            DataInputStream in = new DataInputStream(socket.getInputStream());
            StringBuilder head = new StringBuilder();
            while (!head.toString().endsWith("\r\n\r\n")) head.append((char) in.readUnsignedByte());
            String key = head.toString().lines().filter(line -> line.toLowerCase().startsWith("sec-websocket-key:")).findFirst().orElseThrow().split(":")[1].strip();
            String answer = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
            socket.getOutputStream().write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + answer + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            if (strict) say("[\"AUTH\",\"prove-it\"]");
            StringBuilder parts = new StringBuilder();
            while (true) {
                int first = in.readUnsignedByte(), second = in.readUnsignedByte();
                long length = second & 127;
                if (length == 126) length = in.readUnsignedShort();
                else if (length == 127) length = in.readLong();
                byte[] mask = new byte[4], all = new byte[(int) length];
                in.readFully(mask);
                in.readFully(all);
                for (int i = 0; i < all.length; i++) all[i] ^= mask[i % 4];
                int kind = first & 15;
                if (kind == 8) return;
                if (kind == 9) {
                    synchronized (this) {
                        socket.getOutputStream().write(new byte[]{(byte) 0x8A, 0});
                    }
                    continue;
                }
                if (kind > 2) continue;
                parts.append(new String(all, StandardCharsets.UTF_8));
                if ((first & 128) == 0) continue;
                hear(JsonParser.parseString(parts.toString()).getAsJsonArray());
                parts.setLength(0);
            }
        }

        private void hear(JsonArray said) {
            switch (said.get(0).getAsString()) {
                case "EVENT" -> {
                    JsonObject event = said.get(1).getAsJsonObject();
                    String id = event.get("id").getAsString();
                    if (drops && event.get("kind").getAsInt() == 1059) {
                        drops = false;
                        throwOut();
                        return;
                    }
                    Event read = Event.read(event);
                    boolean fine = !refuses && read != null && read.real();
                    say("[\"OK\",\"" + id + "\"," + fine + ",\"" + (fine ? "" : "blocked: not today") + "\"]");
                    if (fine) bring(event);
                }
                case "REQ" -> {
                    JsonObject filter = said.get(2).getAsJsonObject();
                    String question = said.get(1).getAsString();
                    if (strict && !proven && filter.getAsJsonArray("kinds").get(0).getAsInt() == 1059) {
                        say("[\"CLOSED\",\"" + question + "\",\"auth-required: who are you\"]");
                        return;
                    }
                    questions.put(question, filter);
                    List<JsonObject> found = new ArrayList<>(events.stream().filter(one -> fits(filter, one)).toList());
                    found.sort((a, b) -> Long.compare(b.get("created_at").getAsLong(), a.get("created_at").getAsLong()));
                    int limit = Math.min(most, filter.get("limit").getAsInt());
                    found.stream().limit(limit).forEach(one -> say("[\"EVENT\",\"" + question + "\"," + one + "]"));
                    say("[\"EOSE\",\"" + question + "\"]");
                }
                case "CLOSE" -> questions.remove(said.get(1).getAsString());
                case "AUTH" -> {
                    Event event = Event.read(said.get(1).getAsJsonObject());
                    proven = event != null && event.real() && event.kind() == 22242 && "prove-it".equals(event.tag("challenge"));
                    if (proven) proofs++;
                    say("[\"OK\",\"" + event.id() + "\"," + proven + ",\"\"]");
                }
                default -> throw new IllegalStateException(said.toString());
            }
        }
    }

    public TestRelay() throws IOException {
        Thread thread = new Thread(() -> {
            while (!door.isClosed()) {
                try {
                    Socket socket = door.accept();
                    if (shut) {
                        socket.close();
                        continue;
                    }
                    Guest guest = new Guest(socket);
                    guests.add(guest);
                    Thread one = new Thread(() -> {
                        try {
                            guest.serve();
                        } catch (Exception ignored) {
                        }
                        guests.remove(guest);
                        guest.throwOut();
                    });
                    one.setDaemon(true);
                    one.start();
                } catch (IOException ignored) {
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
        depot.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath().substring(1);
            byte[] body = exchange.getRequestBody().readAllBytes();
            int status = 404;
            byte[] answer = {};
            String with = exchange.getRequestHeaders().getFirst("Authorization");
            Event allowed = with == null ? null : Event.read(JsonParser.parseString(new String(Base64.getDecoder().decode(with.substring(6)), StandardCharsets.UTF_8)).getAsJsonObject());
            if (exchange.getRequestMethod().equals("PUT")) {
                String hash = HexFormat.of().formatHex(Curve.sha().digest(body));
                boolean fine = allowed != null && allowed.real() && allowed.kind() == 24242 && hash.equals(allowed.tag("x")) && "upload".equals(allowed.tag("t"));
                status = full ? 413 : fine ? 201 : 401;
                if (status == 201) {
                    blobs.put(hash, body);
                    uploads.add(allowed.from());
                }
            } else if (exchange.getRequestMethod().equals("DELETE")) {
                status = allowed != null && allowed.real() && path.equals(allowed.tag("x")) && uploads.contains(allowed.from()) && blobs.remove(path) != null ? 204 : 401;
            } else if (blobs.containsKey(path)) {
                status = 200;
                answer = blobs.get(path);
            }
            exchange.sendResponseHeaders(status, answer.length == 0 ? -1 : answer.length);
            if (answer.length > 0) exchange.getResponseBody().write(answer);
            exchange.close();
        });
        depot.start();
    }

    /** Keeps it and passes it on. */
    public void bring(JsonObject event) {
        if (event.get("kind").getAsInt() >= 30000) {
            for (JsonObject one : events) if (same(one, event) && one.get("created_at").getAsLong() > event.get("created_at").getAsLong()) return;
            events.removeIf(one -> same(one, event));
        }
        // Only passed on, like real ones do.
        int kind = event.get("kind").getAsInt();
        if (kind < 20000 || kind >= 30000) events.add(event);
        else passed.add(event);
        for (Guest guest : guests) new LinkedHashMap<>(guest.questions).forEach((question, filter) -> {
            if (fits(filter, event)) guest.say("[\"EVENT\",\"" + question + "\"," + event + "]");
        });
    }

    /** Whether one takes the place of the other. */
    private static boolean same(JsonObject one, JsonObject other) {
        return one.get("kind").equals(other.get("kind")) && one.get("pubkey").equals(other.get("pubkey")) && place(one).equals(place(other));
    }

    private static String place(JsonObject event) {
        for (JsonElement tag : event.getAsJsonArray("tags")) if (tag.getAsJsonArray().get(0).getAsString().equals("d")) return tag.getAsJsonArray().get(1).getAsString();
        return "";
    }

    private static boolean fits(JsonObject filter, JsonObject event) {
        if (filter.has("authors") && !filter.getAsJsonArray("authors").contains(event.get("pubkey"))) return false;
        if (!filter.getAsJsonArray("kinds").contains(event.get("kind"))) return false;
        long at = event.get("created_at").getAsLong();
        if (filter.has("since") && at < filter.get("since").getAsLong() || filter.has("until") && at > filter.get("until").getAsLong()) return false;
        for (String name : filter.keySet()) {
            if (!name.startsWith("#")) continue;
            boolean has = false;
            for (JsonElement tag : event.getAsJsonArray("tags")) has |= tag.getAsJsonArray().get(0).getAsString().equals(name.substring(1)) && filter.getAsJsonArray(name).contains(tag.getAsJsonArray().get(1));
            if (!has) return false;
        }
        return true;
    }

    public void throwOut() {
        guests.forEach(Guest::throwOut);
    }

    public String address() {
        return "ws://127.0.0.1:" + door.getLocalPort();
    }

    public String place() {
        return "http://127.0.0.1:" + depot.getAddress().getPort();
    }

    @Override
    public void close() throws IOException {
        door.close();
        throwOut();
        depot.stop(0);
    }
}
