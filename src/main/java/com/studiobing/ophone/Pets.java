package com.studiobing.ophone;

import com.studiobing.ophone.mixin.MobEntityAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.HappyGhastEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Everything this player has tamed in the world they're in, and where each was last. The game only knows what's near, so it's written down whenever one of
 * them is. Who a wolf, a cat or a parrot belongs to is something the game tells every player. For horses it doesn't, so the ones this player has ridden
 * count.
 */
final class Pets {
    static final class Pet {
        UUID uuid = new UUID(0, 0);
        /** What the game calls its kind, like minecraft:wolf, and which one of those it is, if that's worth a word. */
        String kind = "";
        @Nullable String sort, called;
        /** The picture it's made of, and the color of its collar, or 0 without one. */
        @Nullable String face;
        int collar;
        boolean baby;
        double x, y, z;
        String world = "";
        long seen;
        float health = -1, most;
        boolean sits, dead;
        /** What the game said when it died, without its name. */
        @Nullable String end;
        /** Whether there's a notification once it's found. */
        boolean tells;
        private transient @Nullable Entity there;
        /** A parrot on a shoulder isn't in the world anymore. */
        private transient boolean carried;
        private transient int mourned;

        /** Whether it's where it can be seen right now. */
        boolean here() {
            return carried || there != null;
        }

        boolean carried() {
            return carried;
        }

        double nowX() {
            return there == null ? x : there.getX();
        }

        double nowY() {
            return there == null ? y : there.getY();
        }

        double nowZ() {
            return there == null ? z : there.getZ();
        }

        String title() {
            return called == null ? what() : called;
        }

        /** As in Black Cat. */
        String what() {
            String name = Thing.word("entity", kind);
            return sort == null ? name : Facts.Fact.words(sort.replace(' ', '_')) + " " + name;
        }

        /** What Siri can call it: a dog is a wolf that belongs to somebody. */
        boolean is(String word) {
            return switch (word) {
                case "pet", "animal" -> true;
                case "dog", "puppy", "wolf", "doggo" -> kind.equals("minecraft:wolf");
                case "kitten", "kitty", "cat" -> kind.equals("minecraft:cat");
                case "bird" -> kind.equals("minecraft:parrot");
                case "ghast" -> kind.equals("minecraft:happy_ghast");
                default -> Thing.word("entity", kind).equalsIgnoreCase(word);
            };
        }

        Places.Place place() {
            return new Places.Place(title(), world, (int) Math.floor(nowX()), (int) Math.floor(nowZ()), (int) Math.floor(nowY()));
        }
    }

    private static final class Saved {
        List<Pet> pets = new ArrayList<>();
        /** Taken off the list by the player, so they don't come back by themselves. */
        Set<String> removed = new HashSet<>();
    }

    /** What makes one be heard, which a test doesn't want. */
    interface Caller {
        void call(Entity pet);
    }

    private static final int LOOK = 5, CLOSELY = 100, SAVE = 20 * 60, MOST = 300, CALLS = 5, PAUSE = 24;
    /** How long it can be gone before it's news that it's there again, and how long a parrot takes from the ground to a shoulder. */
    private static final long GONE = 5000, HOP = 3000;
    private final Phone phone;
    Caller caller = Pets::call;
    private Saved saved = new Saved();
    private @Nullable Path file;
    private boolean changed;
    private int ticks;
    private @Nullable Entity rode;
    private @Nullable Pet calling;
    private int calls;

    Pets(Phone phone) {
        this.phone = phone;
    }

    void enter(@Nullable Path world) {
        save();
        saved = new Saved();
        rode = null;
        calling = null;
        file = world == null ? null : world.resolve("pets.json");
        Saved read = file == null ? null : Kept.read(file, Saved.class);
        if (read == null) return;
        if (read.pets != null) for (Pet one : read.pets) if (one != null && one.uuid != null && one.kind != null && one.world != null && Double.isFinite(one.x + one.y + one.z)) saved.pets.add(one);
        if (read.removed != null) saved.removed = new HashSet<>(read.removed);
    }

    private void save() {
        if (changed && file != null) Kept.write(file, saved);
        changed = false;
    }

    /** The ones that are alive first, by their names. */
    List<Pet> all() {
        return saved.pets.stream().sorted(Comparator.comparing((Pet one) -> one.dead).thenComparing(Pet::title, String.CASE_INSENSITIVE_ORDER).thenComparing(one -> one.uuid)).toList();
    }

    @Nullable Pet of(UUID uuid) {
        for (Pet one : saved.pets) if (one.uuid.equals(uuid)) return one;
        return null;
    }

