package com.studiobing.ophone;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.WeightedSoundSet;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.registry.Registries;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.floatprovider.ConstantFloatProvider;
import net.minecraft.util.math.random.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What that sound was. The sounds are made up and only told to the phone, so there's nothing to hear. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class ShazamTest {
    /** One that the game would play. */
    static final class Made extends AbstractSoundInstance {
        Made(String id, SoundCategory kind, String file, double x, double y, double z, boolean everywhere) {
            super(Identifier.of(id), kind, Random.create(1));
            sound = new Sound(Identifier.of(file), ConstantFloatProvider.create(1), ConstantFloatProvider.create(1), 1, Sound.RegistrationType.FILE, false, false, 16);
            this.x = x;
            this.y = y;
            this.z = z;
            relative = everywhere;
        }
    }

    /** The game's own list of sounds, with the key of the subtitle of each. */
    static Map<String, String> events() throws Exception {
        Map<String, String> all = new TreeMap<>();
        try (var in = new InputStreamReader(MusicTest.asset("minecraft/sounds.json"), StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
            for (String id : json.keySet()) all.put(id, json.getAsJsonObject(id).has("subtitle") ? json.getAsJsonObject(id).get("subtitle").getAsString() : null);
        }
        return all;
    }

    private static Map<String, String> subtitles;

    /** Somebody on a stage only looks, but whoever makes a mob asks the server what there is. */
    static void whole(Stage stage) throws Exception {
        TestWorld.putAny(ClientWorld.class, stage.world, "networkHandler", stage.server);
        TestWorld.putAny(ClientPlayNetworkHandler.class, stage.server, "enabledFeatures", FeatureFlags.VANILLA_FEATURES);
    }

    static void play(Phone phone, String id, SoundCategory kind, double x, double y, double z) throws Exception {
        if (subtitles == null) subtitles = events();
        assertTrue(subtitles.containsKey(id), id + " isn't a sound");
        phone.shazam.onSoundPlayed(new Made(id, kind, id.replace('.', '/'), x, y, z, false), new WeightedSoundSet(Identifier.of(id), subtitles.get(id)), 16);
    }

    static void sing(Phone phone, String id, SoundCategory kind, String file, double x, double y, double z) {
        phone.shazam.onSoundPlayed(new Made(id, kind, file, x, y, z, kind == SoundCategory.MUSIC), new WeightedSoundSet(Identifier.of(id), null), Float.POSITIVE_INFINITY);
    }

    private static Noise noise(String id) throws Exception {
        if (subtitles == null) subtitles = events();
        String says = subtitles.get(id);
        return Noise.of("minecraft:" + id, says == null ? null : net.minecraft.client.resource.language.I18n.translate(says), Noise.Near.NOTHING);
    }

    @Test
    void words() throws Exception {
        Shots shots = new Shots("words");
        whole(shots.stage);
        List<String> lines = new ArrayList<>();
        for (String id : events().keySet()) {
            if (id.startsWith("music")) continue;
            Noise one = noise(id);
            assertFalse(one.name().isBlank(), id + " has no name");
            assertFalse(one.name().contains("ophone.") || one.doing().contains("ophone.") || one.name().contains("minecraft."), id + ": " + one);
            lines.add(id + "\t" + one.name() + "\t" + one.doing() + "\t" + one.danger() + "\t" + one.weight() + "\t" + (one.mob() != null ? "mob " + one.mob() : one.item() != null ? "item " + one.item() : "-"));
        }
        Files.write(Path.of(System.getProperty("pictures"), "words.txt"), lines);
        String[][] right = {
            {"entity.creeper.primed", "Creeper", "About to explode", "DANGEROUS"}, {"entity.enderman.scream", "Enderman", "Angry", "DANGEROUS"}, {"entity.bat.ambient", "Bat", "Squeaking", "HARMLESS"},
            {"block.lava.pop", "Lava", "Popping", "DANGEROUS"}, {"block.chest.open", "Chest", "Opened by somebody", "HARMLESS"}, {"entity.ravager.roar", "Ravager", "Roaring", "DANGEROUS"},
            {"ambient.cave", "Cave Ambience", "Only mood, nothing there", "HARMLESS"}, {"entity.zombie.ambient", "Zombie", "Groaning", "DANGEROUS"}, {"entity.cow.ambient", "Cow", "Mooing", "HARMLESS"},
            {"entity.parrot.imitate.creeper", "Parrot", "Creeper imitation", "HARMLESS"}, {"entity.player.hurt", "A Player", "Getting hurt", "CAREFUL"}, {"block.stone.step", "Footsteps", "On Stone", "HARMLESS"},
        };
        for (String[] one : right) {
            Noise is = noise(one[0]);
            assertEquals(List.of(one[1], one[2], one[3]), List.of(is.name(), is.doing(), is.danger().name()), one[0]);
        }
        assertEquals("lying around", Noise.going("lies around"));
        assertEquals("flapping", Noise.going("flaps"));
        assertEquals("hissing", Noise.going("hisses"));
        shots.close();
    }

    /** All of them, to see whether each can be made out. */
    @Test
    void creatures() throws Exception {
        Shots shots = new Shots("creatures");
        whole(shots.stage);
        List<String> all = Registries.ENTITY_TYPE.getIds().stream().map(Identifier::getPath).filter(Noise::lives).sorted().toList();
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        int each = 6 * 11;
        for (int part = 0; part * each < all.size() * 2; part++) {
            int from = part * each;
            BufferedImage picture = Studio.draw(Finger.WIDTH / Finger.SCALE, Finger.HEIGHT / Finger.SCALE, Finger.SCALE, 0xFF7FA6C9, context -> {
                Paint paint = new Paint(context, pose);
                Canvas c = new Canvas(paint, null);
                c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0xFF333333);
                for (int i = 0; i < each && from + i < all.size() * 2; i++) {
                    int at = from + i;
                    float x = Canvas.X + 1.5F + i % 6 * 11.6F, y = 6 + i / 6 * 13.4F;
                    c.rect(x, y, 10.4F, 10.4F, at % 2 == 0 ? 0xFFFFFFFF : 0xFF0B7BFF);
                    Creatures.draw(c, all.get(at / 2), x, y, 10.4F, at % 2 == 1);
                    if (at % 2 == 0) c.text(c.fit(all.get(at / 2), 0.34F, 21), x, y + 10.6F, 0.32F, 0xFFFFFFFF);
                }
                paint.finish();
            });
            Studio.save(picture, new File(System.getProperty("pictures"), "creatures" + part + ".png"));
        }
        shots.close();
    }

    @Test
    void hears() throws Exception {
        Shots shots = new Shots("shazam");
        whole(shots.stage);
        Phone phone = shots.phone;
        Shazam shazam = phone.shazam;
        MinecraftClient client = MinecraftClient.getInstance();
        long[] now = {1_000_000};
        shazam.clock = () -> now[0];
        boolean[] plays = {true};
        shazam.plays = sound -> plays[0];
        double x = client.player.getX(), y = client.player.getY(), z = client.player.getZ();
        // Looks south, so west is on the right.
        shots.stage.move(x, y, z, 0);

        // What was heard a moment ago is the answer, and what matters more comes first.
        play(phone, "block.lava.pop", SoundCategory.BLOCKS, x, y, z + 6);
        play(phone, "entity.creeper.primed", SoundCategory.HOSTILE, x - 8, y, z);
        play(phone, "entity.cow.ambient", SoundCategory.NEUTRAL, x, y, z - 3);
        now[0] += 700;
        shazam.listen(false);
        shazam.tick(client);
        assertEquals(Shazam.State.LISTENS, shazam.state(), "it listens for a moment first");
        now[0] += Shazam.LEAST;
        shazam.tick(client);
        Shazam.Found found = shazam.result();
        assertNotNull(found);
        assertEquals("Creeper, About to explode", found.name + ", " + found.doing);
        assertEquals(Noise.Danger.DANGEROUS, found.danger);
        assertEquals("8 blocks to the right", Shazam.where(found));
        assertEquals("About to explode, 8 blocks to the right", Shazam.line(found));
        assertEquals(12, found.day);
        shots.stage.move(x, y, z, 90);
        assertEquals("8 blocks ahead", Shazam.where(found), "the arrow turns with the player");
        shots.stage.move(x, y, z, 0);
        assertEquals(1, shazam.all().size());

        // Nothing was heard for a while, so it waits, and the next sound is the answer.
        now[0] += 20_000;
        shazam.listen(false);
        now[0] += 5000;
        shazam.tick(client);
        assertEquals(Shazam.State.LISTENS, shazam.state());
        play(phone, "entity.bat.ambient", SoundCategory.AMBIENT, x, y + 9, z);
        shazam.tick(client);
        assertEquals("Bat", shazam.result().name);
        assertEquals("9 blocks above", Shazam.where(shazam.result()));
        now[0] += 20_000;
        shazam.listen(false);
        now[0] += Shazam.WAITS + 100;
        shazam.tick(client);
        assertTrue(shazam.missed() && shazam.result() == null && shazam.state() == Shazam.State.RESTS);
        now[0] += Shazam.REMEMBERS;
        shazam.tick(client);

        // A kind of sound that's turned off can't have been heard, nor what's too far away, nor a click in a menu.
        client.options.getSoundVolumeOption(SoundCategory.HOSTILE).setValue(0.0);
        play(phone, "entity.zombie.ambient", SoundCategory.HOSTILE, x, y, z + 4);
        client.options.getSoundVolumeOption(SoundCategory.HOSTILE).setValue(1.0);
        play(phone, "entity.zombie.ambient", SoundCategory.HOSTILE, x, y, z + 40);
        play(phone, "ui.button.click", SoundCategory.UI, x, y, z);
        assertEquals("No sound in the last minute.", siri(phone, "what was that sound"));

        // The player's own steps aren't worth an answer.
        play(phone, "block.grass.step", SoundCategory.PLAYERS, x, y, z);
        assertEquals("No sound in the last minute.", siri(phone, "what was that noise?"));

        // Somebody behind the player stays unknown, and somebody who's invisible even more.
        var kai = shots.stage.visit("Kai", x, z - 5, 0);
        kai.setPos(x, y, z - 5);
        play(phone, "block.grass.step", SoundCategory.PLAYERS, x, y, z - 5);
        String said = siri(phone, "what was that sound");
        assertTrue(said.startsWith("A Player, walking on ") && said.endsWith("5 blocks behind."), said);
        assertFalse(said.contains("Kai"));
        // In front of the player their name is on the screen anyway.
        kai.setPos(x, y, z + 3);
        now[0] += 61_000;
        shazam.tick(client);
        play(phone, "entity.player.hurt", SoundCategory.PLAYERS, x, y, z + 3);
        said = siri(phone, "what was that noise");
        assertTrue(said.startsWith("Kai, getting hurt."), said);
        kai.setInvisible(true);
        now[0] += 61_000;
        shazam.tick(client);
        play(phone, "entity.player.hurt", SoundCategory.PLAYERS, x, y, z + 3);
        said = siri(phone, "what's that sound?");
        assertTrue(said.startsWith("A Player, getting hurt."), said);
        shots.stage.world.everybody().remove(kai);

        // Steps of something that isn't a player.
        Entity cow = Registries.ENTITY_TYPE.get(Identifier.of("cow")).create(shots.stage.world, SpawnReason.LOAD);
        cow.setPos(x - 4, y, z);
        shots.stage.world.everybody().add(cow);
        now[0] += 61_000;
        shazam.tick(client);
        play(phone, "block.grass.step", SoundCategory.NEUTRAL, x - 4, y, z);
        assertTrue(siri(phone, "what did I just hear").startsWith("Cow, walking on "));
        shots.stage.world.everybody().remove(cow);

        // Songs of the game, and a disc somewhere.
        assertNull(shazam.sung());
        sing(phone, "music.game", SoundCategory.MUSIC, "music/game/sweden", 0, 0, 0);
        assertEquals("Sweden by C418.", siri(phone, "What song is this?"));
        now[0] += 5000;
        plays[0] = false;
        assertNull(shazam.sung(), "it's over");
        plays[0] = true;
        sing(phone, "music_disc.pigstep", SoundCategory.RECORDS, "records/pigstep", x + 3, y, z);
        now[0] += 5000;
        shazam.listen(false);
        now[0] += Shazam.BORING + 1;
        shazam.tick(client);
        found = shazam.result();
        assertEquals("Pigstep by Lena Raine", found.name + " by " + found.artist);
        assertEquals("3 blocks to the left", Shazam.where(found));
        assertNotNull(shazam.own(found.song));
        // A note block isn't a song.
        now[0] += 61_000;
        shazam.tick(client);
        plays[0] = false;
        play(phone, "block.note_block.harp", SoundCategory.RECORDS, x + 3, y, z);
        said = siri(phone, "what was that sound");
        assertTrue(said.startsWith("Note Block"), said);

        // It writes everything down by itself, but nothing over and over.
        int before = shazam.all().size();
        shazam.auto(true);
        for (int i = 0; i < 5; i++) {
            now[0] += 1000;
            play(phone, "entity.pig.ambient", SoundCategory.NEUTRAL, x, y, z + 2 + i);
            if (i == 3) play(phone, "entity.witch.ambient", SoundCategory.HOSTILE, x, y, z + 7);
            shazam.tick(client);
        }
        assertEquals(before + 2, shazam.all().size());
        assertEquals("Witch", shazam.all().getFirst().name);
        assertEquals(Shazam.State.AUTO, shazam.state());
        shazam.auto(false);
        // It's still there after a restart, and gone when it's deleted.
        shazam.delete(shazam.all().getFirst());
        Shazam again = new Shazam(phone, shots.settings.folder().resolve("shazam.json"));
        again.enter(shots.folder.resolve("world"));
        assertEquals(before + 1, again.all().size());
        assertEquals("Pig", again.all().getFirst().name);
        again.enter(shots.folder.resolve("another"));
        assertEquals(0, again.all().size(), "every world has its own");

        // Asked from the controls, the answer comes as a notification.
        assertFalse(Control.RECOGNIZE.on(phone));
        Control.RECOGNIZE.press(phone);
        assertTrue(Control.RECOGNIZE.on(phone));
        play(phone, "entity.ravager.roar", SoundCategory.HOSTILE, x, y, z + 9);
        now[0] += Shazam.LEAST;
        shazam.tick(client);
        var news = phone.notices.all().stream().filter(one -> one.app() == App.SHAZAM).toList();
        assertEquals("Ravager, Roaring, 9 blocks ahead", news.getFirst().title() + ", " + news.getFirst().text());
        shots.close();
    }

    @Test
    void looks() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            Shots shots = new Shots(dark ? "shazam-dark" : "shazam-light");
            whole(shots.stage);
            Phone phone = shots.phone;
            Shazam shazam = phone.shazam;
            MinecraftClient client = MinecraftClient.getInstance();
            long[] now = {1_000_000};
            shazam.clock = () -> now[0];
            shazam.plays = sound -> true;
            phone.look().automatic = false;
            phone.look().dark = dark;
            double x = client.player.getX(), y = client.player.getY(), z = client.player.getZ();
            shots.stage.move(x, y, z, 0);
            phone.open(App.SHAZAM);
            shots.finger.pause(500);
            shots.take("the first time");
            if (!dark) shots.large("home");
            shots.finger.click(Canvas.MIDDLE, 63);
            shots.finger.pause(700);
            assertEquals(Shazam.State.LISTENS, shazam.state());
            shots.take("listens");
            if (dark) shots.large("listens");
            String[][] all = {{"entity.creeper.primed", "HOSTILE"}, {"entity.bat.ambient", "AMBIENT"}, {"block.lava.pop", "BLOCKS"}, {"ambient.cave", "AMBIENT"}, {"entity.player.hurt", "PLAYERS"}, {"block.chest.open", "BLOCKS"}, {"entity.enderman.scream", "HOSTILE"}};
            for (int i = 0; i < all.length; i++) {
                shazam.listen(false);
                play(phone, all[i][0], SoundCategory.valueOf(all[i][1]), x - 7 + i, y, z + 5 + i);
                now[0] += Shazam.LEAST + 1;
                shazam.tick(client);
                shots.finger.pause(i < 3 ? 600 : 60);
                if (i < 3) shots.take(shazam.all().getFirst().name);
                if (i == 0) shots.large("card");
                now[0] += 61_000;
                shazam.tick(client);
            }
            sing(phone, "music_disc.pigstep", SoundCategory.RECORDS, "records/pigstep", x + 3, y, z);
            shazam.listen(false);
            now[0] += Shazam.BORING + 1;
            shazam.tick(client);
            shots.finger.pause(600);
            shots.take("a song");
            shots.finger.click(Canvas.X + 9.5F, Canvas.TOP + 3 + 8.5F);
            shots.finger.pause(500);
            shots.take("with a list");
            shots.finger.drag(Canvas.MIDDLE, 120, Canvas.MIDDLE, 40, 0);
            shots.finger.pause(500);
            shots.take("all of it");
            if (dark) shots.large("list");
            shots.finger.pull(Canvas.RIGHT - 10, 70, Canvas.X + 20, 70);
            shots.take("to the side");
            shots.finger.release(Canvas.X + 20, 70);
            shots.finger.drag(Canvas.MIDDLE, 14, Canvas.MIDDLE, 120, 0);
            shazam.auto(true);
            shots.finger.pause(500);
            shots.take("by itself");
            shots.finger.line();
            shots.finger.pause(700);
            shots.take("the island");
            phone.island.show();
            shots.finger.pause(500);
            shots.take("opened");
            shots.close();
        }
    }

    private static String siri(Phone phone, String question) {
        return new Orders(phone).answer(question).text();
    }
}
