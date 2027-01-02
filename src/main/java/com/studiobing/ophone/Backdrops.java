package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Account;
import com.studiobing.ophone.far.Gallery;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/**
 * Which wallpaper others have, so the phone in somebody's hand looks like theirs, and tells them about this one. A server with oPhone passes it on. On all
 * others it goes the way of profile pictures, see {@link Profiles}, so without messages from anywhere and Cubit everybody has the usual one.
 * <p>
 * The phone's own wallpapers are only a word. A photo goes along as a very small one, and only if it was taken in the game: what somebody has brought from
 * their computer, or what was on their screen, is nobody else's business, so others see the usual wallpaper instead.
 */
final class Backdrops implements Gallery.Ear {
    /** How high a photo is for others, and how large the file may get. */
    private static final int HIGH = 520, LARGEST = 14_000;
    /** How long nothing may have changed before the server hears of it, and before the relays do, in ticks. Somebody who's choosing tries many. */
    private static final int SOON = 60, LATER = 200;
    private static final int LEAVES = 5000;
    private static final Pattern WORD = Pattern.compile("(?:" + Wallpaper.ART + "[a-z]{1,24}|" + Wallpaper.COLOR + "\\d{1,2}|" + Wallpaper.WEATHER + ")");

    /** What somebody has on their phone: one of the words of {@link Wallpaper}, or a photo that's read already. */
    static final class Theirs {
        static final Theirs USUAL = new Theirs(Wallpaper.of(Wallpaper.USUAL));
        final @Nullable String word;
        /** Until it's on the graphics chip. */
        private @Nullable NativeImage photo;
        private @Nullable GpuTextureView view;

        private Theirs(@Nullable String word) {
            this.word = word;
        }

        /** The photo, or null once they have another one. Only while something is drawn. */
        @Nullable GpuTextureView view() {
            if (photo != null) view = Art.upload("wallpaper of somebody", Art.sizes(photo));
            photo = null;
            return view;
        }

        boolean there() {
            return word != null || photo != null || view != null;
        }

        private void close() {
            if (photo != null) photo.close();
            if (view != null) {
                view.close();
                view.texture().close();
            }
            photo = null;
            view = null;
        }
    }

    private final Phone phone;
    private final Path folder;
    private Gallery gallery;
    private Account account;
    /** What the server says, and what's known from the relays. */
    private final Map<UUID, Theirs> told = new HashMap<>(), far = new HashMap<>();
    /** What this phone has now and since when, and what the server and the relays were last told. */
    private @Nullable String now, server, relays;
    private int since, ticks;
    private boolean said, packs;
    private long leaves;

    Backdrops(Phone phone) {
        this.phone = phone;
        folder = phone.settings.folder().resolve("backdrops");
        connect(new GameAccount(MinecraftClient.getInstance()));
    }

    /** Uses this account from now on. */
    void connect(Account account) {
        if (gallery != null) gallery.close();
        empty(far);
        said = false;
        this.account = account;
        gallery = Gallery.backdrops(account, new Chats.Shelf(folder), new Chats.Shelf(phone.settings.folder().resolve("messages")), folder.resolve("players"), this, MinecraftClient.getInstance()::execute);
    }

    /** Another server knows nothing yet, and has other players. */
    void enter() {
        empty(told);
        server = null;
    }

    private static void empty(Map<UUID, Theirs> all) {
        all.values().forEach(Theirs::close);
        all.clear();
    }

    private static void put(Map<UUID, Theirs> all, UUID who, Theirs one) {
        Theirs before = all.put(who, one);
        if (before != null && before != one) before.close();
    }

    void close() {
        gallery.close();
    }

    // ---------------------------------------------------------------- this one

    /** What others may see of this phone, as a word or the name of a photo. */
    private String mine() {
        String what = Wallpaper.now(phone);
        if (!Wallpaper.photo(what)) return what;
        Path file = phone.photos.named(what);
        return file != null && phone.photos.facts.of(file).game() ? what : Wallpaper.of(Wallpaper.USUAL);
    }

