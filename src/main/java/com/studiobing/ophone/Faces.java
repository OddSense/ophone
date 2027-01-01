package com.studiobing.ophone;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/**
 * What players look like, also the ones who are somewhere else: the game finds their skin the same way as for the head of a player that's put down as a
 * block. Until it's there, and for whoever has none, there are their first letters like on every iPhone.
 */
final class Faces {
    /** @param slim whether the arms are only three pixels wide */
    record Look(Identifier skin, boolean slim) {
        static Look of(SkinTextures textures) {
            return new Look(textures.body().texturePath(), textures.model() == PlayerSkinType.SLIM);
        }
    }

    /** An account, with its name spelled the right way. */
    record Account(UUID uuid, String name) {
    }

    /** Where accounts and skins come from. Nothing of it happens on the game's own thread, and what isn't found is null. */
    interface Source {
        CompletableFuture<@Nullable Look> look(@Nullable UUID uuid, String name);

        CompletableFuture<@Nullable Account> account(String name);
    }

    private static final Pattern ACCOUNT = Pattern.compile("\\w{3,16}");
    private static final Source GAME = new Source() {
        @Override
        public CompletableFuture<@Nullable Look> look(@Nullable UUID uuid, String name) {
            MinecraftClient client = MinecraftClient.getInstance();
            return CompletableFuture.supplyAsync(() -> {
                UUID id = uuid;
                if (id == null || !Contacts.real(id)) {
                    Account found = find(name);
                    if (found == null) return null;
                    id = found.uuid;
                }
                return client.getApiServices().profileResolver().getProfileById(id).orElse(null);
            }, Util.getDownloadWorkerExecutor()).thenCompose((GameProfile profile) -> {
                if (profile == null) return CompletableFuture.completedFuture(null);
                return client.getSkinProvider().fetchSkinTextures(profile).thenApply(found -> found.map(Look::of).orElse(null));
            });
        }

        @Override
        public CompletableFuture<@Nullable Account> account(String name) {
            return CompletableFuture.supplyAsync(() -> find(name), Util.getDownloadWorkerExecutor());
        }

        private @Nullable Account find(String name) {
            if (!ACCOUNT.matcher(name).matches()) return null;
            return MinecraftClient.getInstance().getApiServices().profileRepository().findProfileByName(name).map(one -> new Account(one.id(), one.name())).orElse(null);
        }
    };

    /** What somebody looks like, or when it's worth another try. */
    private static final class Seen {
        @Nullable Look look;
        long again = Long.MAX_VALUE;
    }

    private static final long AGAIN = 5 * 60_000;
    /** How many at once are looked for, as there can be hundreds of players in a list and Mojang wouldn't answer all of that. */
    private static final int ASKS = 6;
    private int asks;
    Source source = GAME;
    /** Whether anything may be asked for, which it may not in airplane mode. */
    java.util.function.BooleanSupplier online = () -> true;
    private final Map<String, Seen> seen = new HashMap<>();

    // ---------------------------------------------------------------- pictures somebody has chosen

    /** How large they are, and what they're called. */
    static final int PHOTO = 384;
    private static final int LITTLE = 112, SHOWN = 80;
    static final Pattern FILE = Pattern.compile("[0-9a-f]{32}\\.png");
    java.nio.file.@Nullable Path folder;
    /** The ones that others have chosen for themselves. */
    @Nullable Profiles theirs;
    /** What the ones of groups start with, and where they are, see {@link GroupPhotos}. */
    static final String GROUP = "group-";
    java.nio.file.@Nullable Path groups;
    /** What's on the graphics chip, the longest unused first. Null while it's being read. */
    private final Map<String, Photos.@Nullable Shown> photos = new java.util.LinkedHashMap<>(16, 0.75F, true);
    private final Map<String, Integer> strong = new HashMap<>();
    private int number;

    /** Keeps one, and says what it's called. */
    String keep(NativeImage image) {
        String name = com.studiobing.ophone.far.Letter.newId() + ".png";
        NativeImage copy = new NativeImage(image.getWidth(), image.getHeight(), false);
        copy.copyFrom(image);
        put(name, image);
        java.nio.file.Path to = folder.resolve(name);
        CompletableFuture.runAsync(() -> {
            try (copy) {
                java.nio.file.Files.createDirectories(to.getParent());
                copy.writeTo(to);
            } catch (java.io.IOException e) {
                OPhone.LOG.warn("oPhone couldn't save a picture of a contact", e);
            }
        });
        return name;
    }

