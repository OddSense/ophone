package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.DefaultAttributeRegistry;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Understands a question about something the camera sees, and answers it with what the game knows. First it finds out what it's about, like "that player" or
 * "the obsidian", and then what somebody wants to know about it. It's all worked out from numbers that are really there, so it's never a guess.
 */
final class Insight {
    /** A line below the answer. @param color a dot in front of it, or 0 for none @param under something small below it */
    record Row(int color, String name, String value, @Nullable String under) {
        Row(String name, String value) {
            this(0, name, value, null);
        }
    }

    /**
     * @param about what it's about, to point at it in the picture
     * @param ranks whose tier has to be looked up first. There's no text yet then
     * @param mode  the kind of fight that was asked for
     */
    record Answer(String text, List<Row> rows, @Nullable Thing about, @Nullable Thing ranks, @Nullable String mode) {
    }

    private static final String HIM = "he|she|him|her|his|hers|they|them|their|player|players|guy|dude|person|man|kid|opponent|enemy|teammate", THAT = "that|this|these|those|it|its|there|here|one";
    /** Words that are in many names and don't tell which one it is. */
    private static final String COMMON = "block|the|and|of|on|with|item|light|air|fire|carved|cut";
    private static final List<String> GOODS = List.of("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite");
    private static final Map<String, Integer> COLORS = new LinkedHashMap<>();

    static {
        COLORS.put("light blue", 0x66CCFF);
        COLORS.put("dark blue", 0x2030A0);
        COLORS.put("red", 0xD02020);
        COLORS.put("orange", 0xF08A20);
        COLORS.put("yellow", 0xF0E030);
        COLORS.put("gold", 0xE0B030);
        COLORS.put("lime", 0x70E040);
        COLORS.put("green", 0x40A040);
        COLORS.put("cyan", 0x40C0C0);
        COLORS.put("blue", 0x3050E0);
        COLORS.put("purple", 0x8030C0);
        COLORS.put("magenta", 0xD040D0);
        COLORS.put("pink", 0xF080B0);
        COLORS.put("brown", 0x704020);
        COLORS.put("black", 0x181818);
        COLORS.put("gray", 0x808080);
        COLORS.put("grey", 0x808080);
        COLORS.put("white", 0xF8F8F8);
    }

    private final Scene scene;
    private final @Nullable Thing picked;
    private String plain;
    private @Nullable Thing about;

    private Insight(Scene scene, @Nullable Thing picked, String question) {
        this.scene = scene;
        this.picked = picked;
        plain = Orders.plain(question).replace("pick axe", "pickaxe").replace("grey", "gray").replace("armour", "armor").replaceAll("\\bchest plate\\b", "chestplate").replaceAll("\\b(he|she|it|that|this|who|there)'s\\b", "$1 is")
            .replaceAll("\\bi'm\\b", "i am").replaceAll("\\bthey're\\b", "they are").replaceAll("\\bwhats\\b", "what is").replaceAll("\\bwhos\\b", "who is").replaceAll("\\b(\\w+)'s\\b", "$1").replace("'", "");
    }

    /** Null for whatever has nothing to do with what's there, or that the game doesn't know. */
    static @Nullable Answer answer(Scene scene, @Nullable Thing picked, String question) {
        return new Insight(scene, picked, question).answer();
    }

    // ---------------------------------------------------------------- words

    private boolean has(String words) {
        return Pattern.compile("\\b(?:" + words + ")\\b").matcher(plain).find();
    }

    private @Nullable String find(String words) {
        Matcher m = Pattern.compile("\\b(?:" + words + ")\\b").matcher(plain);
        return m.find() ? m.group() : null;
    }

    private static String say(String key, Object... with) {
        return Canvas.say("sees." + key, with);
    }

    private static final Map<String, String> MANY = Map.of("is", "are", "isn't", "aren't", "has", "have", "takes", "take", "needs", "need", "drops", "drop", "survives", "survive", "breaks", "break");

    /** The same about a block or an item, and for one that's called like more of them, like Oak Planks. */
    private static String tells(String key, String name, Object... with) {
        Object[] all = new Object[with.length + 1];
        all[0] = name;
        System.arraycopy(with, 0, all, 1, with.length);
        String text = say(key, all);
        if (!name.matches(".*[^sui]s")) return text;
        Matcher m = Pattern.compile(Pattern.quote(name) + " ([a-z']+)").matcher(text);
        return m.find() && MANY.containsKey(m.group(1)) ? text.substring(0, m.start(1)) + MANY.get(m.group(1)) + text.substring(m.end(1)) : text;
    }

    private Answer tell(String text) {
        return new Answer(text, List.of(), about, null, null);
    }

    private Answer tell(String text, List<Row> rows) {
        return new Answer(text, rows, about, null, null);
    }

    static String number(double much) {
        double tenth = Math.round(much * 10) / 10.0;
        return tenth == Math.rint(tenth) ? String.format(Locale.US, "%,d", (long) tenth) : String.format(Locale.US, "%,.1f", tenth);
    }

    private static String hearts(float health) {
        // Half a heart is the least that's shown in the game.
        return number(Math.ceil(health) / 2);
    }

    static String a(String name) {
        return (name.matches("(?i)(?:[aeio]|un).*") ? "an " : "a ") + name;
    }

    /** With an article for whatever there's one of. */
    private static String some(Thing.Stack of) {
        Identifier id = Identifier.tryParse(of.id);
        if (of.count > 1) return of.count + " " + of.title();
        boolean plural = of.name.endsWith("s") && !of.name.endsWith("ss");
        return plural || of.called != null || id != null && Registries.BLOCK.containsId(id) ? of.title() : a(of.name);
    }

    /** At the start of a sentence. */
    private static String the(Thing one) {
        return one.kind == Thing.Kind.PLAYER ? Contacts.name(one.name) : one.called != null ? one.called : one.kind == Thing.Kind.BLOCK || one.kind == Thing.Kind.ITEM ? one.name : say("the", one.name);
    }

    /** The same in a list. */
    static String label(Thing one) {
        return one.kind == Thing.Kind.PLAYER || one.called != null ? the(one) : one.name;
    }

    private static String level(int level) {
        String key = "enchantment.level." + level;
        return I18n.hasTranslation(key) ? I18n.translate(key) : String.valueOf(level);
    }

    static String magic(Map<String, Integer> of) {
        List<String> all = new ArrayList<>();
        of.forEach((id, level) -> all.add(magic(id, level)));
        return String.join(", ", all);
    }

    private static String magic(String id, int level) {
        String name = Thing.word("enchantment", id);
        return level == 1 && (id.endsWith("mending") || id.endsWith("silk_touch") || id.endsWith("infinity") || id.endsWith("channeling") || id.endsWith("multishot") || id.endsWith("flame") || id.endsWith("aqua_affinity") || id.endsWith("_curse")) ? name : name + " " + level(level);
    }