    /** As it's sent, or null if the photo can't be read. Takes a while for one. */
    private byte @Nullable [] pack(String what, @Nullable Path file, float shape) {
        if (file == null) return what.getBytes(StandardCharsets.UTF_8);
        try {
            BufferedImage all = Prints.read(Files.readAllBytes(file), 1280);
            int wide = Math.min(all.getWidth(), Math.round(all.getHeight() * shape)), high = Math.min(all.getHeight(), Math.round(all.getWidth() / shape));
            BufferedImage middle = all.getSubimage((all.getWidth() - wide) / 2, (all.getHeight() - high) / 2, wide, high);
            return Prints.jpeg(Prints.shrink(middle, Math.max(HIGH, Math.round(HIGH * shape))), LARGEST);
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't show others the wallpaper: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private @Nullable Path file(String what) {
        return Wallpaper.photo(what) ? phone.photos.named(what) : null;
    }

    /** How wide the glass is for its height, as wide as it ever gets. */
    private float shape() {
        Handset what = phone.look().handset;
        return Math.max(what.size.glass(), what.open == null ? 0 : what.open.glass()) / (float) Pose.GLASS_HEIGHT;
    }

    private boolean reaches() {
        return phone.look().anywhere || phone.look().cubit;
    }

    void tick(MinecraftClient client) {
        ticks++;
        if (ticks % 10 != 0) return;
        // Nobody sees the phone at all if it isn't shown.
        String what = phone.look().shown ? mine() : null;
        if (!Objects.equals(what, now)) {
            now = what;
            since = ticks;
        }
        boolean passes = Chats.takes(Relay.Back.ID);
        if (passes && now != null && !now.equals(server) && !packs && ticks - since >= SOON) pass(now);
        relay(client, passes);
    }

    private void pass(String what) {
        packs = true;
        Path file = file(what);
        float shape = shape();
        CompletableFuture.supplyAsync(() -> pack(what, file, shape)).thenAcceptAsync(packed -> {
            packs = false;
            // By now it may be another server, which hasn't heard anything yet.
            if (!Chats.takes(Relay.Back.ID)) return;
            server = what;
            if (packed != null && packed.length <= Relay.Back.LARGEST) ClientPlayNetworking.send(new Relay.Back(packed));
        }, MinecraftClient.getInstance());
    }

    /** Only where the server doesn't do it, and only next to one of the others whose relays it uses. */
    private void relay(MinecraftClient client, boolean passes) {
        long time = System.currentTimeMillis();
        if (reaches() && phone.look().shown) leaves = 0;
        else if (said && relays != null) {
            // Whoever doesn't want to be seen there anymore isn't.
            leaves = time;
            relays = null;
            gallery.mine(null, () -> null);
        }
        if (phone.online() && time - leaves < LEAVES) return;
        boolean on = phone.online() && !passes && client.world != null && !client.isInSingleplayer() && (phone.chats.far.connected() || phone.feed.cubit.connected());
        gallery.on(on);
        if (!on) {
            said = false;
            return;
        }
        if (now == null || said && now.equals(relays) || ticks - since < LATER) return;
        said = true;
        relays = now;
        String what = now;
        // Without a word everybody has the usual one anyway.
        if (what.equals(Theirs.USUAL.word)) {
            gallery.mine(null, () -> null);
            return;
        }
        Path file = file(what);
        float shape = shape();
        gallery.mine(what, () -> pack(what, file, shape));
    }

    // ---------------------------------------------------------------- others

    /** What's on somebody's phone, or the usual one as long as nobody knows. */
    Theirs of(UUID who) {
        if (phone.contacts.blocks(who)) return Theirs.USUAL;
        Theirs one = told.get(who);
        if (one != null) return one;
        if (!reaches() || who.equals(account.id()) || !Contacts.real(who)) return Theirs.USUAL;
        gallery.want(who);
        return far.getOrDefault(who, Theirs.USUAL);
    }

    /** From the server. */
    void told(UUID who, byte[] what) {
        read(what, one -> put(told, who, one));
    }

    @Override
    public void picture(UUID player, long time, @Nullable String file) {
        if (file == null) {
            put(far, player, Theirs.USUAL);
            return;
        }
        Path from = folder.resolve("players").resolve(file);
        CompletableFuture.supplyAsync(() -> {
            try {
                return Files.readAllBytes(from);
            } catch (IOException e) {
                return new byte[0];
            }
        }).thenAcceptAsync(what -> read(what, one -> put(far, player, one)), MinecraftClient.getInstance());
    }

    /** Anybody could send anything, so it's either a word that this phone knows, or a small photo that Java itself can read. */
    private static void read(byte[] what, java.util.function.Consumer<Theirs> to) {
        if (what.length == 0 || what.length > Relay.Back.LARGEST) return;
        if (what[0] != (byte) 0xFF) {
            to.accept(word(what));
            return;
        }
        CompletableFuture.supplyAsync(() -> {
            try {
                return Prints.image(Prints.read(what, 2 * HIGH, 4_000_000));
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }).thenAcceptAsync(image -> {
            if (image == null) return;
            Theirs one = new Theirs(null);
            one.photo = image;
            to.accept(one);
        }, MinecraftClient.getInstance());
    }

    /** One from a newer phone that this one doesn't have is the usual one. */
    private static Theirs word(byte[] what) {
        String word = new String(Arrays.copyOf(what, Math.min(what.length, 64)), StandardCharsets.UTF_8);
        boolean fine = WORD.matcher(word).matches() && (!word.startsWith(Wallpaper.ART) || Wallpaper.OWN.contains(word.substring(Wallpaper.ART.length())));
        return fine && !word.equals(Theirs.USUAL.word) ? new Theirs(word) : Theirs.USUAL;
    }
}