    void remove(Pet pet) {
        saved.pets.remove(pet);
        saved.removed.add(pet.uuid.toString());
        changed = true;
    }

    void tells(Pet pet, boolean on) {
        pet.tells = on;
        changed = true;
    }

    // ---------------------------------------------------------------- looking around

    void tick(MinecraftClient client) {
        ticks++;
        sounds();
        ClientPlayerEntity player = client.player;
        if (file == null || player == null || client.world == null) {
            for (Pet one : saved.pets) one.there = null;
            return;
        }
        for (Pet one : saved.pets) if (one.dead && one.mourned > 0 && --one.mourned == 0) mourn(one);
        if (ticks % LOOK == 0) look(client.world, player);
        if (ticks % SAVE == 0) save();
    }

    private void look(ClientWorld world, ClientPlayerEntity player) {
        for (Pet one : saved.pets) if (one.there != null && (one.there.isRemoved() || one.there.getEntityWorld() != world)) one.there = null;
        Entity ride = player.getVehicle();
        boolean mounts = ride != null && ride != rode;
        rode = ride;
        for (Entity one : world.getEntities()) {
            if (!(one instanceof MobEntity animal)) continue;
            Pet pet = null;
            if (animal instanceof TameableEntity tame) {
                var owner = tame.getOwnerReference();
                if (owner == null || !owner.getUuid().equals(player.getUuid())) continue;
            } else {
                pet = of(animal.getUuid());
                if (pet == null && !(animal == ride && (animal instanceof HappyGhastEntity || animal instanceof AbstractHorseEntity horse && horse.isTame()))) continue;
                if (mounts && animal == ride) saved.removed.remove(animal.getUuidAsString());
            }
            if (pet == null) pet = of(animal.getUuid());
            if (pet == null) {
                if (saved.removed.contains(animal.getUuidAsString()) || animal.isDead()) continue;
                pet = new Pet();
                pet.uuid = animal.getUuid();
                pet.kind = Registries.ENTITY_TYPE.getId(animal.getType()).toString();
                add(pet);
            }
            sees(pet, animal, world);
        }
        carries(player, world);
    }

    private void add(Pet pet) {
        saved.pets.add(pet);
        // The ones that have been gone for the longest time make room.
        if (saved.pets.size() > MOST) saved.pets.stream().min(Comparator.comparing((Pet one) -> !one.dead).thenComparing(one -> one.seen == 0 ? Long.MAX_VALUE : one.seen)).ifPresent(saved.pets::remove);
        changed = true;
    }

