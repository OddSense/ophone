package com.studiobing.ophone.web;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Carries messages to Chrome and back. */
interface Wire {
    void send(String message) throws IOException;

    void close();

    /**
     * Straight through the program's own input and output, so nothing else on the computer can listen in or take over. Chrome also quits by itself
     * when the game is gone, however that happened.
     */
    static Wire pipe(InputStream from, OutputStream to, Consumer<String> messages, Runnable gone) {
        Web.thread("oPhone Chrome", () -> {
            byte[] buffer = new byte[1 << 20];
            int length = 0;
            try {
                while (true) {
                    if (length == buffer.length) buffer = Arrays.copyOf(buffer, buffer.length * 2);
                    int read = from.read(buffer, length, buffer.length - length);
                    if (read < 0) break;
                    int start = 0;
                    for (int i = length; i < length + read; i++) {
                        if (buffer[i] != 0) continue;
                        messages.accept(new String(buffer, start, i - start, StandardCharsets.UTF_8));
                        start = i + 1;
                    }
                    length += read;
                    if (start > 0) System.arraycopy(buffer, start, buffer, 0, length -= start);
                }
            } catch (IOException ignored) {
            }
            gone.run();
        });
        return new Wire() {
            @Override
            public synchronized void send(String message) throws IOException {
                to.write(message.getBytes(StandardCharsets.UTF_8));
                to.write(0);
                to.flush();
            }

            @Override
            public void close() {
                try {
                    to.close();
                } catch (IOException ignored) {
                }
            }
        };
    }

    /** For Windows, where Java can't hand over the pipes Chrome wants. Only this computer can connect, at a random address. */
    static Wire socket(URI address, Consumer<String> messages, Runnable gone) throws IOException {
        StringBuilder parts = new StringBuilder();
        WebSocket socket;
        try {
            socket = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(address, new WebSocket.Listener() {
                @Override
                public CompletionStage<?> onText(WebSocket from, CharSequence data, boolean last) {
                    parts.append(data);
                    if (last) {
                        String message = parts.toString();
                        parts.setLength(0);
                        messages.accept(message);
                    }
                    from.request(1);
                    return null;
                }

                @Override
                public CompletionStage<?> onClose(WebSocket from, int status, String reason) {
                    gone.run();
                    return null;
                }

                @Override
                public void onError(WebSocket from, Throwable error) {
                    gone.run();
                }
            }).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IOException("Couldn't connect to the browser", e);
        }
        return new Wire() {
            private CompletableFuture<WebSocket> last = CompletableFuture.completedFuture(socket);

            @Override
            public synchronized void send(String message) {
                // One at a time, or it refuses.
                last = last.thenCompose(s -> s.sendText(message, true));
            }

            @Override
            public void close() {
                socket.abort();
            }
        };
    }
}
