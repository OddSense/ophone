package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.stb.STBIWriteCallback;
import org.lwjgl.stb.STBImageWrite;
import org.lwjgl.system.MemoryUtil;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Everything that's filmed right now: both sides of a call, what goes to somebody who's far away, and what websites get instead of the computer's real camera. */
final class Cameras {
    /** What a website gets, and how often, in milliseconds. */
    static final int WEB_WIDTH = 600, WEB_HEIGHT = 800;
    private static final int WEB_PACE = 66, REST = 5000;
    /** What somebody far away gets, which has the shape of their glass. */
    static final int CALL_WIDTH = 432, CALL_HEIGHT = CALL_WIDTH * Canvas.HEIGHT / Canvas.WIDTH / 2 * 2;
    /** With several of them, everybody only has a part of the glass, and that has many shapes. */
    static final int GROUP_WIDTH = 336, GROUP_HEIGHT = 448;
    /** What everybody who watches a live gets, and how often, in milliseconds. */
    static final int LIVE_WIDTH = 540, LIVE_HEIGHT = LIVE_WIDTH * Canvas.HEIGHT / Canvas.WIDTH / 2 * 2, LIVE_PACE = 50;
    /** How long it's dark while the phone turns to its other camera, and how close each of them gets. */
    private static final int TURNING = 260;
    private static final float WIDEST = 0.5F, BACK_MOST = 6, FRONT_MOST = 2;
    /** Where the button for zooming stops. */
    private static final float[] STEPS = {0.5F, 1, 2, 3};

