package com.studiobing.ophone;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Brings a call over the server, for two phones whose networks don't let them reach each other. The browser thinks that the other phone is right here on this
 * computer: whatever it sends there is handed to the server, and what the server brings comes from there. It's closed by the browsers, so this only carries it.
 */
final class Detour implements AutoCloseable {
    /** How long the browser says nothing from one of its places before another one of them counts. */
    private static final long QUIET = 4_000_000_000L;
    private final DatagramSocket socket;
    /** Where the browser is, which can be several places. Only one of them can be the right one for what comes back. */
    private volatile SocketAddress browser;
    private volatile long heard;

    /** @param address one of this computer's own that its network knows, as the browser doesn't use the one that never leaves it */
    Detour(String address, Consumer<byte[]> out) throws IOException {
        socket = new DatagramSocket(new InetSocketAddress(InetAddress.getByName(address), 0));
        Thread thread = new Thread(() -> carry(out), "oPhone detour");
        thread.setDaemon(true);
        thread.start();
    }

    int port() {
        return socket.getLocalPort();
    }

    private void carry(Consumer<byte[]> out) {
        byte[] room = new byte[Relay.Talk.LARGEST + 1];
        while (!socket.isClosed()) {
            DatagramPacket packet = new DatagramPacket(room, room.length);
            try {
                socket.receive(packet);
            } catch (IOException e) {
                continue;
            }
            // Only from this computer.
            if (!packet.getAddress().equals(socket.getLocalAddress()) || packet.getLength() > Relay.Talk.LARGEST) continue;
            long now = System.nanoTime();
            if (browser == null || now - heard > QUIET) browser = packet.getSocketAddress();
            if (!packet.getSocketAddress().equals(browser)) continue;
            heard = now;
            out.accept(Arrays.copyOf(room, packet.getLength()));
        }
    }

    /** From the other phone. */
    void hear(byte[] what) {
        SocketAddress to = browser;
        if (to == null) return;
        try {
            socket.send(new DatagramPacket(what, what.length, to));
        } catch (IOException ignored) {
            // Some always get lost, and calls can live with that.
        }
    }

    @Override
    public void close() {
        socket.close();
    }
}
