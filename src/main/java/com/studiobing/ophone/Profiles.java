package com.studiobing.ophone;

import com.studiobing.ophone.far.Account;
import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.Gallery;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The pictures that players have chosen for themselves. Everything on the phone shows them, unless this player has given somebody another one. They only go
 * out and come in over the public servers that messages and Cubit use, so without both of those everybody looks like their skin.
 */
final class Profiles implements Gallery.Ear {
    /** How large one is for others. */
    private static final int SIDE = 256, LARGEST = 14_000;
    /** How long it takes to say goodbye, and how long somebody counts as being looked at, in milliseconds. */
    private static final int LEAVES = 5000, LOOKED = 3000;

    /** @param id what it's called in a report */
    private record Picture(String file, String id, long time) {
    }

    private final Phone phone;
    private final Path folder;
    private Gallery gallery;
    private final Map<UUID, Picture> all = new HashMap<>();
    /** What others were last told about this player. */
    private @Nullable String told;
    private boolean said;
    private long leaves;
    /** When which picture was last on the glass. */
    private final Map<String, Long> seen = new HashMap<>();
    private Account account;

    Profiles(Phone phone) {
        this.phone = phone;
        folder = phone.settings.folder().resolve("profile pictures");
        phone.contacts.faces.theirs = this;
        connect(new GameAccount(MinecraftClient.getInstance()));
    }

    /** Uses this account from now on. */
    void connect(Account account) {
        if (gallery != null) gallery.close();
        all.clear();
        said = false;
        this.account = account;
        gallery = new Gallery(account, new Chats.Shelf(folder), new Chats.Shelf(phone.settings.folder().resolve("messages")), folder.resolve("players"), this, MinecraftClient.getInstance()::execute);
    }

    void tick() {
        long time = System.currentTimeMillis();
        if (reaches()) leaves = 0;
        else if (said && told != null) {
            // Whoever turns off both of them doesn't want to be seen there anymore, and that has to be said before it's off.
            leaves = time;
            told = null;
            gallery.mine(null, () -> null);
        }
        if (phone.online() && time - leaves < LEAVES) return;
        // Only next to one of the others, whose servers it uses.
        boolean on = phone.online() && (phone.chats.far.connected() || phone.feed.cubit.connected());
        gallery.on(on);
        if (!on) {
            said = false;
            return;
        }
        String now = shown() ? phone.contacts.me().photo : null;
        if (said && java.util.Objects.equals(now, told)) return;
        said = true;
        told = now;
        Path file = now == null ? null : phone.contacts.faces.folder.resolve(now);
        gallery.mine(now, () -> {
            try {
                return Prints.jpeg(Prints.read(Files.readAllBytes(file), SIDE), LARGEST);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't show others the profile picture", e);
                return null;
            }
        });
    }

    void close() {
        gallery.close();
    }

    /** Whether there's a way to others at all. */
    boolean reaches() {
        return phone.look().anywhere || phone.look().cubit;
    }

    /** Others always see this player's own. Only one from before that was possible waits until the player knows. */
    boolean shown() {
        return phone.look().toldPhoto;
    }

    /** Whether there's one from before others could see it, and the player doesn't know yet that they can now. */
    boolean asks() {
        return reaches() && !phone.look().toldPhoto && phone.contacts.me().photo != null;
    }

    void show() {
        phone.look().toldPhoto = true;
        phone.settings.changed();
    }

    // ---------------------------------------------------------------- what others have chosen

    @Override
    public void picture(UUID player, long time, @Nullable String file) {
        Picture before = all.get(player);
        if (before != null && before.time > time) return;
        if (before != null && !before.file.equals(file)) phone.contacts.faces.drop(before.file);
        if (file == null) all.remove(player);
        else all.put(player, new Picture(file, Gallery.id(player, time), time));
        phone.feed.version++;
    }

    /** What it's called, or null if they have none or it's nothing to be seen. */
    @Nullable String of(Contacts.Contact who) {
        if (!reaches() || who == phone.contacts.me()) return null;
        UUID player = who.uuid;
        if (player == null || !Contacts.real(player)) {
            var here = Chats.player(who.name);
            player = here == null ? null : here.getProfile().id();
        }
        if (player == null || !Contacts.real(player) || player.equals(account.id())) return null;
        gallery.want(player);
        Picture one = all.get(player);
        if (one == null) return null;
        seen.put(one.id, System.currentTimeMillis());
        return who.blocked || phone.feed.hides(bit(player, one)) ? null : one.file;
    }

    /** The ones on the glass right now, by what they're called in reports. */
    List<String> seen() {
        long now = System.currentTimeMillis();
        seen.values().removeIf(time -> now - time > LOOKED);
        return seen.keySet().stream().limit(40).toList();
    }

    void report(Contacts.Contact who, String why) {
        for (Map.Entry<UUID, Picture> one : all.entrySet()) if (one.getValue().file.equals(of(who))) {
            phone.feed.report(bit(one.getKey(), one.getValue()), why);
            return;
        }
    }

    /** Also one that's hidden, for whoever decides about it. */
    void draw(Canvas c, Bit photo, float x, float y, float size) {
        Picture one = all.get(photo.player());
        if (one == null || !phone.contacts.faces.photo(c, one.file, x, y, size)) c.disc(x + size / 2, y + size / 2, size / 2, Canvas.FILL);
    }

    Path file(String name) {
        return folder.resolve("players").resolve(name);
    }

    private static Bit bit(UUID player, Picture one) {
        return new Bit(Bit.Kind.MEMBER, one.id, "", player, "", one.time, one.time / 1000, true, "", null);
    }

    /** As something that can be reported, or null if there's none. Also one that's hidden. */
    @Nullable Bit bit(UUID player) {
        if (reaches() && !player.equals(account.id())) gallery.want(player);
        Picture one = all.get(player);
        return one == null ? null : bit(player, one);
    }
}