    private void sees(Pet pet, MobEntity animal, ClientWorld world) {
        long now = System.currentTimeMillis();
        boolean fresh = pet.there != animal, back = !pet.here() && now - pet.seen > GONE;
        pet.there = animal;
        pet.carried = false;
        pet.x = animal.getX();
        pet.y = animal.getY();
        pet.z = animal.getZ();
        pet.world = Atlas.name(world);
        pet.seen = now;
        pet.health = animal.getHealth();
        pet.most = animal.getMaxHealth();
        pet.sits = animal instanceof TameableEntity tame && tame.isInSittingPose();
        changed = true;
        if (fresh || ticks % CLOSELY == 0) {
            pet.called = animal.getCustomName() == null ? null : Thing.clean(animal.getCustomName());
            if (pet.called != null && pet.called.isBlank()) pet.called = null;
            pet.sort = Thing.sort(animal);
            pet.baby = animal.isBaby();
            pet.collar = animal instanceof WolfEntity wolf ? wolf.getCollarColor().getEntityColor() : animal instanceof CatEntity cat ? cat.getCollarColor().getEntityColor() : 0;
            String face = face(animal);
            // One that's angry looks different, but not for long.
            if (face != null && (pet.face == null || !face.contains("angry"))) pet.face = face;
        }
        if (animal.isDead()) {
            if (!pet.dead) died(pet, null);
            return;
        }
        pet.dead = false;
        pet.end = null;
        pet.mourned = 0;
        if (!pet.tells || !back) return;
        pet.tells = false;
        phone.notices.post(App.FINDMY, "pet " + pet.uuid, pet.title(), Canvas.say("find.found"), () -> phone.open(App.FINDMY, "pet:" + pet.uuid));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static @Nullable String face(LivingEntity one) {
        try {
            var all = MinecraftClient.getInstance().getEntityRenderDispatcher();
            return all.getRenderer(one) instanceof LivingEntityRenderer renderer && all.getAndUpdateRenderState(one, 1) instanceof net.minecraft.client.render.entity.state.LivingEntityRenderState state
                ? renderer.getTexture(state).toString() : null;
        } catch (RuntimeException e) {
            // One from another mod can do anything there.
            return null;
        }
    }

    /** Parrots go along on both shoulders, and only what they look like is known then. */
    private void carries(ClientPlayerEntity player, ClientWorld world) {
        List<ParrotEntity.Variant> on = new ArrayList<>(2);
        player.getLeftShoulderParrotVariant().ifPresent(on::add);
        player.getRightShoulderParrotVariant().ifPresent(on::add);
        long now = System.currentTimeMillis();
        for (Pet pet : saved.pets) if (pet.carried && !on.remove(variant(pet))) pet.carried = false;
        for (ParrotEntity.Variant one : on) {
            Pet best = null;
            for (Pet pet : saved.pets) {
                if (pet.dead || pet.carried || pet.there != null || variant(pet) != one || !pet.world.equals(Atlas.name(world))) continue;
                boolean near = now - pet.seen < HOP && Math.hypot(pet.x - player.getX(), pet.z - player.getZ()) < 8;
                if (near && (best == null || pet.seen > best.seen)) best = pet;
            }
            if (best != null) best.carried = true;
        }
        for (Pet pet : saved.pets) {
            if (!pet.carried) continue;
            pet.x = player.getX();
            pet.y = player.getY();
            pet.z = player.getZ();
            pet.world = Atlas.name(world);
            pet.seen = now;
            pet.sits = false;
        }
    }

    private static ParrotEntity.@Nullable Variant variant(Pet pet) {
        if (!pet.kind.equals("minecraft:parrot") || pet.sort == null) return null;
        for (ParrotEntity.Variant one : ParrotEntity.Variant.values()) if (one.asString().equals(pet.sort.replace(' ', '_'))) return one;
        return null;
    }

    // ---------------------------------------------------------------- when one dies

    /** Owners are told what happened to their pet wherever they are, and the name in that message knows which one it is. */
    void hears(Text message) {
        if (!(message.getContent() instanceof TranslatableTextContent said) || !said.getKey().startsWith("death.") || said.getArgs().length == 0) return;
        if (!(said.getArgs()[0] instanceof Text name)) return;
        String all = Thing.clean(message), called = Thing.clean(name), number = name.getStyle().getInsertion();
        Pet pet = null;
        if (number != null) {
            for (Pet one : saved.pets) if (one.uuid.toString().equals(number)) pet = one;
        } else {
            // Some servers write their messages themselves. A name that only one of them has is good enough then.
            List<Pet> same = saved.pets.stream().filter(one -> one.title().equals(called) || one.called == null && Thing.word("entity", one.kind).equals(called)).toList();
            if (same.size() == 1) pet = same.getFirst();
        }
        if (pet == null) return;
        String end = all.startsWith(called + " ") ? all.substring(called.length() + 1) : all;
        died(pet, end.isEmpty() ? null : Character.toUpperCase(end.charAt(0)) + end.substring(1));
    }

    private void died(Pet pet, @Nullable String end) {
        if (!pet.dead) {
            pet.dead = true;
            pet.tells = false;
            pet.carried = false;
            pet.seen = System.currentTimeMillis();
            pet.health = 0;
            // What happened comes at about the same time, before or after.
            pet.mourned = 10;
        }
        if (end != null) pet.end = end;
        changed = true;
    }

    private void mourn(Pet pet) {
        phone.notices.post(App.FINDMY, "pet " + pet.uuid, pet.title(), pet.end == null ? Canvas.say("find.died") : pet.end, () -> phone.open(App.FINDMY, "pet:" + pet.uuid));
    }

    // ---------------------------------------------------------------- hearing them

    /** Only one that's near can be heard. Asking again stops it. */
    void play(Pet pet) {
        boolean same = calling == pet;
        calling = same || pet.there == null ? null : pet;
        calls = 0;
    }

    boolean plays(Pet pet) {
        return calling == pet;
    }

    private void sounds() {
        if (calling == null) return;
        if (calling.there == null || calling.dead || calls >= CALLS * PAUSE) calling = null;
        else if (calls++ % PAUSE == 0) caller.call(calling.there);
    }

    private static void call(Entity pet) {
        if (!(MinecraftClient.getInstance().world instanceof ClientWorld world)) return;
        SoundEvent sound = pet instanceof MobEntity animal ? ((MobEntityAccessor) animal).ophone$sound() : null;
        // Louder than usual, which is how the game makes something heard from farther away.
        world.playSoundClient(pet.getX(), pet.getEyeY(), pet.getZ(), sound == null ? SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP : sound, SoundCategory.NEUTRAL, 4, 1, false);
    }
}
