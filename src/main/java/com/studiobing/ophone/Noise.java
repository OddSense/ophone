package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.entity.attribute.DefaultAttributeRegistry;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a sound of the game is: who or what made it, and what that was doing. The game has words for most of its sounds, which it shows as subtitles, and
 * "Zombie groans" already says both. The important ones have better words of the phone's own, and those come first.
 *
 * @param doing  what was going on, or nothing if the name says it all
 * @param mob    whose picture belongs to it, by the game's own name
 * @param item   the same for a block or an item
 * @param weight how much somebody wants to know what it was. Nobody asks about their own steps, so those have none
 */
record Noise(String name, String doing, @Nullable String mob, @Nullable String item, Danger danger, float weight) {
    enum Danger {
        HARMLESS(0xFF34C759), CAREFUL(0xFFFF9F0A), DANGEROUS(0xFFFF3B30);

        final int color;

        Danger(int color) {
            this.color = color;
        }

        String title() {
            return Canvas.say("shazam." + name().toLowerCase(Locale.ROOT));
        }
    }

    /**
     * What's known about the place a sound came from.
     *
     * @param block  what's there, or what somebody walks on, or null
     * @param who    the kind of mob that's there
     * @param player what a player there is called, who can really be seen
     * @param mine   whether it was this player
     */
    record Near(@Nullable String block, @Nullable String who, @Nullable String player, boolean mine) {
        static final Near NOTHING = new Near(null, null, null, false);
    }

    /** Parts of names of sounds that aren't what the game calls the mob. */
    private static final Map<String, String> MOBS = Map.of("puffer_fish", "pufferfish", "baby_nautilus", "nautilus", "copper_golem_oxidized", "copper_golem", "copper_golem_weathered", "copper_golem",
        "copper_golem_become_statue", "copper_golem", "ghastling", "happy_ghast", "evoker_fangs", "evoker", "shulker_bullet", "shulker", "dragon_fireball", "ender_dragon");
    /** The item that shows best what a block's sounds are about, where that isn't called the same. */
    private static final Map<String, String> ITEMS = Map.ofEntries(Map.entry("blastfurnace", "blast_furnace"), Map.entry("enchantment_table", "enchanting_table"), Map.entry("portal", "obsidian"),
        Map.entry("deadbush", "dead_bush"), Map.entry("chain", "iron_chain"), Map.entry("resin", "resin_clump"), Map.entry("bamboo_sapling", "bamboo"), Map.entry("metal_pressure_plate", "heavy_weighted_pressure_plate"), Map.entry("grass", "grass_block"), Map.entry("snow", "snow_block"), Map.entry("moss", "moss_block"), Map.entry("copper_chest_oxidized", "oxidized_copper_chest"),
        Map.entry("copper_chest_weathered", "weathered_copper_chest"), Map.entry("growing_plant", "vine"), Map.entry("wet_grass", "seagrass"), Map.entry("copper", "copper_block"),
        Map.entry("iron", "iron_block"), Map.entry("crop", "wheat"), Map.entry("bubble_column", "soul_sand"), Map.entry("wood", "oak_planks"), Map.entry("metal", "iron_block"),
        Map.entry("wooden_door", "oak_door"), Map.entry("wooden_trapdoor", "oak_trapdoor"), Map.entry("wooden_button", "oak_button"), Map.entry("wooden_pressure_plate", "oak_pressure_plate"),
        Map.entry("fence_gate", "oak_fence_gate"), Map.entry("wool", "white_wool"), Map.entry("shelf", "oak_shelf"), Map.entry("sign", "oak_sign"), Map.entry("hanging_sign", "oak_hanging_sign"),
        Map.entry("roots", "crimson_roots"), Map.entry("stem", "crimson_stem"), Map.entry("fire", "flint_and_steel"), Map.entry("lava", "lava_bucket"), Map.entry("water", "water_bucket"),
        Map.entry("tripwire", "tripwire_hook"), Map.entry("end_portal", "end_portal_frame"), Map.entry("cave_vines", "glow_berries"), Map.entry("nylium", "crimson_nylium"),
        Map.entry("sweet_berry_bush", "sweet_berries"), Map.entry("nether_wood", "crimson_planks"), Map.entry("bamboo_wood", "bamboo_planks"), Map.entry("cherry_wood", "cherry_planks"),
        Map.entry("pumpkin", "carved_pumpkin"), Map.entry("dry_grass", "short_dry_grass"), Map.entry("nether_ore", "nether_quartz_ore"), Map.entry("powder_snow", "powder_snow_bucket"),
        Map.entry("nether_wood_door", "crimson_door"), Map.entry("nether_wood_trapdoor", "crimson_trapdoor"), Map.entry("bamboo_wood_door", "bamboo_door"), Map.entry("cherry_wood_door", "cherry_door"),
        Map.entry("bamboo_wood_trapdoor", "bamboo_trapdoor"), Map.entry("cherry_wood_trapdoor", "cherry_trapdoor"), Map.entry("eyeblossom", "open_eyeblossom"), Map.entry("fungus", "crimson_fungus"),
        Map.entry("coral_block", "tube_coral_block"), Map.entry("froglight", "ochre_froglight"), Map.entry("wart_block", "nether_wart_block"));
    private static final Set<String> BURNS = Set.of("lava", "fire", "sculk_shrieker"), CAREFUL = Set.of("campfire", "sweet_berry_bush", "trial_spawner", "sculk_sensor", "respawn_anchor");
    /** Those that leave everybody alone don't anymore once they sound like that. */
    private static final Set<String> ANGRY = Set.of("scream", "stare", "angry", "growl", "loop_aggressive", "warning", "attack", "sting");
    /** These go on all the time, so there's nearly always something better. */
    private static final Set<String> COMMON = Set.of("ambient", "crackle", "fire_crackle", "smoke", "idle", "work", "drip", "loop"), HANDS = Set.of("break", "place", "hit");

