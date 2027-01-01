package com.studiobing.ophone;

import com.studiobing.ophone.mixin.FishingBobberEntityAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What goes on with the player: effects that end soon, flying, sleeping, fishing, and something that's about to break. */
final class Moments {
    private static final int SECOND = 20;
    /** An effect must have been there for that long to be missed, and is shown for its last moments. */
    static final int LASTED = 45 * SECOND, ENDS = 30 * SECOND;
    /** From when on something is nearly broken: that many uses, or that part of all of them. */
    private static final int USES = 10;
    private static final float WORN = 0.05F;
    private final Goings goings;

    Moments(Goings goings) {
        this.goings = goings;
    }

    void leave() {
        effects.clear();
        worn.clear();
        flies = casts = slept = 0;
        ready = 0;
        before = null;
        bites = skips = false;
    }

    void tick(MinecraftClient client) {
        ClientPlayerEntity me = client.player;
        effects(me);
        flight(me);
        sleep(client);
        fishing(me);
        if (me.age % 5 == 0) wear(me);
    }

    // ---------------------------------------------------------------- effects

    /** The most that each of them had, since it's there. */
    private final Map<RegistryEntry<StatusEffect>, Integer> effects = new HashMap<>();

    private void effects(ClientPlayerEntity me) {
        Going live = goings.of(Goings.Kind.EFFECT);
        List<StatusEffectInstance> ending = new ArrayList<>();
        for (StatusEffectInstance one : me.getStatusEffects()) {
            // Beacons and the like renew theirs all the time, and nobody misses poison.
            if (one.isInfinite() || one.isAmbient() || !one.shouldShowIcon() || one.getEffectType().value().getCategory() == StatusEffectCategory.HARMFUL) continue;
            int most = effects.merge(one.getEffectType(), one.getDuration(), Math::max);
            if (most >= LASTED && one.getDuration() <= ENDS) ending.add(one);
        }
        for (var kind : List.copyOf(effects.keySet())) {
            if (me.hasStatusEffect(kind)) continue;
            // Milk and dying end all of them, which everybody notices.
            boolean ran = live.rows.stream().anyMatch(row -> row.title().equals(name(kind)) && row.part() < 0.1F);
            effects.remove(kind);
            if (ran && me.isAlive()) goings.post(Goings.Kind.EFFECT, kind.getIdAsString(), name(kind), Canvas.say("goings.ran_out"), null);
        }
        ending.sort(java.util.Comparator.comparingInt(StatusEffectInstance::getDuration));
        live.rows = ending.stream().limit(3).map(one -> {
            Identifier sprite = InGameHud.getEffectTexture(one.getEffectType());
            return new Going.Row(Goings.Kind.EFFECT.mark, light(one.getEffectType().value().getColor()), null, sprite.withPath(path -> "textures/" + path + ".png"), name(one.getEffectType()), Canvas.say("goings.ends"),
                Clock.left(one.getDuration() * 50L), "", Math.min(1, (float) one.getDuration() / ENDS));
        }).toList();
    }

    private static String name(RegistryEntry<StatusEffect> kind) {
        return kind.value().getName().getString();
    }

    /** Its own color, but bright enough for something black. */
    private static int light(int color) {
        int most = Math.max(color >> 16 & 255, Math.max(color >> 8 & 255, color & 255));
        return Canvas.mix(0xFF000000 | color, Canvas.WHITE, most < 200 ? 0.45F : 0.2F);
    }

    // ---------------------------------------------------------------- flying

    private int flies;
    private double far, fastest, speed;
    private @Nullable Vec3d before;
    private boolean warned;

    /** How many times something can still be used. */
    static int uses(ItemStack stack) {
        return stack.getMaxDamage() - stack.getDamage();
    }

    private static int unbreaking(ItemStack stack) {
        for (var one : stack.getEnchantments().getEnchantmentEntries()) if (one.getKey().matchesKey(Enchantments.UNBREAKING)) return one.getIntValue();
        return 0;
    }

    /** For how many seconds they still carry. They lose one use each second, and unbreaking saves most of those. */
    static int carries(ItemStack wings) {
        return Math.max(0, uses(wings) - 1) * (unbreaking(wings) + 1);
    }