    private static String clock(long ticks) {
        return LocalTime.MIDNIGHT.plusMinutes((ticks + 6000) % Weather.DAY * 60 / 1000).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US));
    }

    // ---------------------------------------------------------------- what it's about

    /** Whether it's about the player who asks and nobody else. */
    private boolean own() {
        return has("i|me|my|mine|myself") && !has(HIM + "|" + THAT + "|mob|animal|monster");
    }

    /** Whether it's about something that's there, and not about the game in general. */
    private boolean points() {
        return has(HIM + "|" + THAT + "|mob|animal|monster|anyone|anybody|someone|somebody|everyone|everybody") || own() || named(one -> true) != null;
    }

    /** What's closest to the middle of the picture, where the camera points. */
    private static double aside(Thing one) {
        return Math.round(one.from(0.5F, 0.5F) * 40) / 40.0 + (one.invisible ? 1 : 0) + one.far / 10_000;
    }

    private @Nullable Thing near(Predicate<Thing> fits) {
        Thing best = scene.things.stream().filter(one -> one.seen && fits.test(one)).min(Comparator.comparingDouble(Insight::aside)).orElse(null);
        if (best != null) return best;
        Thing middle = scene.block(0.5F, 0.5F);
        if (middle != null && fits.test(middle)) return middle;
        double least = 9;
        for (Thing block : scene.blocks) {
            float[] at = fits.test(block) ? scene.where(block) : null;
            double away = at == null ? 9 : Math.hypot(at[0] - 0.5, at[1] - 0.5);
            if (away >= least) continue;
            least = away;
            best = scene.block(at[0], at[1]);
        }
        return best;
    }

    /** How well a name fits what was said, from 0 to 1. */
    private double fits(String name) {
        String all = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "");
        if (all.isEmpty()) return 0;
        if (has(Pattern.quote(all) + "e?s?")) return 1 + all.length() / 1000.0;
        String many = all.replaceFirst("man$", "men").replaceFirst("wolf$", "wolves").replaceFirst("y$", "ies").replaceFirst("fish$", "fishes");
        if (!many.equals(all) && has(Pattern.quote(many))) return 1;
        // "That sign" is good enough for an Oak Sign.
        String[] words = all.split(" ");
        int same = 0;
        for (String word : words) if (word.length() > 2 && !word.matches(COMMON) && has(Pattern.quote(word) + "s?")) same++;
        return words.length < 2 ? 0 : 0.8 * same / words.length;
    }

    /** What was called by its name: a player, a pet, a kind of mob, or a block. */
    private @Nullable Thing named(Predicate<Thing> fits) {
        Thing best = null;
        double most = 0.79;
        String[] words = plain.split(" ");
        for (Thing one : everything()) {
            if (one.kind != Thing.Kind.PLAYER && one.called == null || !fits.test(one)) continue;
            for (String name : one.kind == Thing.Kind.PLAYER ? List.of(one.name, Contacts.name(one.name)) : List.of(one.called)) {
                if (name.length() < 3) continue;
                for (int i = 0; i < words.length; i++) for (int many = 1; many <= 3 && i + many <= words.length; many++) {
                    double now = Orders.alike(String.join(" ", List.of(words).subList(i, i + many)), name);
                    if (now <= most) continue;
                    most = now;
                    best = one;
                }
            }
        }
        if (best != null) return best;
        double close = 0.2;
        List<Thing> kinds = new ArrayList<>();
        for (Thing one : Stream.concat(scene.things.stream().filter(one -> one.kind != Thing.Kind.PLAYER), scene.blocks.stream()).toList()) {
            double now = fits.test(one) ? fits(one.name) : 0;
            if (now < close) continue;
            if (now > close) kinds.clear();
            close = now;
            kinds.add(one);
        }
        if (kinds.isEmpty()) return null;
        String id = kinds.getFirst().id;
        if (picked != null && kinds.stream().anyMatch(one -> one.id.equals(picked.id))) return picked;
        Thing seen = near(one -> one.id.equals(id));
        return seen != null ? seen : kinds.getFirst();
    }

    private List<Thing> everything() {
        List<Thing> all = new ArrayList<>(scene.things);
        if (scene.me != null && !all.contains(scene.me)) all.add(scene.me);
        return all;
    }

    /** The one that's meant, out of all that make sense. */
    private @Nullable Thing one(Predicate<Thing> fits) {
        Thing named = named(fits);
        if (named != null) return about = named;
        if (own() && scene.me != null && fits.test(scene.me)) return about = scene.me;
        if (has("that player|this player|player")) fits = fits.and(one -> one.kind == Thing.Kind.PLAYER);
        else if (has("mob|animal|monster|creature")) fits = fits.and(one -> one.kind == Thing.Kind.MOB);
        if (picked != null && fits.test(picked)) return about = picked;
        if (has(HIM)) {
            Thing him = near(fits.and(one -> one.kind == Thing.Kind.PLAYER));
            if (him != null) return about = him;
        }
        return about = near(fits);
    }

    private @Nullable Thing somebody() {
        return one(one -> one.kind.lives());
    }

    private @Nullable Thing block() {
        return one(one -> one.kind == Thing.Kind.BLOCK);
    }

    private Answer nobody() {
        return tell(say(has("mob|animal|monster") ? "no_mobs" : "nobody"));
    }

    // ---------------------------------------------------------------- what somebody wants to know

    private @Nullable Answer answer() {
        if (plain.isEmpty()) return null;
        // An order can have any words in it: "Text Kai the wheat is ready."
        if (plain.matches(ORDERS)) return null;
        if (foreign()) return tell(say("nothing"));
        // Anything about how to do something in the game is a question for the internet.
        if (has("how (?:do|can|would|could|should) (?:i|you|we)|what is the best way|recipe|craft|crafted|brew") && !has("how (?:far|long|many|much|fast)") && !has("mine|break|dig")) return null;
        Answer answer = photo();
        if (answer == null) answer = tiers();
        if (answer == null) answer = mining();
        if (answer == null) answer = fight();
        if (answer == null) answer = somebodys();
        if (answer == null) answer = block(false);
        if (answer == null) answer = around();
        return answer == null ? what() : answer;
    }

    /** Whether it's about a mob that isn't there, like "that wolf" without one. Any other one would be wrong. */
    private boolean foreign() {
        if (!has("(?:that|this|those|these) \\w+")) return false;
        for (var type : Registries.ENTITY_TYPE) {
            String name = type.getName().getString().toLowerCase(Locale.ROOT);
            if (type == EntityType.PLAYER || type == EntityType.ARMOR_STAND || !DefaultAttributeRegistry.hasDefinitionFor(type) || !has("(?:that|this|those|these) " + Pattern.quote(name) + "s?")) continue;
            if (scene.things.stream().noneMatch(one -> fits(one.name) > 0.2) && scene.blocks.stream().noneMatch(one -> fits(one.name) > 0.2)) return true;
        }
        return false;
    }

    private @Nullable Answer photo() {
        if (!scene.photo) return null;
        boolean shot = has("photo|picture|taken|shot|this|it|pic|image") || !has(HIM + "|" + THAT);
        if (shot && has("when|what day|what date|how old|how long ago|what time") && named(one -> one.kind != Thing.Kind.BLOCK) == null) {
            String day = DateTimeFormatter.ofPattern("MMMM d 'at' h:mm a", Locale.US).format(Instant.ofEpochMilli(scene.when).atZone(ZoneId.systemDefault()));
            return tell(say("taken", day), List.of(new Row(say("world_time"), clock(scene.time))));
        }
        if (shot && has("where|what place|which (?:world|server|place)|what (?:world|server|biome)|coordinates|coords|location") && named(one -> true) == null) {
            List<Row> rows = new ArrayList<>();
            if (scene.biome != null) rows.add(new Row(say("biome"), Thing.word("biome", scene.biome)));
            if (scene.me != null) rows.add(new Row(say("coordinates"), spot(scene.me)));
            return tell(say("taken_in", scene.home != null ? scene.home : scene.biome != null ? Thing.word("biome", scene.biome) : "?"), rows);
        }
        return null;
    }

    private static final String LISTS = "tiers?|(?:ht|lt) ?[1-5]|high tier|low tier|mc ?tiers?|sub ?tiers?|pvp ?tiers?|ranked|rank";

    private @Nullable Answer tiers() {
        boolean heard = has("pvp|p v p|combat|sword|crystal|mace|axe|uhc|smp") && has("tears?|tires?|teer|tier?s|deer|level|rating"), good = has("how good|good at|any good|is (?:he|she|they) good") && has("pvp|p v p|fight|fighting|combat|crystal|crystals|player|he|she|they");
        if (!has(LISTS) && !heard && !good) return null;
        Thing who = one(one -> one.kind == Thing.Kind.PLAYER);
        if (who == null) return tell(say("nobody"));
        if (!Tiers.real(who.uuid)) return tell(say("tier.account", the(who)));
        String mode = null;
        for (var one : Map.of("neth ?pot|netherite pot|neth ?op", "NethPot", "sword", "Sword", "axe", "Axe", "mace", "Mace", "uhc", "UHC", "smp", "SMP", "vanilla|crystals?", "Vanilla", "spear", "Spear", "(?<!neth )(?<!netherite )pot", "Pot").entrySet()) if (has(one.getKey())) mode = one.getValue();
        return new Answer("", List.of(), who, who, mode);
    }

    /** What to say once a list has answered. */
    static Answer tiers(Answer asked, Tiers.@Nullable Found found) {
        Thing who = asked.ranks;
        if (found == null) return new Answer(Canvas.say("siri.offline"), List.of(), who, null, null);
        if (found.ranks().isEmpty()) return new Answer(say("tier.none", the(who)), List.of(), who, null, null);
        List<Row> rows = new ArrayList<>();
        for (Tiers.Rank one : found.ranks()) rows.add(new Row(one.mode(), one.title()));
        Tiers.Rank best = found.ranks().stream().filter(one -> asked.mode == null || one.mode().equals(asked.mode)).findFirst().orElse(null);
        String text = best == null ? say("tier.no_mode", the(who), asked.mode, found.site()) : say("tier", the(who), best.title(), best.mode(), found.site());
        return new Answer(text, rows, who, null, null);
    }

    // ---------------------------------------------------------------- mining

    /** Any block in the game by its name, also one that isn't there. */
    private @Nullable Thing known(String words) {
        Thing best = null;
        int most = 0;
        for (var block : Registries.BLOCK) {
            String name = block.getName().getString(), small = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "");
            if (small.length() <= most || small.length() < 3 || small.matches(COMMON) || !Pattern.compile("\\b" + Pattern.quote(small) + "s?\\b").matcher(words).find()) continue;
            most = small.length();
            best = new Thing();
            best.kind = Thing.Kind.BLOCK;
            best.id = Registries.BLOCK.getId(block).toString();
            best.name = name;
            best.hard = block.getHardness();
            best.blast = block.getBlastResistance();
        }
        return best;
    }

    private @Nullable Thing block(String words) {
        String all = plain;
        plain = words;
        try {
            Thing named = named(one -> one.kind == Thing.Kind.BLOCK);
            if (named != null && fits(named.name) >= 1) return about = named;
            Thing known = known(words);
            if (known != null) return known;
            return named != null ? about = named : block();
        } finally {
            plain = all;
        }
    }

    private record Tool(ItemStack stack, String name, int quick) {
    }

    private Tool held() {
        Thing.Stack main = scene.me == null ? null : scene.me.main;
        Identifier id = main == null ? null : Identifier.tryParse(main.id);
        if (id == null || !Registries.ITEM.containsId(id)) return new Tool(ItemStack.EMPTY, say("fist"), 0);
        ItemStack stack = Registries.ITEM.get(id).getDefaultStack();
        // Everything that isn't a tool is as good as a fist.
        return stack.isDamageable() ? new Tool(stack, a(main.name), main.magic.getOrDefault("minecraft:efficiency", 0)) : new Tool(ItemStack.EMPTY, say("fist"), 0);
    }

    private static @Nullable Item tool(String good, String kind) {
        Identifier id = Identifier.ofVanilla(good + "_" + kind);
        return Registries.ITEM.containsId(id) ? Registries.ITEM.get(id) : null;
    }

    /** The tool that was said, or whatever's in the hand. */
    private Tool tool(BlockState block, String name) {
        String all = plain;
        Matcher with = Pattern.compile("\\b(?:with|using)\\b(.*)$").matcher(plain);
        // "Diamond" could be the ore and not the pickaxe.
        plain = with.find() ? with.group(1) : plain.replaceFirst("\\b" + Pattern.quote(name.toLowerCase(Locale.ROOT)) + "\\b", " ");
        try {
            return tool(block);
        } finally {
            plain = all;
        }
    }

    private Tool tool(BlockState block) {
        if (has("fists?|hands?|punch|punching|bare|no tools?|without (?:a |any )?tools?") && !has("in my hand|holding")) return new Tool(ItemStack.EMPTY, say("fist"), 0);
        String good = has("netherite|neth") ? "netherite" : has("diamond") ? "diamond" : has("gold|golden") ? "golden" : has("iron") ? "iron" : has("copper") ? "copper" : has("stone") ? "stone" : has("wood|wooden") ? "wooden" : null;
        String kind = has("pickaxe|pick") ? "pickaxe" : has("axe") ? "axe" : has("shovel|spade") ? "shovel" : has("hoe") ? "hoe" : has("sword") ? "sword" : has("shears|scissors") ? "shears" : null;
        Matcher m = Pattern.compile("\\b(?:efficiency|eff)(?: level)? ?(\\d{1,3}|[iv]{1,3})\\b").matcher(plain);
        int quick = m.find() ? m.group(1).matches("\\d+") ? Integer.parseInt(m.group(1)) : List.of("i", "ii", "iii", "iv", "v").indexOf(m.group(1)) + 1 : has("max|maxed|fully enchanted") ? 5 : -1;
        Tool held = held();
        if (good == null && kind == null) return quick < 0 ? held : new Tool(held.stack, held.name, quick);
        if ("shears".equals(kind)) return new Tool(net.minecraft.item.Items.SHEARS.getDefaultStack(), "Shears", Math.max(0, quick));
        // "With my pickaxe" is the one in the hand.
        if (good == null && held.stack.getItem().toString().endsWith("_" + kind)) return quick < 0 ? held : new Tool(held.stack, held.name, quick);
        if (kind == null) {
            Item best = Digging.best(block);
            kind = best == null ? "pickaxe" : Registries.ITEM.getId(best).getPath().replaceFirst("^diamond_", "");
            if (kind.equals("shears")) kind = "hoe";
        }
        Item item = tool(good == null ? "diamond" : good, kind);
        if (item == null) return held;
        ItemStack stack = item.getDefaultStack();
        return new Tool(stack, a(stack.getName().getString()), Math.max(0, quick));
    }

    private static String exact(int ticks) {
        return ticks % 2 == 1 && ticks < 200 ? String.format(Locale.US, "%.2f", ticks / 20F) : number(ticks / 20.0);
    }

    /** The same as below for a narrow row, next to a name that shouldn't be cut off. */
    private static String brief(int ticks) {
        if (ticks < 60 * 20) return say("brief.seconds", exact(ticks));
        int all = Math.round(ticks / 20F), minutes = all / 60, rest = all % 60;
        return say("brief.minutes", minutes) + (rest == 0 ? "" : " " + say("brief.seconds", rest));
    }

    static String seconds(int ticks) {
        if (ticks < 60 * 20) return ticks == 20 ? Canvas.say("siri.second") : Canvas.say("siri.seconds", exact(ticks));
        int all = Math.round(ticks / 20F), minutes = all / 60, rest = all % 60;
        String long0 = minutes == 1 ? Canvas.say("siri.minute") : Canvas.say("siri.minutes", minutes);
        return rest == 0 ? long0 : long0 + " " + (rest == 1 ? Canvas.say("siri.second") : Canvas.say("siri.seconds", rest));
    }

    private @Nullable Answer mining() {
        boolean dig = has("mine|mined|mining|break|breaks|breaking|dig|digging|chop|destroy|harvest|get"), worn = has("armor|helmet|chestplate|leggings|boots|elytra|shield|totem") && has("until|before|durability|left");
        if (!dig || worn) return null;
        // What's behind "with" is the tool and not the block.
        String words = plain.replaceFirst("\\b(?:with|using|by hand|by)\\b.*?(?=\\b(?:to|does|do|take|for)\\b|$)", " ").replaceAll("\\s+", " ");
        boolean time = has("how (?:long|fast|quick|quickly|many seconds|much time)|time|seconds|speed|faster|take"), what = has("tools?|pickaxe|axe|shovel|hoe|what do i need|need|can i|can you|could i|able|possible|how (?:do|can|could|would) i");
        if (!time && !what || time && has("grow|spawn|craft") || !time && has("get") && !has("mine|break|dig")) return null;
        Thing thing = block(words);
        BlockState block = thing == null ? null : thing.block();
        if (block == null) return tell(say("no_block"));
        if (thing.hard < 0) return tell(tells("mine.never", thing.name));
        Matcher quick = Pattern.compile("\\bhaste ?(\\d|i{1,3})\\b").matcher(plain);
        int haste = quick.find() ? quick.group(1).matches("\\d") ? Integer.parseInt(quick.group(1)) : quick.group(1).length() : has("haste") ? 1 : level("haste"), tired = level("mining_fatigue");
        List<Row> rows = new ArrayList<>();
        Item best = Digging.best(block);
        if (!time) {
            Tool held = tool(block, thing.name);
            boolean mine = has("can i|could i|able|possible") && !has("what|which");
            String kind = best == null ? null : Registries.ITEM.getId(best).getPath().replaceFirst("^diamond_", "");
            Item least = kind == null || kind.equals("shears") ? best : tool(GOODS.get(new int[]{0, 1, 3, 5}[Digging.least(block)]), kind);
            String name = least == null ? "" : least.getDefaultStack().getName().getString();
            if (least != null && !kind.equals("shears")) name = a(name);
            int ticks = Digging.ticks(block, thing.hard, held.stack, held.quick, haste, tired);
            rows.add(new Row(0, held.stack.isEmpty() ? say("fist_title") : held.stack.getName().getString(), ticks == Digging.NOW ? say("instant") : brief(ticks), Digging.drops(block, held.stack) ? null : say("mine.no_drop")));
            if (mine) return tell(tells(Digging.drops(block, held.stack) ? "mine.yes" : "mine.no", thing.name, held.name) + (Digging.drops(block, held.stack) ? "" : " " + tells("tool.needs", thing.name, name)), rows);
            return tell(block.isToolRequired() ? tells("tool.needs", thing.name, name) : best == null ? tells("tool.none", thing.name) : tells("tool.any", thing.name, name), rows);
        }
        Tool tool = tool(block, thing.name);
        int ticks = Digging.ticks(block, thing.hard, tool.stack, tool.quick, haste, tired);
        String name = tool.quick > 0 && !tool.stack.isEmpty() ? say("tool.with", tool.name, magic("minecraft:efficiency", tool.quick)) : tool.name;
        String text = ticks == Digging.NOW ? tells("mine.now", thing.name, name) : tells("mine", thing.name, seconds(ticks), name);
        if (!Digging.drops(block, tool.stack)) text += " " + say("mine.no_drop");
        // The same with all others of that kind, to compare.
        if (best != null) {
            String kind = Registries.ITEM.getId(best).getPath().replaceFirst("^diamond_", "");
            for (String good : kind.equals("shears") ? List.of("") : GOODS) {
                Item one = good.isEmpty() ? best : tool(good, kind);
                if (one == null || one == tool.stack.getItem() && tool.quick == 0) continue;
                ItemStack stack = one.getDefaultStack();
                if (!Digging.drops(block, stack)) continue;
                int takes = Digging.ticks(block, thing.hard, stack, 0, haste, tired);
                rows.add(new Row(stack.getName().getString(), takes == Digging.NOW ? say("instant") : brief(takes)));
            }
        }
        if (haste > 0) rows.add(new Row(0xFF000000 | 0xD9C043, Thing.word("effect", "minecraft:haste") + " " + level(haste), say("included"), null));
        if (tired > 0) rows.add(new Row(0xFF000000 | 0x4A4217, Thing.word("effect", "minecraft:mining_fatigue") + " " + level(tired), say("included"), null));
        return tell(text, rows);
    }

    private int level(String effect) {
        Thing.Aura aura = scene.me == null ? null : scene.me.effect(effect);
        return aura == null ? 0 : Math.max(1, aura.level);
    }

    // ---------------------------------------------------------------- fights

    /** How much one full hit does, before anything holds it off. */
    private static float strong(Thing by, boolean crit) {
        Thing.Stack with = by.main;
        if (by.kind == Thing.Kind.MOB) return blow(by.id);
        Thing.Aura strength = by.effect("strength"), weak = by.effect("weakness");
        float much = 1 + (with == null ? 0 : with.hurt) + (strength == null ? 0 : 3 * Math.max(1, strength.level)) - (weak == null ? 0 : 4 * Math.max(1, weak.level));
        int sharp = with == null ? 0 : with.magic.getOrDefault("minecraft:sharpness", 0);
        return Math.max(0, much) * (crit ? 1.5F : 1) + (sharp > 0 ? 0.5F * sharp + 0.5F : 0);
    }

    /** What a kind of mob does on Normal, or 0 for one that doesn't hit. */
    @SuppressWarnings("unchecked")
    private static float blow(String id) {
        Identifier found = Identifier.tryParse(id);
        if (found == null || !Registries.ENTITY_TYPE.containsId(found)) return 0;
        EntityType<?> type = Registries.ENTITY_TYPE.get(found);
        if (!DefaultAttributeRegistry.hasDefinitionFor(type)) return 0;
        var has = DefaultAttributeRegistry.get((EntityType<? extends LivingEntity>) type);
        return has.has(EntityAttributes.ATTACK_DAMAGE) ? (float) has.getValue(EntityAttributes.ATTACK_DAMAGE) : 0;
    }

    /** How much of a hit goes through somebody's armor. It's how the game does it. */
    static float through(float much, Thing who) {
        float held = MathHelper.clamp(who.armor - much / (2 + who.tough / 4), who.armor * 0.2F, 20), left = much * (1 - held / 25);
        int safe = 0;
        for (Thing.Stack one : who.worn) safe += one.magic.getOrDefault("minecraft:protection", 0);
        left *= 1 - Math.min(20, safe) / 25F;
        Thing.Aura resists = who.effect("resistance");
        return resists == null ? left : left * Math.max(0, 1 - 0.2F * Math.max(1, resists.level));
    }

    /** How many hits it takes, or 0 for never. */
    static int hits(Thing by, Thing who, boolean crit) {
        float each = through(strong(by, crit), who);
        return each < 0.01F ? 0 : (int) Math.ceil((Math.max(0, who.health) + who.extra) / each - 0.0001);
    }

    private @Nullable Answer fight() {
        Thing me = scene.me;
        boolean hits = has("how many (?:more )?(?:hits|crits|swings|times)|hits? to (?:kill|beat)|(?:1|one|2|two) ?shots?|1 hit|one hit"), wins = has("who (?:would|will|is going to|could)? ?wins?|(?:would|will|could|can|do|should) i (?:win|beat|kill|take|fight)|stronger|beat (?:him|her|them|me|it|that|this)|(?:kill|killing) me"),
            gear = has("better|compare|more armor|versus|vs") && has("armor|gear|kit|sword|weapon|set|equipment|stuff|compare|than me|than mine") && (points() || has("who|whose|which|us"));
        if (me == null || !hits && !wins && !gear) return null;
        Thing who = one(one -> one.kind.lives() && one != scene.me && !one.self);
        if (who == null) return nobody();
        if (gear && !hits) {
            float mine = 1 - through(10, bare(me)) / 10, theirs = 1 - through(10, bare(who)) / 10;
            List<Row> rows = List.of(new Row(0, label(who), say("blocks", Math.round(theirs * 100)), magicless(who)), new Row(0, label(me), say("blocks", Math.round(mine * 100)), magicless(me)));
            if (has("sword|weapon")) {
                float by = strong(me, false), other = strong(who, false);
                rows = List.of(new Row(0, label(who), say("hearts", number(other / 2)), who.main == null ? null : who.main.title()), new Row(0, label(me), say("hearts", number(by / 2)), me.main == null ? null : me.main.title()));
                return tell(Math.abs(by - other) < 0.05F ? say("same") : say("better.weapon", the(by > other ? me : who)), rows);
            }
            return tell(Math.abs(mine - theirs) < 0.005F ? say("same") : say("better.armor", the(mine > theirs ? me : who)), rows);
        }
        int mine = hits(me, who, false), crits = hits(me, who, true), theirs = hits(who, me, false);
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(0, label(me), mine == 0 ? say("never") : mine == 1 ? say("hit") : say("hits", mine), me.main == null ? say("fist_title") : me.main.title()));
        if (mine > crits && crits > 0) rows.add(new Row(say("crits"), crits == 1 ? say("hit") : say("hits", crits)));
        if (theirs > 0) rows.add(new Row(0, label(who), theirs == 1 ? say("hit") : say("hits", theirs), who.main == null ? null : who.main.title()));
        if (hits && !has("me|myself")) return tell(mine == 0 ? say("hits.never", the(who)) : say(mine == 1 ? "hits.one" : "hits.many", the(who), mine), rows);
        if (theirs == 0) return tell(say("hits.harmless", the(who)), rows);
        // Who's faster counts as much as who hits harder.
        double mineTakes = mine == 0 ? 1e9 : mine / pace(me), theirsTakes = theirs / pace(who);
        return tell(Math.abs(mineTakes - theirsTakes) < 0.05 * mineTakes ? say("even") : say("edge", the(mineTakes < theirsTakes ? me : who)), rows);
    }

    /** Only the armor, without what somebody drank. */
    private static Thing bare(Thing of) {
        Thing bare = new Thing();
        bare.armor = of.armor;
        bare.tough = of.tough;
        bare.worn = of.worn;
        return bare;
    }

    private static @Nullable String magicless(Thing of) {
        return of.worn.isEmpty() ? null : say("points", number(of.armor));
    }

    private static double pace(Thing of) {
        return of.kind == Thing.Kind.MOB ? 1 : Math.max(0.5, 4 + (of.main == null ? 0 : of.main.fast));
    }

    // ---------------------------------------------------------------- somebody

    private static final String PIECES = "helmet|chestplate|leggings|boots|elytra|pants|hat|shoes";

    private @Nullable Answer somebodys() {
        if (has("effects?|potions?|particles?|swirls?|bubbles|buffs?|debuffs?|buffed") && !has("holding|hold|holds|throwing|threw")) return effects();
        // "What's the light blue one on them?" can only be about their particles.
        if ((picked != null ? !picked.effects.isEmpty() : points() && one(one -> !one.effects.isEmpty()) != null) && has("ones?|colou?rs?|dots?|stuff") && COLORS.keySet().stream().anyMatch(this::has)) return effects();
        String drunk = has("does|do|did|has|have|is|are|got") ? effect() : null;
        if (drunk != null && points()) return drunk(drunk);
        if (has("invis|invisible|invisibles|vanish|vanished|sneaking up|hidden|hiding|see through")) return invisible();
        if (has("health|hearts?|hp|hit ?points|how (?:hurt|healthy|low)|(?:almost|nearly|about to) (?:dead|die)|absorption|(?:is|are) (?:he|she|it|they|that \\w+|\\w+) low")) {
            Thing who = somebody();
            if (who == null) return points() ? nobody() : null;
            return tell(who.extra > 0 ? say("health.extra", the(who), hearts(who.health), hearts(who.most), hearts(who.extra)) : say("health", the(who), hearts(who.health), hearts(who.most)));
        }
        // The rest only makes sense about somebody who's there.
        if (picked == null && !points() && !has("anyone|anybody")) return null;
        if (has("durability|worn out|how (?:worn|damaged)|uses left|(?:almost|nearly) broken|(?:close|about) to (?:break|breaking)|(?:break|breaks) soon|(?:until|before|when).* (?:break|breaks|gone)")) return durability();
        if (!has("best|should") && has("enchants?|enchanted|enchantments?|enchanting|sharpness|protection|mending|unbreaking|thorns|knockback|fire aspect|looting|density|breach|wind burst|feather falling")) return enchantments();
        if (has("hold|holds|holding|carry|carrying|wield|wielding|weapon|off ?hand|in (?:his|her|their|its|the|my) (?:main ?)?hands?")) return holding();
        if (has("armor|gear|wear|wears|wearing|wore|equipped|equipment|kit|loadout|outfit|" + PIECES)) return gear();
        if (has("ping|latency|lag|lags|lagging|laggy|connection")) return about(Thing.Kind.PLAYER, who -> who.ping < 0 ? say("no_ping", the(who)) : say("ping", the(who), who.ping));
        if (has("game ?mode|in creative|in survival|in spectator|spectating|adventure mode|creative mode|survival mode")) return about(Thing.Kind.PLAYER, who -> who.mode == null ? say("no_mode", the(who)) : say("mode", the(who), I18n.translate("gameMode." + who.mode)));
        if (has("teams?|clan|faction") && !has("teammate")) return about(Thing.Kind.PLAYER, who -> who.team == null || who.team.isBlank() ? say("no_team", the(who)) : say("team", the(who), who.team));
        if (has("(?:look|looks|looking|watch|watches|watching|stare|stares|staring|face|faces|facing|aim|aims|aiming) (?:right |straight |directly )?(?:at |towards? )?(?:me|this way|my way|us)|(?:see|sees|seen|notice|notices|noticed|spotted) me")) {
            Thing who = somebody();
            return who == null ? nobody() : tell(say(who.looks ? "looks" : "looks_away", the(who)));
        }
        if (has("whose|who owns|owners?|belongs?|tame|tamed|wild") && !has("how to tame")) {
            Thing pet = one(one -> one.kind == Thing.Kind.MOB);
            return pet == null ? null : tell(pet.owner != null ? say("owner", the(pet), Contacts.name(pet.owner)) : pet.tamed ? say("owner_away", the(pet)) : say("wild", the(pet)));
        }
        if (has("job|profession|trade|trades|trading|sell|sells|work as|works as|villager level|what (?:kind|type) of villager")) {
            Thing one = one(two -> two.job != null);
            if (one != null) return tell(villager(one));
        }
        if (has("jump|jumps|good horse|how (?:fast|high|good)|speed|stats|running|moving|velocity|blocks per second")) {
            Thing one = somebody();
            if (one == null) return null;
            if (one.jump > 0) return tell(say("horse", the(one), number(one.speed), number(one.jump)), List.of(new Row(say("health_title"), say("hearts", hearts(one.most)))));
            if (has("jump|jumps|good|stats")) return null;
            return tell(one.speed < 0.2F ? say("still", the(one)) : say("speed", the(one), number(one.speed)));
        }
        if (has("how (?:much )?(?:damage|strong|hard)|damage") && !points0Block()) {
            Thing one = somebody();
            float much = one == null ? 0 : strong(one, false);
            if (one == null || much == 0) return null;
            return tell(one.main != null && one.kind == Thing.Kind.PLAYER ? say("damage.with", the(one), number(much / 2), some(one.main)) : say("damage", the(one), number(much / 2)));
        }
        if (has("hostile|dangerous|attack|attacks|attacking|friendly|aggressive|passive|neutral|peaceful|safe|harmless|hurt me|bite")) {
            Thing one = one(two -> two.kind == Thing.Kind.MOB);
            return one == null || one.mood == null ? null : tell(say("mood." + one.mood.name().toLowerCase(Locale.ROOT), the(one)));
        }
        return is();
    }

    private static final String ORDERS = "(?:text|message|msg|whisper|dm|tell (?!me\\b)|send|write|call|video ?call|ring|dial|facetime|remind|set|open|launch|play|pause|resume|skip|turn|add|create|note|post|wake|cancel|delete|start|stop|google|search|share|airdrop|trade)\\b.*";

    /** Whether "how hard" is about a block. */
    private boolean points0Block() {
        Thing named = named(one -> one.kind == Thing.Kind.BLOCK);
        return has("block") || named != null && fits(named.name) >= 1 || !has("damage") && picked != null && picked.kind == Thing.Kind.BLOCK || !has("damage") && near(one -> one.kind.lives()) == null;
    }

    private Answer about(Thing.Kind kind, java.util.function.Function<Thing, String> text) {
        Thing who = one(one -> one.kind == kind);
        return who == null ? nobody() : tell(text.apply(who));
    }

    private static String villager(Thing one) {
        String job = one.job == null ? "none" : one.job.substring(one.job.indexOf(':') + 1);
        if (job.equals("none")) return say("no_job", the(one));
        String name = Thing.word("entity.minecraft.villager", "minecraft:" + job), key = "entity.minecraft.villager." + job;
        if (I18n.hasTranslation(key)) name = I18n.translate(key);
        return job.equals("nitwit") ? say("job", the(one), a(name)) : say("job", the(one), a(I18n.translate("merchant.level." + Math.max(1, one.level)) + " " + name));
    }

    /** Yes or no about how somebody is. */
    private @Nullable Answer is() {
        if (!has("is|are|am")) return null;
        record Is(String words, String key, Predicate<Thing> is) {
        }
        for (Is one : List.of(new Is("burning|on fire", "burning", who -> who.burning), new Is("sneaking|crouching|shifting", "sneaking", who -> who.sneaking), new Is("sprinting", "sprinting", who -> who.sprinting), new Is("a baby|baby", "baby", who -> who.baby),
            new Is("an adult|grown up", "adult", who -> !who.baby), new Is("asleep|sleeping", "sleeping", who -> who.sleeping), new Is("gliding|flying", "gliding", who -> who.gliding), new Is("blocking", "blocking", who -> who.blocking), new Is("glowing", "glowing", who -> who.glowing),
            new Is("about to explode|exploding|charged", "swells", who -> has("charged") ? "charged".equals(who.sort) : who.swells))) {
            if (!has(one.words)) continue;
            Thing who = somebody();
            if (who == null) return nobody();
            boolean yes = one.is.test(who);
            String how = say("is." + (one.key.equals("swells") && has("charged") ? "charged" : one.key));
            return tell(say(yes ? "yes_is" : "no_is", the(who), how));
        }
        if (has("riding|on (?:a|the) (?:horse|boat|minecart)")) {
            Thing who = somebody();
            return who == null ? nobody() : tell(who.rides == null ? say("walks", the(who)) : say("rides", the(who), a(who.rides)));
        }
        return null;
    }

    private static Row row(Thing.Aura of) {
        String name = of.id.isEmpty() ? say("unknown") : of.name(), left = of.left < 0 ? "" : of.left / 60 + ":" + (of.left % 60 < 10 ? "0" : "") + of.left % 60;
        return new Row(of.color, of.level > 1 ? name + " " + level(of.level) : name, left, null);
    }

    private static double unlike(int one, int other) {
        double r = (one >> 16 & 255) - (other >> 16 & 255), g = (one >> 8 & 255) - (other >> 8 & 255), b = (one & 255) - (other & 255);
        return Math.sqrt(2 * r * r + 4 * g * g + 3 * b * b);
    }

    private @Nullable Answer effects() {
        String color = null;
        for (String one : COLORS.keySet()) if (color == null && has(one)) color = one;
        String asked = effect();
        if (asked != null && points()) return drunk(asked);
        // Whoever was called by their name is the one, with an effect or without.
        boolean sure = own() || named(one -> one.kind.lives()) != null;
        Thing with = sure ? null : one(one -> !one.effects.isEmpty());
        // Whoever was meant could be next to somebody with one.
        Thing who = with != null && (picked == null || picked == with) ? with : somebody();
        if (who == null && color == null) return points() ? nobody() : null;
        if (who == null || who.effects.isEmpty()) {
            if (color == null) return tell(say("effects.none", the(who)));
            int rgb = COLORS.get(color);
            List<Row> rows = Registries.STATUS_EFFECT.stream().sorted(Comparator.comparingDouble(one -> unlike(one.getColor(), rgb))).limit(3).map(one -> new Row(0xFF000000 | one.getColor(), one.getName().getString(), "", null)).toList();
            return new Answer(say("effects.color", rows.getFirst().name), rows, null, null, null);
        }
        about = who;
        if (color != null && who.effects.size() > 1) {
            int rgb = COLORS.get(color);
            Thing.Aura one = who.effects.stream().min(Comparator.comparingDouble(aura -> unlike(aura.color, rgb))).orElseThrow();
            return tell(say("effects.one", the(who), row(one).name), List.of(row(one)));
        }
        List<Row> rows = who.effects.stream().map(Insight::row).toList();
        // It's read out loud, so their names are in it as long as nobody has to listen for too long.
        return tell(switch (rows.size()) {
            case 1 -> say("effects.one", the(who), rows.getFirst().name);
            case 2 -> say("effects.two", the(who), rows.getFirst().name, rows.getLast().name);
            case 3 -> say("effects.three", the(who), rows.getFirst().name, rows.get(1).name, rows.getLast().name);
            default -> say("effects.many", the(who), rows.size());
        }, rows);
    }

    /** The name of an effect that was said. */
    private @Nullable String effect() {
        String best = null;
        int most = 0;
        for (var one : Registries.STATUS_EFFECT.streamEntries().toList()) {
            String name = one.value().getName().getString().toLowerCase(Locale.ROOT);
            if (name.length() <= most || name.equals("invisibility") || name.equals("glowing") || name.equals("speed") && has("how fast|what speed|speed is") || !has(Pattern.quote(name))) continue;
            most = name.length();
            best = one.getKey().map(key -> key.getValue().toString()).orElse(null);
        }
        return best;
    }

    private Answer drunk(String effect) {
        Thing who = somebody();
        if (who == null) return nobody();
        Thing.Aura has = who.effect(effect.substring(effect.indexOf(':') + 1));
        return tell(say(has != null ? "yes_has" : "no_has", the(who), Thing.word("effect", effect)), has == null ? List.of() : List.of(row(has)));
    }

    private @Nullable Answer invisible() {
        if (!has("anyone|anybody|any|who|players|people|someone|somebody|there|everyone|enemies|mobs") && points()) {
            Thing who = somebody();
            if (who != null) return tell(say(who.invisible ? "yes_is" : "no_is", the(who), say("is.invisible")));
        }
        boolean walls = has("hidden|hiding|sneaking up|behind");
        List<Thing> all = scene.things.stream().filter(one -> one.kind == Thing.Kind.PLAYER && !one.self && (one.invisible || walls && !one.seen) || one.kind == Thing.Kind.MOB && one.invisible && !walls).sorted(Comparator.comparingDouble(one -> one.far)).toList();
        if (all.isEmpty()) return tell(say(walls ? "no_hidden" : "no_invisible"));
        about = all.getFirst();
        return tell(all.size() == 1 ? say(walls ? "hidden" : "invisible", the(about), number(Math.round(about.far))) : say(walls ? "hiddens" : "invisibles", all.size()), list(all));
    }

    private static List<Row> list(List<Thing> all) {
        return all.stream().map(one -> new Row(0, label(one), away(one), null)).toList();
    }

    private static String away(Thing one) {
        return say("blocks_away", number(Math.round(one.far)));
    }

    // ---------------------------------------------------------------- what somebody has with them

    private static Row row(Thing.Stack one) {
        return new Row(0, one.title() + (one.count > 1 ? " ×" + one.count : ""), one.most > 0 ? Math.round(100F * (one.most - one.worn) / one.most) + "%" : "", one.magic.isEmpty() ? null : magic(one.magic));
    }

    private Thing.@Nullable Stack piece(Thing who) {
        if (has("off ?hand")) return who.off;
        for (Thing.Stack one : who.gear()) {
            String path = one.id.substring(one.id.indexOf(':') + 1), last = path.substring(path.lastIndexOf('_') + 1);
            if (has(last) || last.equals("leggings") && has("pants") || last.equals("helmet") && has("hat") || last.equals("boots") && has("shoes") || has(Pattern.quote(one.title().toLowerCase(Locale.ROOT)))) return one;
        }
        return has("weapon|tool|holding|hand") ? who.main : null;
    }

    private Answer holding() {
        Thing who = somebody();
        if (who == null) {
            who = one(one -> one.stack != null && one.kind == Thing.Kind.OBJECT);
            return who == null ? nobody() : tell(say("holds", the(who), some(who.stack)), List.of(row(who.stack)));
        }
        if (has("off ?hand")) return who.off == null ? tell(say("holds_nothing", the(who))) : tell(say("holds", the(who), some(who.off)), List.of(row(who.off)));
        if (who.main == null && who.off == null) return tell(say("holds_nothing", the(who)));
        List<Row> rows = Stream.of(who.main, who.off).filter(java.util.Objects::nonNull).map(Insight::row).toList();
        return tell(who.main == null ? say("holds", the(who), some(who.off)) : who.off == null ? say("holds", the(who), some(who.main)) : say("holds_both", the(who), some(who.main), some(who.off)), rows);
    }

    private @Nullable Answer gear() {
        Thing who = somebody();
        if (who == null) return points() ? nobody() : null;
        String part = find(PIECES);
        if (part != null) {
            Thing.Stack one = piece(who);
            return one == null ? tell(say("wears_no", the(who), part)) : tell(say("wears", the(who), some(one)), List.of(row(one)));
        }
        if (who.worn.isEmpty()) return tell(say("wears_nothing", the(who)));
        List<Row> rows = new ArrayList<>(who.worn.stream().map(Insight::row).toList());
        rows.add(new Row(say("armor"), number(who.armor)));
        String good = null;
        for (Thing.Stack one : who.worn) {
            String path = one.id.substring(one.id.indexOf(':') + 1), now = path.contains("_") ? path.substring(0, path.lastIndexOf('_')) : path;
            good = good == null || good.equals(now) ? now : "";
        }
        return tell(who.worn.size() == 1 ? say("wears", the(who), some(who.worn.getFirst())) : who.worn.size() == 4 && !good.isEmpty() ? say("wears_full", the(who), Facts.Fact.words(good)) : say("wears_some", the(who), who.worn.size()), rows);
    }

    private Answer enchantments() {
        Thing who = one(one -> one.kind.lives() || one.stack != null);
        if (who == null) return nobody();
        Thing.Stack one = who.stack != null ? who.stack : piece(who);
        if (one != null) return one.magic.isEmpty() ? tell(tells("magic.none", one.title())) : tell(tells(one.magic.size() == 1 ? "magic.one" : "magic", one.title(), one.magic.size()), one.magic.entrySet().stream().map(two -> new Row(magic(two.getKey(), two.getValue()), "")).toList());
        List<Thing.Stack> all = who.gear().stream().filter(two -> !two.magic.isEmpty()).toList();
        return all.isEmpty() ? tell(say("magic.nothing", the(who))) : tell(say(all.size() == 1 ? "magic.item" : "magic.items", the(who), all.size()), all.stream().map(Insight::row).toList());
    }

    private Answer durability() {
        Thing who = one(one -> one.kind.lives() || one.stack != null && one.stack.most > 0);
        if (who == null) return nobody();
        Thing.Stack one = who.stack != null ? who.stack : piece(who);
        if (one != null && one.most > 0) return tell(tells("uses", one.title(), number(one.most - one.worn), number(one.most)), List.of(row(one)));
        boolean armor = has("armor");
        List<Thing.Stack> all = (armor ? who.worn : who.gear()).stream().filter(two -> two.most > 0).sorted(Comparator.comparingInt(two -> two.most - two.worn)).toList();
        if (all.isEmpty()) return tell(say("uses.nothing", the(who)));
        return tell(tells("uses.first", all.getFirst().title(), number(all.getFirst().most - all.getFirst().worn)), all.stream().map(Insight::row).toList());
    }

    // ---------------------------------------------------------------- blocks

    private static final String GROWN = "wheat|carrots|potatoes|beetroots|nether_wart|cocoa|sweet_berry_bush|melon_stem|pumpkin_stem|torchflower_crop|pitcher_crop";

    /** @param any whether every state of it is worth something, as nothing else was understood */
    private @Nullable Answer block(boolean any) {
        if (has("say|says|said|read|reads|written|wrote|writing|text|sign") && !has("how to read")) {
            Thing sign = one(one -> one.text != null);
            if (sign != null) return tell(sign.text.isBlank() ? say("sign.blank") : say("sign", sign.text));
        }
        if (has("spawner|spawns?|spawning")) {
            Thing spawner = one(one -> one.spawns != null || one.id.endsWith(":spawner"));
            if (spawner != null && !has("light|dark|can")) return tell(spawner.spawns == null ? say("spawner.empty") : say("spawner", spawner.spawns));
        }
        if (has("light level|light there|how (?:light|bright|dark)|brightness|dark enough|spawn|spawns|spawn ?proof") && (points() || has("mobs|monsters|level"))) {
            Thing block = block();
            if (block != null && block.light >= 0) return tell(say(block.light == 0 ? "light.spawns" : "light", block.light));
        }
        if (has("hard|harder|hardness|blast|explosion|explosions|explosive|explode|explodes|tnt|creeper ?proof|blow|resistance|resistant|withstand|tough")) {
            Thing block = block(plain);
            if (block == null) return null;
            if (has("proof|survive|withstand|tnt|blow|resistant|explode|explosions?") && !has("resistance|hardness")) return tell(tells(block.blast < 17 ? "blast.no" : "blast.yes", block.name), List.of(new Row(say("blast"), number(block.blast))));
            return tell(block.hard < 0 ? tells("hard.never", block.name, number(block.blast)) : tells("hard", block.name, number(block.hard), number(block.blast)));
        }
        if (!any && !has("grown?|growing|growth|ripe|ready|harvest|mature|stage|power|powered|signal|redstone|delay|ticks|note|pitch|honey|full|fill|filled|charges|state|states|lit|open|closed|bites|slices|layers|facing|waterlogged|wet|hatch|on or off|turned on|instrument|moisture") || !points()) return null;
        Thing block = one(one -> one.kind == Thing.Kind.BLOCK && one.state != null && !one.state.isEmpty());
        return block == null ? null : state(block, any);
    }

    private @Nullable Answer state(Thing block, boolean any) {
        Map<String, String> state = block.state;
        String path = block.id.substring(block.id.indexOf(':') + 1);
        int age = block.number("age");
        BlockState is = block.block();
        if (age >= 0 && path.matches(GROWN) && is != null) {
            int most = is.getProperties().stream().filter(one -> one.getName().equals("age")).mapToInt(one -> one.getValues().size() - 1).findFirst().orElse(age);
            return tell(age >= most ? tells("grown", block.name) : tells("growing", block.name, Math.round(100F * age / most)));
        }
        if (block.number("power") >= 0) return tell(tells("power", block.name, block.number("power")));
        if (state.containsKey("delay")) return tell(tells("delay", block.name, block.number("delay")));
        if (state.containsKey("note")) return tell(say("note", note(block.number("note")), Facts.Fact.words(state.getOrDefault("instrument", "harp"))));
        if (block.number("honey_level") >= 0) return tell(tells("level", block.name, say("honey"), block.number("honey_level"), 5));
        if (block.number("bites") >= 0) return tell(say("slices", 7 - block.number("bites")));
        if (block.number("charges") >= 0) return tell(tells("level", block.name, say("charges"), block.number("charges"), 4));
        if (block.number("level") >= 0 && path.matches("composter|.*cauldron")) return tell(tells("level", block.name, say("layers"), block.number("level"), path.equals("composter") ? 8 : 3));
        if (block.number("moisture") >= 0) return tell(tells(block.number("moisture") == 7 ? "wet" : "dry", block.name));
        for (String one : List.of("powered", "lit", "open")) if (state.containsKey(one) && (any || !has("facing|state|states"))) return tell(tells((state.get(one).equals("true") ? "yes." : "no.") + one, block.name));
        if (any && !has("state|states")) return null;
        List<Row> rows = new ArrayList<>();
        state.forEach((key, value) -> rows.add(new Row(Facts.Fact.words(key), Facts.Fact.words(value))));
        return tell(tells("state", block.name), rows);
    }

    private static final String[] NOTES = {"F♯", "G", "G♯", "A", "A♯", "B", "C", "C♯", "D", "D♯", "E", "F"};

    private static String note(int note) {
        return NOTES[Math.floorMod(note, 12)];
    }

    // ---------------------------------------------------------------- where and who

    private static String spot(Thing one) {
        return MathHelper.floor(one.x) + ", " + MathHelper.floor(one.y) + ", " + MathHelper.floor(one.z);
    }

    private String way(Thing one) {
        if (scene.me == null) return "";
        double right = one.x - scene.me.x, down = one.z - scene.me.z;
        return say("way." + Math.floorMod(Math.round(Math.toDegrees(Math.atan2(right, -down)) / 45), 8));
    }

    private @Nullable Answer around() {
        boolean near = has("(?:is|are) .*(?:near|close|nearby|far)") && !has("any\\w*|some\\w*|who|how many|there");
        if (near || has("how (?:far|close|near)|distance|blocks away|(?:in|out of) (?:range|reach)|can (?:he|she|it|they|i|that \\w+) (?:reach|hit)")) {
            Thing one = one(two -> two != scene.me);
            if (one == null) return tell(say("nothing"));
            if (!has("range|reach|hit")) return tell(one.far < 1.5F ? say("close", the(one)) : say(one.kind == Thing.Kind.BLOCK || one.seen && !one.invisible ? "far" : one.invisible ? "far_invisible" : "far_hidden", the(one), number(one.far)), List.of(new Row(say("direction"), way(one))));
            // Whoever can hit from there: they, or the one who asks.
            Thing by = has("can (?:he|she|it|they|that)|(?:his|her|their|its) reach") ? one : scene.me;
            float reach = by == null || by.reach <= 0 ? 3 : one.kind == Thing.Kind.BLOCK ? by.arm : by.reach, off = one.far - one.high / 2 - reach;
            return tell(off <= 0 ? say("in_reach", the(one)) : say("out_of_reach", the(one), number(off)));
        }
        if (has("coords?|coordinates|x ?y ?z|where|position|location|which (?:way|direction)|what direction") && !has("where (?:can|do|does) (?:i|you|it|they)")) {
            if (own() && !scene.photo) return null;
            Thing one = one(two -> true);
            return one == null ? tell(say("nothing")) : tell(say("spot", the(one), spot(one)), one == scene.me ? List.of() : List.of(new Row(say("direction"), way(one)), new Row(say("distance"), away(one))));
        }
        if (has("how (?:tall|high|big)")) {
            Thing one = one(two -> two.kind.lives());
            if (one != null) return tell(say("tall", the(one), number(one.high)));
        }
        boolean many = has("how many");
        if (many) {
            Thing named = named(one -> true);
            if (named != null && named.kind == Thing.Kind.BLOCK) {
                String id = named.id;
                int count = scene.count(one -> one.id.equals(id));
                about = named;
                return tell(count == 0 ? say("none") : say("at_least", count));
            }
            if (named != null && named.kind != Thing.Kind.PLAYER) {
                String id = named.id;
                List<Thing> all = scene.things.stream().filter(one -> one.seen && one.id.equals(id)).toList();
                about = named;
                if (named.stack != null && all.size() == 1 && named.stack.count > 1) return tell(say("in_view", named.stack.count));
                return tell(all.isEmpty() ? say("none") : say("in_view", all.size()), list(all));
            }
        }
        if (many || has("any(?:one|body)|some(?:one|body)|nearby|around|near me|close by|surround\\w*|any (?:other )?(?:players?|people|mobs?|monsters?|enemies|animals?)|who else|who is (?:here|there|in|near|close|behind|playing)|who are|everyone|everybody")) {
            boolean mobs = has("mobs?|monsters?|animals?|creatures?"), people = has("players?|people|who|any(?:one|body)|some(?:one|body)|every(?:one|body)|enemies|enemy|others");
            if (!mobs && !people) return null;
            boolean bad = has("monsters?");
            List<Thing> all = scene.things.stream().filter(one -> !one.self && one.kind == (mobs ? Thing.Kind.MOB : Thing.Kind.PLAYER) && (!bad || one.mood == Thing.Mood.HOSTILE) && (!scene.photo || one.seen)).sorted(Comparator.comparingDouble(one -> one.far)).toList();
            if (all.isEmpty()) return tell(say(mobs ? "no_mobs_near" : "no_players_near"));
            about = all.getFirst();
            return tell(all.size() == 1 ? say("far", the(about), number(about.far)) : say(mobs ? "mobs_near" : "players_near", all.size()), list(all));
        }
        return null;
    }

    // ---------------------------------------------------------------- what is that

    private static final String NOUNS = "thing|block|mob|item|animal|creature|monster|player|person|guy|dude|plant|flower|tree|ore|entity|stuff|one|painting|villager|horse|cat|dog|wolf|fish|bird|called|name|there|over there|right there|right here|here|over here|in front of me|in the middle|supposed to be|then|exactly|minecraft|in minecraft|in this game|here in this picture|in this picture|in this photo|in the photo|in the picture";

    private @Nullable Answer what() {
        boolean asks = plain.matches("(?:so |and |ok |okay |hey |now )?(?:what|who|which)(?: (?:kind|type|sort|breed|color|colour|species) of)?(?: (?:" + NOUNS + "))*(?: is| are| was)?(?: (?:that|this|these|those|it|he|she|they|him|her))?(?: (?:" + NOUNS + "|is|are))*") && has("that|this|these|those|it|he|she|they|him|her")
            || has("what am i (?:looking|pointing) at|identify|what is (?:the )?name|whats? the name|tell me about (?:that|this|it|him|her)|(?:do you know|can you tell) (?:me )?(?:what|who) (?:that|this|it|he|she) is|what (?:kind|type|sort|breed|color) (?:of|is)") && !has("used for|do with|does it do|made of|made from|good for|worth");
        Matcher is = Pattern.compile("^(?:is|are) (?:that|this|it|those|these) (?:a |an |the |some |my )?(.+)$").matcher(plain);
        boolean guess = is.find();
        String kind = guess ? is.group(1).matches("(?:real )?(?:player|person)") ? "player" : is.group(1).matches("mob|animal|monster") ? "mob" : null : null;
        if (guess) asks = kind != null || known(is.group(1)) != null || Registries.ENTITY_TYPE.stream().anyMatch(type -> has(Pattern.quote(type.getName().getString().toLowerCase(Locale.ROOT))));
        if (asks) {
            Thing one = named(two -> true);
            if (guess) one = picked != null ? picked : scene.at(0.5F, 0.5F);
            else if (picked != null && !has("player|mob|block")) one = picked;
            if (one == null) {
                Predicate<Thing> fits = has("block|ore|plant|flower|tree") ? two -> two.kind == Thing.Kind.BLOCK : has("player|person|guy|dude|who|he|she|him|her") ? two -> two.kind.lives() : has("mob|animal|creature|monster") ? two -> two.kind == Thing.Kind.MOB : has("item") ? two -> two.stack != null || two.main != null : two -> true;
                one = picked != null && fits.test(picked) ? picked : scene.at(0.5F, 0.5F);
                if (one == null || !fits.test(one)) one = near(fits);
            }
            about = one;
            if (one == null) return tell(say(has("player|who|he|she") ? "nobody" : "sky"));
            if (!guess) return tell(that(one), about(one));
            boolean yes = kind != null ? one.kind == (kind.equals("player") ? Thing.Kind.PLAYER : Thing.Kind.MOB) : Orders.alike(is.group(1), one.name) > 0.8 || fits(one.name) >= 1 || Orders.alike(is.group(1), one.title()) > 0.8;
            return tell(say(yes ? "yes" : "no", that(one)), about(one));
        }
        if (has("what (?:do|can|did|could) you see|describe|what is (?:in|on|happening|going on|around|here|there)|what am i seeing|look around|what is (?:everything|all this)|what do you see")) return all();
        return null;
    }

    /** What it is, in a sentence. */
    private static String that(Thing one) {
        return switch (one.kind) {
            case PLAYER -> say("that", Contacts.name(one.name));
            case BLOCK -> say("that", one.name);
            case ITEM -> say("that", one.stack == null ? one.name : some(one.stack));
            case MOB -> one.called != null ? say("that_called", one.called, a(one.name)) : one.job != null && !one.job.endsWith(":none") ? villager(one).replaceFirst("^The Villager is", say("that", "").strip()) : say("that", a(one.sort == null || one.name.toLowerCase(Locale.ROOT).contains(one.sort) ? one.name : Facts.Fact.words(one.sort) + " " + one.name));
            case OBJECT -> one.sort != null && I18n.hasTranslation(one.sort) ? say("painting", I18n.translate(one.sort)) : say("that", a(one.name));
        };
    }

    /** What's worth knowing about something at a glance. */
    private List<Row> about(Thing one) {
        List<Row> rows = new ArrayList<>();
        if (one.kind.lives() && one.health >= 0) rows.add(new Row(say("health_title"), say("of", hearts(one.health + one.extra), hearts(one.most))));
        if (one.kind.lives() && one.armor > 0) rows.add(new Row(say("armor"), number(one.armor)));
        if (one.main != null) rows.add(new Row(say("holding"), one.main.title()));
        if (one.stack != null && one.kind == Thing.Kind.OBJECT) rows.add(new Row(say("holding"), one.stack.title()));
        for (Thing.Aura aura : one.effects) if (rows.size() < 5) rows.add(row(aura));
        if (one.owner != null) rows.add(new Row(say("owner_title"), Contacts.name(one.owner)));
        if (one.kind == Thing.Kind.MOB && one.mood != null) rows.add(new Row(say("mood"), say("mood_" + one.mood.name().toLowerCase(Locale.ROOT))));
        BlockState block = one.block();
        if (block != null) {
            rows.add(new Row(say("hardness"), one.hard < 0 ? say("unbreakable") : number(one.hard)));
            Item best = one.hard < 0 ? null : Digging.best(block);
            if (best != null) {
                String kind = Registries.ITEM.getId(best).getPath().replaceFirst("^diamond_", "");
                Item least = kind.equals("shears") ? best : tool(GOODS.get(new int[]{0, 1, 3, 5}[Digging.least(block)]), kind);
                rows.add(new Row(say("tool"), least == null ? "" : least.getDefaultStack().getName().getString()));
            }
        }
        if (one.kind != Thing.Kind.BLOCK && one != scene.me) rows.add(new Row(say("distance"), away(one)));
        return rows;
    }

    /** Everything, in a few words. It's also what Siri says when nobody asks anything. */
    static Answer all(Scene scene) {
        return new Insight(scene, null, "").all();
    }

    private Answer all() {
        Map<String, Integer> count = new LinkedHashMap<>();
        scene.things.stream().filter(one -> one.seen && !one.self && (one.kind.lives() && !one.invisible || one.kind == Thing.Kind.ITEM)).sorted(Comparator.comparingInt((Thing one) -> one.kind.ordinal()).thenComparingDouble(one -> one.far)).forEach(one -> count.merge(one.kind == Thing.Kind.MOB && one.called == null ? one.name : the(one), 1, Integer::sum));
        List<String> names = new ArrayList<>();
        count.forEach((name, many) -> names.add(many > 1 ? many + " " + name + (name.endsWith("s") ? "" : "s") : name));
        // Then what most of the picture is made of.
        Map<Integer, Integer> much = new LinkedHashMap<>();
        for (int one : scene.cells) if (one >= 0) much.merge(one, 1, Integer::sum);
        much.entrySet().stream().sorted(Map.Entry.<Integer, Integer>comparingByValue().reversed()).limit(12).map(one -> scene.blocks.get(one.getKey()).name).distinct().limit(names.isEmpty() ? 3 : 2).forEach(names::add);
        String where = scene.biome == null ? "" : Thing.word("biome", scene.biome);
        if (names.isEmpty()) return tell(where.isEmpty() ? say("sky") : say("place", where));
        String all = names.size() == 1 ? names.getFirst() : names.size() == 2 ? say("and_two", names.getFirst(), names.getLast()) : say("and", String.join(", ", names.subList(0, Math.min(5, names.size() - 1))), names.get(Math.min(5, names.size() - 1)));
        return tell(where.isEmpty() ? all + "." : say("all", where, all));
    }

    // ---------------------------------------------------------------- for everybody else

    /** The question with names instead of "that block", for whoever can't see it. Somebody's name is never said to a website. */
    static String told(Scene scene, @Nullable Thing picked, String question, boolean outside) {
        Insight in = new Insight(scene, picked, question);
        boolean means = in.has("(?:that|this|these|those)(?: \\w+)?|him|her|them") || in.has("it") && !in.has("(?:time|day|date) is it|is it (?:going|raining|hot|cold|true|possible|ok|okay|late|day|night)|it (?:like|possible)");
        Thing one = in.named(two -> true);
        if (!means && one == null) return outside && in.game() && !Wiki.minecraft(question) ? question.strip().replaceFirst("[?.!]+$", "") + " Minecraft" : question;
        if (means) {
            Predicate<Thing> fits = in.has("him|her|them|player|guy|person") ? two -> two.kind == Thing.Kind.PLAYER : in.has("block|ore|plant|flower") ? two -> two.kind == Thing.Kind.BLOCK : in.has("mob|animal|monster") ? two -> two.kind == Thing.Kind.MOB : in.has("item") ? two -> two.stack != null : two -> true;
            Thing middle = one != null ? one : picked != null && fits.test(picked) ? picked : scene.at(0.5F, 0.5F);
            one = middle != null && fits.test(middle) ? middle : in.near(fits);
        }
        if (one == null) return question;
        String name = one.kind == Thing.Kind.PLAYER ? outside ? "a player" : one.name : one.name;
        String kinds = "block|mob|thing|item|animal|creature|monster|player|person|guy|dude|plant|flower|ore|entity|one|stuff|" + Pattern.quote(one.name.toLowerCase(Locale.ROOT));
        String told = question.strip().replaceFirst("(?i)\\b(?:that|this|these|those)(?: (?:" + kinds + "))?\\b", Matcher.quoteReplacement(name));
        if (told.equals(question.strip())) told = told.replaceFirst("(?i)\\b(?:him|her|them|it)\\b", Matcher.quoteReplacement(name));
        if (outside && one.kind == Thing.Kind.PLAYER) told = told.replaceAll("(?i)\\b" + Pattern.quote(one.name) + "\\b", "a player");
        return !outside || Wiki.minecraft(told) ? told : told.replaceFirst("[?.!]+$", "") + " Minecraft";
    }

    /** Whether something from the game is in it. */
    private boolean game() {
        return effect() != null || known(plain) != null || Stream.concat(Registries.ENTITY_TYPE.stream().map(one -> one.getName().getString()), Registries.ITEM.stream().map(one -> one.getName().getString())).anyMatch(name -> name.length() > 3 && fits(name) >= 1);
    }
}