    /**
     * @param id   what the game calls it, like "minecraft:entity.creeper.primed"
     * @param says the game's own subtitle, or null if there's none
     */
    static Noise of(String id, @Nullable String says, Near near) {
        String plain = id.substring(id.indexOf(':') + 1), own = own(plain);
        String[] parts = plain.split("\\.");
        String last = parts[parts.length - 1], second = parts.length > 1 ? parts[1] : parts[0];
        if (parts[0].equals("entity") && parts.length > 1) return entity(second, last, plain, says, own, near);
        if (parts[0].equals("block") && parts.length > 2) return block(second, last, plain, says, own, near);
        String title = title(plain);
        if (title != null) {
            boolean horn = plain.equals("event.raid.horn"), rain = plain.startsWith("weather.rain");
            return new Noise(title, own == null ? "" : own, null, rain ? "water_bucket" : horn ? "goat_horn" : null, horn ? Danger.DANGEROUS : Danger.HARMLESS,
                horn ? 12 : last.equals("loop") || rain ? 2 : parts[0].equals("ambient") ? 9 : 5);
        }
        // Something that somebody holds or wears.
        String item = parts[0].equals("item") ? thing(second, last) : null, called = parts.length > 2 ? title("item." + second) : null;
        String by = near.player != null ? near.player : "player".equals(near.who) ? player(near) : near.who != null ? word("entity", near.who) : null;
        String name = called != null ? called : item != null ? word("item", item) : says != null ? says : words(plain.substring(plain.indexOf('.') + 1).replace('.', ' '));
        String doing = own != null ? own : item != null ? doing(says, name, null) : "";
        return new Noise(name, by == null || near.mine ? doing : doing.isEmpty() ? by : doing + ", " + by, null, item, Danger.HARMLESS, near.mine ? 0 : 4);
    }

    /** The item that belongs to a sound of one, as the sound of a hoe isn't about a certain hoe. */
    private static @Nullable String thing(String what, String last) {
        String item = switch (what) {
            case "armor" -> {
                String of = last.substring(last.indexOf('_') + 1);
                yield of.equals("elytra") ? of : of.equals("turtle") ? "turtle_helmet" : of.equals("wolf") ? "wolf_armor" : of.equals("nautilus") ? "iron_nautilus_armor"
                    : (of.equals("chain") ? "chainmail" : of.equals("gold") ? "golden" : of.equals("generic") ? "leather" : of) + "_chestplate";
            }
            case "axe", "hoe", "shovel", "spear", "horse_armor" -> "iron_" + what;
            case "spear_wood" -> "wooden_spear";
            case "bottle" -> "glass_bottle";
            case "crop" -> "wheat_seeds";
            case "dye" -> "red_dye";
            case "firecharge" -> "fire_charge";
            case "flintandsteel" -> "flint_and_steel";
            case "llama_carpet" -> "white_carpet";
            case "lodestone_compass" -> "compass";
            case "nautilus_saddle_equip", "nautilus_saddle_underwater_equip" -> "saddle";
            case "totem" -> "totem_of_undying";
            default -> what;
        };
        return Registries.ITEM.containsId(Identifier.ofVanilla(item)) ? item : null;
    }

    // ---------------------------------------------------------------- mobs and players