    void forget(String name) {
        drop(name);
        java.nio.file.Path file = folder.resolve(name);
        CompletableFuture.runAsync(() -> {
            try {
                java.nio.file.Files.deleteIfExists(file);
            } catch (java.io.IOException e) {
                OPhone.LOG.warn("oPhone couldn't delete a picture of a contact", e);
            }
        });
    }

    /** It may still be there, but nobody will look at it again. */
    void drop(String name) {
        strong.remove(name);
        for (String key : new String[]{name, name + LITTLE}) {
            Photos.Shown one = photos.remove(key);
            if (one != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(one.id());
        }
    }

    /** Large, and a little one for lists, which would flicker otherwise. */
    private void put(String name, NativeImage image) {
        int color = strongest(image);
        if (color != 0) strong.put(name, color);
        NativeImage little = new NativeImage(LITTLE, LITTLE, false);
        image.resizeSubRectTo(0, 0, image.getWidth(), image.getHeight(), little);
        show(name, image);
        show(name + LITTLE, little);
    }

    private void show(String key, NativeImage image) {
        var id = OPhone.id("contact/" + number++);
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "oPhone contact", image));
        photos.put(key, new Photos.Shown(id, image.getWidth(), image.getHeight()));
        while (photos.size() > SHOWN) {
            var oldest = photos.entrySet().iterator().next();
            if (oldest.getValue() != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(oldest.getValue().id());
            photos.remove(oldest.getKey());
        }
    }

    private void read(String name) {
        if (photos.containsKey(name) && photos.get(name) == null) return;
        // One of the two can be gone on its own.
        drop(name);
        photos.put(name, null);
        java.nio.file.Path file = groups != null && name.startsWith(GROUP) ? groups.resolve(name) : theirs != null && !FILE.matcher(name).matches() ? theirs.file(name) : folder.resolve(name);
        CompletableFuture.runAsync(() -> {
            try {
                NativeImage image = Prints.image(Prints.read(java.nio.file.Files.readAllBytes(file), PHOTO));
                MinecraftClient.getInstance().execute(() -> {
                    if (photos.containsKey(name)) put(name, image);
                    else image.close();
                });
            } catch (java.io.IOException | RuntimeException e) {
                OPhone.LOG.info("oPhone has no picture of a contact anymore");
            }
        });
    }

    /** In a circle. False while there's nothing to see of it. */
    boolean photo(Canvas c, String name, float x, float y, float size) {
        Photos.Shown one = photos.get(size * c.paint.scale() < LITTLE * 1.3F ? name + LITTLE : name);
        if (one == null) {
            read(name);
            return false;
        }
        c.image(PhotosPage.view(one), FilterMode.LINEAR, x, y, size, size, size / 2, 0, 0, 1, 1);
        return true;
    }

    // ---------------------------------------------------------------- their skins

    /** Null while it isn't known. */
    @Nullable Look look(@Nullable UUID uuid, String name) {
        PlayerListEntry here = uuid == null ? null : listed(uuid);
        if (here == null) here = Chats.player(name);
        if (here != null) return Look.of(here.getSkinTextures());
        String key = uuid == null ? name.toLowerCase(Locale.ROOT) : uuid.toString();
        Seen one = seen.get(key);
        long now = Util.getMeasuringTimeMs();
        if (one != null && now < one.again) return one.look;
        if (!online.getAsBoolean() || asks >= ASKS) return one == null ? null : one.look;
        asks++;
        Seen next = one == null ? new Seen() : one;
        next.again = Long.MAX_VALUE;
        seen.put(key, next);
        source.look(uuid, name).whenComplete((look, trouble) -> MinecraftClient.getInstance().execute(() -> {
            asks--;
            if (look != null) next.look = look;
            else next.again = Util.getMeasuringTimeMs() + AGAIN;
        }));
        return next.look;
    }

    private static @Nullable PlayerListEntry listed(UUID uuid) {
        var server = MinecraftClient.getInstance().getNetworkHandler();
        return server == null ? null : server.getPlayerListEntry(uuid);
    }