    private void flight(ClientPlayerEntity me) {
        Going live = goings.of(Goings.Kind.FLIGHT);
        // On the ground it's over, even if the server hasn't said so yet.
        if (!me.isGliding() || me.isOnGround()) {
            live.rows = List.of();
            // A short hop isn't worth a line.
            if (flies > 60 * SECOND) goings.post(Goings.Kind.FLIGHT, "flight", Canvas.say("goings.landed"), Canvas.say("goings.flown", String.format("%,d", Math.round(far)), Clock.length(flies * 50L)), null);
            flies = 0;
            before = null;
            return;
        }
        if (flies++ == 0) {
            far = fastest = speed = 0;
            warned = false;
        }
        Vec3d now = me.getEntityPos();
        if (before != null) {
            double by = now.distanceTo(before);
            // Being teleported isn't flying.
            if (by < 20) {
                far += by;
                speed += (by * SECOND - speed) * 0.15;
                fastest = Math.max(fastest, speed);
            }
        }
        before = now;
        if (flies < SECOND) return;
        ItemStack wings = me.getEquippedStack(EquipmentSlot.CHEST);
        boolean breaks = wings.isDamageable();
        int left = breaks ? carries(wings) : 0;
        Goings.Kind kind = Goings.Kind.FLIGHT;
        boolean soon = breaks && left < 60;
        if (soon && !warned) {
            warned = true;
            goings.post(kind, "wings", wings.isEmpty() ? kind.title() : wings.getName().getString(), Canvas.say("goings.breaks_in", left), null);
        }
        String high = Canvas.say("goings.high", me.getBlockY());
        live.rows = List.of(new Going.Row(kind.mark, soon ? 0xFFFF453A : kind.color, wings.isEmpty() ? null : wings.copyWithCount(1), null, high, breaks ? Canvas.say("goings.carries", Clock.length(left * 1000L)) : "",
            String.valueOf(Math.round(speed)), Canvas.say("goings.speed"), breaks ? (float) uses(wings) / wings.getMaxDamage() : -1));
    }

    // ---------------------------------------------------------------- sleeping

    private int slept, sleeping, needed;
    private boolean skips;
    private long ready;

    /** The game says how many are in bed whenever that changes, but only above the hotbar and with more than one player. */
    void told(Text text) {
        if (!(text.getContent() instanceof TranslatableTextContent said)) return;
        if (said.getKey().equals("sleep.players_sleeping") && said.getArgs().length == 2) {
            sleeping = number(said.getArgs()[0]);
            needed = number(said.getArgs()[1]);
            slept = sleeping > 0 ? 180 * SECOND : 0;
            skips = false;
        } else if (said.getKey().equals("sleep.skipping_night")) {
            slept = 15 * SECOND;
            skips = true;
        }
    }

    private static int number(Object of) {
        try {
            return of instanceof Number number ? number.intValue() : Integer.parseInt(of instanceof Text text ? text.getString() : String.valueOf(of));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void sleep(MinecraftClient client) {
        Going live = goings.of(Goings.Kind.SLEEP);
        long time = client.world.getTimeOfDay();
        boolean morning = ready != 0 && time % 24000 < 2000 && time - ready > 2 * SECOND;
        ready = time;
        if (slept == 0) {
            live.rows = List.of();
            return;
        }
        slept--;
        if (morning) {
            slept = 0;
            goings.post(Goings.Kind.SLEEP, "sleep", Canvas.say("goings.morning"), Canvas.say("shazam.day", time / 24000 + 1), null);
        }
        Goings.Kind kind = Goings.Kind.SLEEP;
        live.rows = slept == 0 ? List.of() : List.of(new Going.Row(kind.mark, kind.color, kind.title(), Canvas.say(skips ? "goings.skips" : "goings.sleepers"), skips ? "" : sleeping + "/" + needed,
            skips || needed == 0 ? -1 : Math.min(1, (float) sleeping / needed)));
    }

    // ---------------------------------------------------------------- fishing

    private int casts;
    private boolean bites;

    private void fishing(ClientPlayerEntity me) {
        Going live = goings.of(Goings.Kind.FISHING);
        FishingBobberEntity line = me.fishHook;
        if (line == null || line.isRemoved()) {
            live.rows = List.of();
            casts = 0;
            bites = false;
            return;
        }
        casts++;
        Goings.Kind kind = Goings.Kind.FISHING;
        boolean now = ((FishingBobberEntityAccessor) line).ophone$bites();
        if (now && !bites && goings.shows(kind)) goings.phone.island.tell(kind.mark, kind.color, Canvas.say("goings.bite"));
        bites = now;
        if (casts < SECOND) return;
        live.rows = List.of(new Going.Row(kind.mark, now ? 0xFF30D158 : kind.color, new ItemStack(Items.FISHING_ROD), null, kind.title(), Canvas.say(now ? "goings.bites" : "goings.waits"), Clock.length(casts * 50L), "", -1));
    }

    // ---------------------------------------------------------------- what's nearly broken

    /** When there was last a word about each kind, as nobody wants to hear it with every swing. */
    private final Map<Item, Long> worn = new HashMap<>();
    private static final long AGAIN = 10 * 60_000;

    /** From when on it's worth a word. */
    static boolean worn(ItemStack stack) {
        return stack.isDamageable() && uses(stack) <= Math.max(USES, stack.getMaxDamage() * WORN) && uses(stack) < stack.getMaxDamage() / 2;
    }

    private void wear(ClientPlayerEntity me) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = me.getEquippedStack(slot);
            // Wings that carry somebody say it themselves.
            if (!worn(stack) || slot == EquipmentSlot.CHEST && me.isGliding()) continue;
            Long last = worn.get(stack.getItem());
            long now = System.currentTimeMillis();
            if (last != null && now - last < AGAIN) continue;
            worn.put(stack.getItem(), now);
            Goings.Kind kind = Goings.Kind.WEAR;
            String name = stack.getName().getString();
            int left = uses(stack);
            goings.post(kind, slot.getName(), name, Canvas.say(left == 1 ? "goings.use" : "goings.uses", left), null);
        }
    }
}