    private final Phone phone;
    private final Scenery scenery = new Scenery();
    private @Nullable Lens mine, web, call, live;
    private final Map<String, Seen> theirs = new HashMap<>();
    private long usedMine, usedWeb, usedCall, usedLive, sent;
    /** Whether one of the others can still be filmed for this picture on the screen. */
    private boolean room = true;
    private volatile boolean sending, calling, casting;
    private boolean dark = true;
    /** What the website's camera does: which one it is, when that has changed, how close it is, and how close it's supposed to be. */
    private @Nullable Site filmed;
    private boolean back;
    private long turned;
    private float zoom = 1, zoomTo = 1;
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone film");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    Cameras(Phone phone) {
        this.phone = phone;
    }

    /** One of the others, when they were last looked at, and when they were last filmed. */
    private static final class Seen {
        private final Lens lens;
        private long used, filmed;

        private Seen(Lens lens) {
            this.lens = lens;
        }
    }

    // ---------------------------------------------------------------- calls

    /** In the corner. */
    @Nullable GpuTextureView mine(Calls.Shows shows) {
        return mine(shows, phone.up() ? 380 : 190, phone.up() ? 530 : 265);
    }

    /** @param wide how large it is on the glass */
    @Nullable GpuTextureView mine(Calls.Shows shows, float wide, float high) {
        return mine(shows, sharp(wide), sharp(high));
    }

    private @Nullable GpuTextureView mine(Calls.Shows shows, int wide, int high) {
        AbstractClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null || shows == Calls.Shows.NOTHING) return null;
        if (mine == null) mine = new Lens(scenery);
        usedMine = Util.getMeasuringTimeMs();
        mine.film(player, shows == Calls.Shows.FRONT, wide, high);
        return mine.view();
    }

    /** Before the others are drawn. */
    void next() {
        if (!phone.again) room = true;
    }

    /** With several of them it's always the one who has waited for the longest, as every one of them is as much work as everything else in the game. */
    @Nullable GpuTextureView theirs(String name, Calls.Shows shows, float wide, float high) {
        if (shows == Calls.Shows.NOTHING) return null;
        AbstractClientPlayerEntity there = near(name);
        PlayerListEntry player = Chats.player(name);
        // What they see is only known here when they're around, and otherwise their phone sends it.
        if (there == null && (player == null || shows == Calls.Shows.BACK)) return null;
        long now = Util.getMeasuringTimeMs();
        Seen seen = theirs.computeIfAbsent(name, one -> new Seen(new Lens(scenery)));
        seen.used = now;
        if (!room || theirs.values().stream().anyMatch(one -> one.filmed < seen.filmed && now - one.used < 200)) return seen.lens.view();
        room = false;
        seen.filmed = System.nanoTime();
        if (there != null) seen.lens.film(there, shows == Calls.Shows.FRONT, sharp(wide), sharp(high));
        else seen.lens.pretend(player.getSkinTextures(), name, sharp(wide), sharp(high));
        return seen.lens.view();
    }

    /** What the phone of somebody who isn't around here films, or null if nothing has come from it. */
    @Nullable GpuTextureView far(String name) {
        Calls.Other one = phone.calls.other(name);
        if (near(name) != null || one == null || !(one.wire() instanceof Talking talking)) return null;
        one.look();
        return talking.film.view();
    }

    /** Once for every picture on the screen: films for whoever's in a call with the player and too far away to see them. */
    void call(boolean out) {
        AbstractClientPlayerEntity player = MinecraftClient.getInstance().player;
        long now = Util.getMeasuringTimeMs();
        if (!out || player == null || calling || now - usedCall < WEB_PACE || !phone.calls.films() || !(phone.calls.wire() instanceof Talking talking)) return;
        if (call == null) call = new Lens(scenery);
        usedCall = now;
        boolean group = phone.calls.there().size() > 1;
        int wide = group ? GROUP_WIDTH : CALL_WIDTH, high = group ? GROUP_HEIGHT : CALL_HEIGHT;
        call.film(player, phone.calls.shown() == Calls.Shows.FRONT, wide, high);
        GpuTexture picture = call.picture();
        if (picture == null) return;
        calling = true;
        send(picture, wide, high, talking::show, () -> calling = false);
    }

    // ---------------------------------------------------------------- lives

    /** Once for every picture on the screen: films for the player's own live, and before that for them to see what it's going to look like. */
    void live(OnAir air) {
        AbstractClientPlayerEntity player = MinecraftClient.getInstance().player;
        long now = Util.getMeasuringTimeMs();
        if (player == null || !air.films() || casting || now - usedLive < LIVE_PACE) return;
        if (live == null) live = new Lens(scenery);
        // As even as it can be, whatever the game's own pace is.
        usedLive = now - usedLive < 2 * LIVE_PACE ? usedLive + LIVE_PACE : now;
        live.film(player, air.shows == Calls.Shows.FRONT, LIVE_WIDTH, LIVE_HEIGHT);
        GpuTexture picture = live.picture();
        if (picture == null || !air.casts()) return;
        casting = true;
        int time = air.time();
        send(picture, LIVE_WIDTH, LIVE_HEIGHT, jpeg -> air.show(jpeg, time), () -> casting = false);
    }

    /** What that looks like right now. */
    @Nullable GpuTextureView live() {
        return live == null ? null : live.view();
    }

    private static @Nullable AbstractClientPlayerEntity near(String name) {
        var world = MinecraftClient.getInstance().world;
        if (world != null) for (AbstractClientPlayerEntity one : world.getPlayers()) if (one.getGameProfile().name().equals(name)) return one;
        return null;
    }

    /** Sharper than the glass close up, which makes the edges smooth. */
    private int sharp(float size) {
        return Math.max(2, Math.round(size * (phone.up() ? 1080 : 432) / Canvas.WIDTH));
    }

    // ---------------------------------------------------------------- websites

    /** To the other camera, for the website that's open. */
    void turn() {
        if (filmed != null) phone.web.turn(filmed);
    }

    /** How close everything is, which is 1 for what eyes see. */
    float zoom() {
        return zoomTo;
    }

    /** Closer or farther away, by the notches of a mouse wheel. */
    void zoom(double in) {
        zoomTo = Math.clamp(zoomTo * (float) Math.pow(1.12, in), back ? WIDEST : 1, back ? BACK_MOST : FRONT_MOST);
        // Nobody finds the middle again by themselves.
        if (Math.abs(zoomTo - 1) < 0.04F) zoomTo = 1;
    }

    /** To the next step, and after the last one from the start. */
    void step() {
        float first = back ? WIDEST : 1, most = back ? BACK_MOST : FRONT_MOST;
        for (float step : STEPS) {
            if (step < first || step > most || step <= zoomTo + 0.01F) continue;
            zoomTo = step;
            return;
        }
        zoomTo = first;
    }

    /** Once for every picture on the screen: films for the website that's open and wants it. */
    void feed(@Nullable Site open) {
        Web to = phone.web;
        AbstractClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (open == null || player == null || !to.filming(open)) {
            if (!dark) to.film("");
            dark = true;
            return;
        }
        long now = Util.getMeasuringTimeMs();
        // The website can do that too, with a button of its own.
        if (filmed != open || back != to.back(open)) {
            if (filmed == open) turned = now;
            filmed = open;
            back = to.back(open);
            zoom = zoomTo = 1;
        }
        if (now - turned < TURNING) {
            if (!dark) to.film("");
            dark = true;
            return;
        }
        if (sending || now - sent < WEB_PACE) return;
        if (web == null) web = new Lens(scenery);
        dark = false;
        zoom *= (float) Math.pow(zoomTo / zoom, 1 - Math.exp(-Math.min(now - sent, 500) / 90.0));
        sent = usedWeb = now;
        web.film(player, !back, WEB_WIDTH, WEB_HEIGHT, zoom);
        GpuTexture picture = web.picture();
        if (picture == null) return;
        sending = true;
        send(picture, WEB_WIDTH, WEB_HEIGHT, jpeg -> to.film(java.util.Base64.getEncoder().encodeToString(jpeg)), () -> sending = false);
    }

    /** Copies it off the graphics chip without waiting for that, and packs it on another thread. */
    private void send(GpuTexture picture, int width, int height, Consumer<byte[]> to, Runnable done) {
        int size = width * height * 4;
        var device = RenderSystem.getDevice();
        GpuBuffer buffer = device.createBuffer(() -> "oPhone film", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, size);
        device.createCommandEncoder().copyTextureToBuffer(picture, buffer, 0, () -> {
            byte[] pixels = new byte[width * height * 3];
            try (buffer; var view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, true, false)) {
                ByteBuffer data = view.data();
                byte[] row = new byte[width * 4];
                for (int y = 0; y < height; y++) {
                    data.get((height - 1 - y) * width * 4, row);
                    for (int x = 0, at = y * width * 3; x < width; x++, at += 3) {
                        pixels[at] = row[x * 4];
                        pixels[at + 1] = row[x * 4 + 1];
                        pixels[at + 2] = row[x * 4 + 2];
                    }
                }
            } catch (RuntimeException e) {
                // The next one gets another try.
                done.run();
                OPhone.LOG.warn("oPhone lost a picture of its camera", e);
                return;
            }
            work.execute(() -> {
                try {
                    to.accept(pack(pixels, width, height));
                } finally {
                    done.run();
                }
            });
        }, 0);
    }

    static byte[] pack(byte[] pixels, int width, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);
        ByteBuffer data = MemoryUtil.memAlloc(pixels.length);
        try (STBIWriteCallback write = STBIWriteCallback.create((context, from, size) -> {
            byte[] part = new byte[size];
            MemoryUtil.memByteBuffer(from, size).get(part);
            out.writeBytes(part);
        })) {
            data.put(pixels).flip();
            STBImageWrite.stbi_write_jpg_to_func(write, 0, width, height, 3, data, 82);
        } finally {
            MemoryUtil.memFree(data);
        }
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- putting them away

    /** What nobody looks at anymore only takes memory. */
    void tick() {
        long now = Util.getMeasuringTimeMs();
        if (mine != null && now - usedMine > REST) {
            mine.away();
            mine = null;
        }
        theirs.values().removeIf(one -> {
            boolean rests = now - one.used > REST;
            if (rests) one.lens.away();
            return rests;
        });
        if (web != null && now - usedWeb > REST) {
            web.away();
            web = null;
        }
        if (call != null && now - usedCall > REST) {
            call.away();
            call = null;
        }
        if (live != null && now - usedLive > REST) {
            live.away();
            live = null;
        }
        if (mine == null && theirs.isEmpty() && web == null && call == null && live == null) scenery.forget();
    }
}