    /** One letter, or two for a name made of several words. */
    static String letters(String title) {
        String[] words = title.strip().replaceAll("[^\\p{L}\\p{N}]+", " ").strip().split(" ");
        if (words.length == 0 || words[0].isEmpty()) return "";
        String first = words[0].substring(0, words[0].offsetByCodePoints(0, 1)), last = words[words.length - 1];
        return (words.length == 1 ? first : first + last.substring(0, last.offsetByCodePoints(0, 1))).toUpperCase(Locale.getDefault());
    }

    private final Map<String, Contacts.Contact> strangers = new HashMap<>();

    /** Somebody who isn't in the address book, only to draw them. */
    Contacts.Contact stranger(String name) {
        if (strangers.size() > 500) strangers.clear();
        return strangers.computeIfAbsent(name, key -> new Contacts.Contact(null, key));
    }

    private static void initials(Canvas c, String title, float x, float y, float size) {
        String letters = letters(title);
        if (letters.isEmpty()) {
            c.face((Identifier) null, x, y, size);
            return;
        }
        c.fade(x, y, size, size, size / 2, 0xFFA5ABB9, 0xFF858994);
        float high = Math.min(size * (letters.length() == 1 ? 0.066F : 0.054F), size * 0.7F / c.boldWidth(letters));
        c.boldCentered(letters, x + size / 2, y + size / 2 - 3.6F * high, high, Canvas.WHITE);
    }

    /** To choose from for what's behind somebody on their profile. */
    static final int[] COLORS = {0xFF6E9BD1, 0xFF5FA8A0, 0xFF7FB06A, 0xFFD9B24C, 0xFFD98A4A, 0xFFD3605C, 0xFFC97399, 0xFF9A6FCB, 0xFF6F66D6, 0xFF7488B5, 0xFF8A8A92};
    /** Without a choice or a skin, the name decides. */
    private static final int[] NAMED = {0xFF6E9BD1, 0xFF5FA8A0, 0xFF7FB06A, 0xFFD39B52, 0xFFD6806A, 0xFFC97399, 0xFF9A7FCB, 0xFF7488B5};
    private final Map<Identifier, Integer> skins = new HashMap<>();

    /** What's behind somebody on their profile. */
    int color(Contacts.Contact who) {
        return who.color != 0 ? 0xFF000000 | who.color : usual(who);
    }

    /** The one they have until somebody chooses another one: what stands out the most about their skin. */
    int usual(Contacts.Contact who) {
        return usual(who, photo(who));
    }

    int usual(Contacts.Contact who, @Nullable String photo) {
        if (photo != null && strong.containsKey(photo)) return strong.get(photo);
        Look look = look(who.uuid, who.name);
        Integer skin = look == null ? null : skins.get(look.skin);
        if (skin == null && look != null) {
            var texture = MinecraftClient.getInstance().getTextureManager().getTexture(look.skin);
            NativeImage image = texture instanceof NativeImageBackedTexture own ? own.getImage() : null;
            // Without one it's still on its way, or one of the game's own.
            if (image != null && image.getWidth() == 64 && image.getHeight() == 64) skins.put(look.skin, skin = strongest(image));
        }
        return skin != null && skin != 0 ? skin : NAMED[Math.floorMod(who.name.toLowerCase(Locale.ROOT).hashCode() * 31 >> 3, NAMED.length)];
    }

    /** The strongest color of a skin or of a cover, as soft as all the others, or 0 if it's only gray. */
    static int strongest(NativeImage skin) {
        float[] much = new float[24], reds = new float[24], greens = new float[24], blues = new float[24], all = new float[3];
        // The top of a skin is mostly hair, and a larger picture doesn't need every dot.
        int step = Math.max(1, skin.getWidth() / 64);
        for (int y = step == 1 ? 8 : 0; y < skin.getHeight(); y += step) {
            for (int x = 0; x < skin.getWidth(); x += step) {
                int color = skin.getColorArgb(x, y), red = color >> 16 & 255, green = color >> 8 & 255, blue = color & 255;
                if (color >>> 24 < 128) continue;
                java.awt.Color.RGBtoHSB(red, green, blue, all);
                float strong = all[1] * all[1] * all[2];
                if (all[1] < 0.2F || all[2] < 0.15F) continue;
                int hue = Math.min(23, (int) (all[0] * 24));
                much[hue] += strong;
                reds[hue] += red * strong;
                greens[hue] += green * strong;
                blues[hue] += blue * strong;
            }
        }
        int best = 0;
        for (int i = 1; i < 24; i++) if (much[i] > much[best]) best = i;
        // A few colored dots aren't a color.
        if (much[best] < 12) return 0;
        java.awt.Color.RGBtoHSB(Math.round(reds[best] / much[best]), Math.round(greens[best] / much[best]), Math.round(blues[best] / much[best]), all);
        return 0xFF000000 | java.awt.Color.HSBtoRGB(all[0], Math.clamp(all[1], 0.35F, 0.56F), Math.clamp(all[2], 0.7F, 0.85F));
    }