    private static Noise entity(String who, String last, String plain, @Nullable String says, @Nullable String own, Near near) {
        String title = title(plain) != null ? title(plain) : title("entity." + who);
        if (last.equals("explode")) return new Noise(title == null ? says : title, "", null, "tnt", Danger.DANGEROUS, 11);
        if (who.equals("player") || who.equals("generic") || who.equals("hostile") || who.equals("fish")) {
            boolean player = who.equals("player") || near.mine || "player".equals(near.who);
            if (!player && near.who != null && lives(near.who)) return mob(near.who, null, doing(says, "", own), 5);
            return new Noise(player ? player(near) : Canvas.say("shazam.something"), doing(says, word("entity", "player"), own), null, null, player ? Danger.CAREFUL : Danger.HARMLESS, near.mine ? 0 : 8);
        }
        String mob = who.startsWith("wolf_") ? "wolf" : MOBS.getOrDefault(who, who);
        if (lives(mob)) {
            String name = title != null ? title : word("entity", mob);
            String what = plain.startsWith("entity.parrot.imitate.") ? Canvas.say("shazam.imitates", word("entity", plain.substring(22))) : doing(says, name, own);
            Noise one = mob(mob, title, what, last.equals("step") ? 5 : 8);
            return one.danger == Danger.CAREFUL && ANGRY.contains(last) ? new Noise(one.name, one.doing, mob, null, Danger.DANGEROUS, one.weight + 1) : one;
        }
        // Something that isn't alive, like an arrow.
        String item = Registries.ITEM.containsId(Identifier.ofVanilla(who)) ? who : switch (who) {
            case "experience_orb" -> "experience_bottle";
            case "fishing_bobber" -> "fishing_rod";
            case "boat" -> "oak_boat";
            case "ender_eye" -> "ender_eye";
            default -> null;
        };
        String name = title != null ? title : word("entity", who);
        boolean hot = who.equals("tnt") || plain.equals("entity.lightning_bolt.impact");
        float weight = near.mine ? 0 : who.equals("tnt") ? 12 : who.equals("lightning_bolt") ? 9 : who.equals("item") || who.equals("experience_orb") ? 1 : 4;
        return new Noise(name, doing(says, name, own), null, item, hot ? Danger.DANGEROUS : Danger.HARMLESS, weight);
    }

    private static Noise mob(String mob, @Nullable String title, String doing, float weight) {
        Danger danger = switch (Creatures.mood(mob)) {
            case FRIENDLY -> Danger.HARMLESS;
            case NEUTRAL -> Danger.CAREFUL;
            case HOSTILE -> Danger.DANGEROUS;
        };
        return new Noise(title != null ? title : word("entity", mob), doing, mob, null, danger, weight + danger.ordinal());
    }

    /** Without a name, unless they can be seen anyway. */
    private static String player(Near near) {
        return near.player != null ? near.player : Canvas.say("shazam.player");
    }

    /** Whether it's something with a face, other than a player. */
    static boolean lives(String mob) {
        Identifier id = Identifier.tryParse(mob);
        if (id == null || mob.isEmpty() || !Registries.ENTITY_TYPE.containsId(id) || Set.of("armor_stand", "player", "mannequin").contains(id.getPath())) return false;
        return DefaultAttributeRegistry.hasDefinitionFor(Registries.ENTITY_TYPE.get(id));
    }

    // ---------------------------------------------------------------- blocks

