package com.studiobing.ophone;

import com.studiobing.ophone.far.Letter;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * The pictures of groups. Every letter to a group says which one it has, like it says what it's called, but the picture itself is too large for that. It
 * only goes to the others when somebody has chosen it or has added them, and a phone that still doesn't have it asks one after the other for it. That's how
 * it gets to somebody whose server's private messages have no room for pictures, once there's another way.
 * <p>
 * What it's called is made of what's in it, so nobody can send anything else than what the group has.
 */
final class GroupPhotos {
    /** How large one is, and how large its file may be, which is what fits into a letter. */
    private static final int SIDE = 256, LARGEST = Letter.LOOK;
    /** Nobody sends a larger one, and this much can't be too much for anybody's computer. */
    private static final long PIXELS = 1 << 20;
    /** After how many milliseconds somebody gets asked for it, then somebody else, and then all of them again. */
    private static final int WAIT = 10_000, NEXT = 20_000, LATER = 6 * 60 * 60_000;
    /** How long it takes until the same one gets it again. */
    private static final int AGAIN = 60_000;
    /** What a letter says that asks for it. */
    static final String ASKS = "photo";

    private final Phone phone;
    private final Chats chats;
    private final Path folder;
    /** Who has asked for which one, and when. */
    private final Map<String, Long> asked = new HashMap<>();

    GroupPhotos(Phone phone, Chats chats, Path folder) {
        this.phone = phone;
        this.chats = chats;
        this.folder = folder;
        phone.contacts.faces.groups = folder;
    }

    /** What {@link Faces} knows it by. */
    private static String file(String id) {
        return Faces.GROUP + id + ".jpg";
    }

    static String id(byte[] photo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(photo), 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether it's on this phone. */
    private boolean has(Group group) {
        if (group.there == null) group.there = Files.isRegularFile(folder.resolve(file(group.photo)));
        return group.there;
    }

    /** In a circle. False if the group has none, or it isn't on this phone. */
    boolean draw(Canvas c, Group group, float x, float y, float size) {
        if (!group.pictured() || !has(group)) return false;
        // Until it has been read there's only the circle, or the ones in the group would be there for a moment.
        if (!phone.contacts.faces.photo(c, file(group.photo), x, y, size)) c.fade(x, y, size, size, size / 2, 0xFFA5ABB9, 0xFF858994);
        return true;
    }

    // ---------------------------------------------------------------- what the player does

    /** Makes it small, and the group has it after that. */
    void choose(Chats.Talk talk, BufferedImage from) {
        chats.work(() -> {
            try {
                byte[] made = Prints.jpeg(Prints.shrink(from, SIDE), LARGEST);
                String id = id(made);
                write(id, made);
                MinecraftClient.getInstance().execute(() -> chats.groups.photo(talk, id, made));
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't keep the photo of a group: {}", e.getClass().getSimpleName());
            }
        });
    }

    private void write(String id, byte[] what) throws IOException {
        Files.createDirectories(folder);
        Files.write(folder.resolve(file(id)), what);
    }

    /** Nobody looks at it anymore, unless it's another group's too. */
    void drop(@Nullable String id) {
        if (id == null || id.isEmpty() || chats.groups().stream().anyMatch(one -> id.equals(one.group.photo))) return;
        phone.contacts.faces.drop(file(id));
        chats.work(() -> {
            try {
                Files.deleteIfExists(folder.resolve(file(id)));
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't delete the photo of a group: {}", e.getClass().getSimpleName());
            }
        });
    }

    /** To some of them, if it's here. */
    void give(Chats.Talk talk, List<Letter.Member> to) {
        Group group = talk.group;
        if (!group.pictured() || !has(group)) return;
        String id = group.photo;
        chats.work(() -> {
            try {
                byte[] what = Files.readAllBytes(folder.resolve(file(id)));
                MinecraftClient.getInstance().execute(() -> {
                    if (id.equals(group.photo) && !group.left) chats.groups.give(group, to, what);
                });
            } catch (IOException e) {
                OPhone.LOG.info("oPhone doesn't have the photo of a group anymore");
            }
        });
    }

    // ---------------------------------------------------------------- what comes in

    /** Somebody in the group doesn't have it. */
    void asked(Chats.Talk talk, Letter.Member from) {
        if (talk.stranger()) return;
        long now = System.currentTimeMillis();
        asked.values().removeIf(time -> now - time > AGAIN);
        if (asked.putIfAbsent(talk.group.id + " " + from.name(), now) == null) give(talk, List.of(from));
    }

    /** From somebody in the group, who could send anything. */
    void came(Chats.Talk talk, byte[] what) {
        Group group = talk.group;
        if (talk.stranger() || group.left || !group.pictured() || has(group) || what.length > LARGEST || !id(what).equals(group.photo)) return;
        String id = group.photo;
        chats.work(() -> {
            boolean fine = false;
            try {
                Prints.read(what, SIDE, PIXELS);
                write(id, what);
                fine = true;
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.info("oPhone can't show the photo of a group: {}", e.getClass().getSimpleName());
            }
            boolean good = fine;
            MinecraftClient.getInstance().execute(() -> {
                if (!id.equals(group.photo)) {
                    drop(id);
                    return;
                }
                group.there = good;
                // It won't get any better by asking somebody else.
                if (!good) group.again = Long.MAX_VALUE;
                phone.contacts.faces.drop(file(id));
                chats.touch(talk);
            });
        });
    }

    /** Once a second. Asks for the ones that aren't here. */
    void tick() {
        long now = System.currentTimeMillis();
        for (Chats.Talk talk : chats.groups()) {
            Group group = talk.group;
            if (talk.stranger() || group.left || !group.pictured() || has(group)) continue;
            // Most likely it's on its way already.
            if (group.again == 0) group.again = now + WAIT;
            if (now < group.again) continue;
            List<Letter.Member> all = new ArrayList<>(chats.groups.near(group));
            if (all.isEmpty()) continue;
            // Whoever has told this phone about it surely knows what it's about.
            all.sort(Comparator.comparing(one -> !one.name().equals(group.teller)));
            if (group.asks < all.size()) {
                chats.groups.ask(group, all.get(group.asks++));
                group.again = now + NEXT;
            } else {
                group.asks = 0;
                group.again = now + LATER;
            }
        }
    }

    /** On another server there can be another way. */
    void clear() {
        for (Chats.Talk talk : chats.groups()) if (talk.group.again != Long.MAX_VALUE) {
            talk.group.again = 0;
            talk.group.asks = 0;
        }
    }
}