    /** Where the parts of a skin are, and where they go on a picture of somebody: both arms, the body, and the head, each with what's on top of it. */
    private static final int[][] PARTS = {
        // from x and y in the skin, how wide and high, and from the middle and from the top of the head
        {44, 20, 4, 12, -8, 8}, {44, 36, 4, 12, -8, 8}, {36, 52, 4, 12, 4, 8}, {52, 52, 4, 12, 4, 8}, {20, 20, 8, 12, -4, 8}, {20, 36, 8, 12, -4, 8}
    };

    /** The picture of them: the one that was chosen for them on this phone, or the one they have chosen themselves, or null for their skin. */
    private @Nullable String photo(Contacts.Contact who) {
        return who.photo != null || theirs == null ? who.photo : theirs.of(who);
    }

    /** Head and shoulders in front of their color, like a photo of somebody. It's the same one everywhere, however small. */
    void portrait(Canvas c, Contacts.Contact who, float x, float y, float size) {
        String photo = photo(who);
        if (photo == null || !photo(c, photo, x, y, size)) portrait(c, who, x, y, size, color(who));
    }

    void portrait(Canvas c, Contacts.Contact who, float x, float y, float size, int color) {
        Look look = look(who.uuid, who.name);
        if (look == null) {
            initials(c, who.title(), x, y, size);
            return;
        }
        c.fade(x, y, size, size, size / 2, Canvas.mix(color, Canvas.WHITE, 0.62F), Canvas.mix(color, Canvas.WHITE, 0.22F));
        var skin = MinecraftClient.getInstance().getTextureManager().getTexture(look.skin).getGlTextureView();
        GpuSampler sampler = RenderSystem.getSamplerCache().get(FilterMode.NEAREST);
        float pixel = size / 12.6F, middle = x + size / 2, top = y + 2.5F * pixel;
        for (int[] part : PARTS) {
            boolean arm = part[2] == 4;
            // The right one of the player is on the left and ends at the body, however wide it is.
            int wide = arm && look.slim ? 3 : part[2], left = arm && look.slim && part[4] < 0 ? part[4] + 1 : part[4];
            float fromX = middle + left * pixel, fromY = top + part[5] * pixel, toX = fromX + wide * pixel;
            // The arms are a little farther back, and go on behind the body so nothing shines through in between.
            if (arm && left < 0) toX += 0.4F * pixel;
            else if (arm) fromX -= 0.4F * pixel;
            c.tile(skin, sampler, arm ? 0xFFDEDEE4 : Canvas.WHITE, x, y, size, size, size / 2, fromX, fromY, toX, fromY + part[3] * pixel,
                part[0] / 64F, part[1] / 64F, (part[0] + wide) / 64F, (part[1] + part[3]) / 64F);
        }
        c.part(x, y, size, size, size / 2, middle - 4 * pixel, top + 8 * pixel, middle + 4 * pixel, top + 8.7F * pixel, 0x38000000);
        for (int hat = 0; hat < 2; hat++) {
            // What's on top stands off a little.
            float half = hat == 0 ? 4 * pixel : 4.25F * pixel, line = top + 4 * pixel, u = hat == 0 ? 8 : 40;
            c.tile(skin, sampler, Canvas.WHITE, x, y, size, size, size / 2, middle - half, line - half, middle + half, line + half, u / 64F, 8 / 64F, (u + 8) / 64F, 16 / 64F);
        }
    }
}