    private static Noise block(String what, String last, String plain, @Nullable String says, @Nullable String own, Near near) {
        boolean known = Registries.BLOCK.containsId(Identifier.ofVanilla(what)), steps = last.equals("step") || last.equals("fall");
        // Many blocks share the sounds of stone, so what's really there says more, as long as it isn't about one that has its own.
        String there = known && !steps && !HANDS.contains(last) ? null : near.block, title = title("block." + what), item = there == null ? ITEMS.getOrDefault(what, what) : Identifier.of(there).getPath();
        // The sounds of a few woods are named after what's special about them.
        item = item.replaceAll("^nether_wood_", "crimson_").replaceAll("^(bamboo|cherry)_wood_", "$1_");
        if (!Registries.ITEM.containsId(Identifier.ofVanilla(item))) item = Registries.ITEM.containsId(Identifier.ofVanilla(ITEMS.getOrDefault(item, item))) ? ITEMS.getOrDefault(item, item) : null;
        String name = there != null ? word("block", there) : title != null ? title : known ? word("block", what) : words(what.replaceAll("^(?:wooden|nether_wood|bamboo_wood|cherry_wood)_(?=[a-z])", ""));
        if (steps) {
            // Whoever walks there is what somebody wants to know, and not on what.
            String doing = Canvas.say(last.equals("step") ? "shazam.walks" : "shazam.lands", name);
            if (near.mine || "player".equals(near.who)) return new Noise(player(near), doing, null, null, Danger.CAREFUL, near.mine ? 0 : 8);
            if (near.who != null && lives(near.who)) return mob(near.who, null, doing, 5);
            return new Noise(Canvas.say("shazam.steps"), Canvas.say("shazam.on", name), null, item, Danger.HARMLESS, 4);
        }
        // Nothing opens by itself.
        String doing = plain.startsWith("block.note_block.imitate.") ? Canvas.say("shazam.imitates", word("entity", last)) : last.equals("open") && !what.equals("eyeblossom") ? Canvas.say(near.mine ? "shazam.opened" : "shazam.opened_by") : last.equals("close") && !what.equals("eyeblossom")
            ? Canvas.say(near.mine ? "shazam.closed" : "shazam.closed_by") : doing(says, name, own);
        Danger danger = BURNS.contains(what) && !last.equals("extinguish") ? Danger.DANGEROUS : CAREFUL.contains(what) ? Danger.CAREFUL : Danger.HARMLESS;
        return new Noise(name, doing, null, item, danger, near.mine ? 0 : COMMON.contains(last) ? 4 : HANDS.contains(last) ? 5 : 7);
    }

    // ---------------------------------------------------------------- words

    static String word(String kind, String id) {
        return Thing.word(kind, id.contains(":") ? id : "minecraft:" + id);
    }

    private static String words(String path) {
        return Facts.Fact.words(path);
    }

    /** The phone's own name for what made it. */
    private static @Nullable String title(String id) {
        String key = "ophone.noise.name." + id;
        return I18n.hasTranslation(key) ? I18n.translate(key) : null;
    }

    /** The phone's own words for what it was doing: for that sound, or for all that end the same way, like everything that happens to buttons. */
    private static @Nullable String own(String id) {
        String[] parts = id.replace("entity.hostile.", "entity.generic.").split("\\.");
        String last = parts[parts.length - 1], what = parts.length > 1 ? parts[1] : "", easy = last.replaceAll("^(hurt|death|step|jump|eat)_(?!reduced).*", "$1");
        for (String key : new String[]{String.join(".", parts), "any." + what.substring(what.lastIndexOf('_') + 1) + "." + last, "any." + parts[0] + "." + last, "any." + last, "any." + easy})
            if (I18n.hasTranslation("ophone.noise." + key)) return I18n.translate("ophone.noise." + key);
        return null;
    }

    /** "Zombie groans" without the zombie, as that's what the title says. */
    static String doing(@Nullable String says, String name, @Nullable String own) {
        if (own != null) return own;
        if (says == null) return "";
        String small = says.toLowerCase(Locale.ROOT), called = name.toLowerCase(Locale.ROOT), end = called.substring(called.lastIndexOf(' ') + 1), rest;
        if (small.equals(called)) return "";
        if (!called.isEmpty() && small.startsWith(called + " ")) rest = says.substring(called.length() + 1);
        else if (!called.isEmpty() && small.startsWith(end + " ")) rest = says.substring(end.length() + 1);
        else return says;
        if (MinecraftClient.getInstance().getLanguageManager().getLanguage().startsWith("en")) rest = going(rest);
        return Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
    }

    /** English only: "groans angrily" becomes "groaning angrily", which sounds better after a name. */
    static String going(String text) {
        if (text.startsWith("is ")) return text.substring(3);
        int space = text.indexOf(' ');
        String verb = space < 0 ? text : text.substring(0, space), rest = space < 0 ? "" : text.substring(space);
        if (!verb.endsWith("s") || verb.endsWith("'s") || verb.endsWith("ss") || verb.length() < 4) return text;
        if (verb.matches("[dlt]ies")) return verb.charAt(0) + "ying" + rest;
        String base = verb.matches(".*(?:sh|ch|ss|x|zz)es") ? verb.substring(0, verb.length() - 2) : verb.endsWith("ies") ? verb.substring(0, verb.length() - 3) + "y" : verb.substring(0, verb.length() - 1);
        if (base.endsWith("e") && !base.endsWith("ee")) base = base.substring(0, base.length() - 1);
            // One short sound with one letter at its end has two of that letter, like flapping.
        else if (base.matches("(?:[^aeiou]*|qu)[aeiou][bdgmnprt]")) base += base.charAt(base.length() - 1);
        return base + "ing" + rest;
    }
}
