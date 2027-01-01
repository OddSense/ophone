package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The widgets with photos, people, and what somebody carries. */
final class PeopleWidgets {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG);

    private PeopleWidgets() {
    }

    // ---------------------------------------------------------------- photos

    /** Another one every hour, and the same one for all of that hour. */
    static void photo(Canvas c, Phone phone, boolean small, float x, float y, float wide, float high) {
        List<Path> all = phone.photos.pictures();
        if (all.isEmpty()) {
            Widgets.card(c, x, y, wide, high);
            Widgets.nothing(c, Canvas.Mark.IMAGE, "no_photos", x, y, wide, high);
            return;
        }
        long hour = System.currentTimeMillis() / 3_600_000;
        Path photo = all.get(new java.util.Random(hour * 31 + (small ? 1 : high > wide * 0.9F ? 3 : 2)).nextInt(all.size()));
        Photos.Shown shown = phone.photos.large(photo);
        if (shown == null) shown = phone.photos.small(photo);
        c.box(x, y, wide, high, Widgets.ROUND, Canvas.FILL);
        if (shown != null) PhotosPage.picture(c, shown, x, y, wide, high, Widgets.ROUND);
        if (!small) {
            LocalDateTime when = phone.photos.when(photo);
            c.fade(x, y + high - 13, wide, 13, Widgets.ROUND, 0x00000000, 0x80000000);
            c.bold(c.boldFit(DAY.format(when), 0.4F, wide - 7), x + 3.4F, y + high - 6.2F, 0.4F, Canvas.WHITE);
        }
        c.rim(x, y, wide, high, Widgets.ROUND, 0.6F);
        c.spot(x, y, wide, high, () -> phone.open(App.PHOTOS, "show:" + photo));
    }

    // ---------------------------------------------------------------- how much is left of things

    /** The phone, or something that wears out. */
    private record Left(@Nullable ItemStack item, float part) {
    }

    /**
     * On a real phone it's the watch and the earbuds next to the phone. In here, that's the tool in the hand, and the armor that's closest to falling
     * apart.
     */
    private static List<Left> left(Phone phone) {
        List<Left> all = new ArrayList<>(List.of(new Left(null, phone.look().charge / 100)));
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null) return all;
        List<Left> worn = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack one = player.getEquippedStack(slot);
            if (one.isEmpty() || !one.isDamageable()) continue;
            Left left = new Left(one, 1 - (float) one.getDamage() / one.getMaxDamage());
            if (slot == EquipmentSlot.MAINHAND) all.add(left);
            else worn.add(left);
        }
        worn.sort(Comparator.comparing(Left::part));
        all.addAll(worn);
        return all.subList(0, Math.min(4, all.size()));
    }

    static void batteries(Canvas c, Phone phone, boolean small, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        List<Left> all = left(phone);
        for (int i = 0; i < 4; i++) {
            float middleX = small ? x + wide * (i % 2 == 0 ? 0.275F : 0.725F) : x + 1 + (wide - 2) / 4 * (i + 0.5F), middleY = small ? y + high * (i < 2 ? 0.275F : 0.725F) : y + 11, radius = small ? 5 : 5.6F;
            if (i >= all.size()) {
                c.arc(middleX, middleY, radius, 1.15F, 0, 1, Canvas.FILL, Canvas.FILL);
                continue;
            }
            Left one = all.get(i);
            int color = one.part <= 0.2F ? Canvas.RED : Canvas.GREEN;
            int rest = Canvas.mix(color, Canvas.CARD, 0.72F);
            c.arc(middleX, middleY, radius, 1.15F, 0, 1, rest, rest);
            if (one.part > 0) c.arc(middleX, middleY, radius, 1.15F, 0, one.part, color, color);
            if (one.item == null) c.mark(Canvas.Mark.PHONE, middleX - 2.7F, middleY - 2.7F, 5.4F, Canvas.INK);
            else c.item(one.item, middleX - 2.7F, middleY - 2.7F, 5.4F);
            if (one.item == null && phone.battery.charging()) {
                c.disc(middleX, middleY - radius + 0.4F, 1.5F, Canvas.CARD);
                c.mark(Canvas.Mark.BOLT, middleX - 1.2F, middleY - radius - 0.8F, 2.4F, Canvas.GREEN);
            }
            // The one that's almost gone says so, instead of looking like nothing's wrong.
            if (!small) c.boldCentered((int) Math.ceil(one.part * 100) + "%", middleX, y + 20.6F, 0.42F, Canvas.INK);
        }
        c.spot(x, y, wide, high, () -> phone.open(App.SETTINGS, "battery"));
    }

    // ---------------------------------------------------------------- people

    /** The favorites, and then whoever was around last. */
    private static List<Contacts.Contact> people(Phone phone) {
        return phone.contacts.all().stream().sorted(Comparator.comparing((Contacts.Contact one) -> !one.favorite).thenComparing(one -> -one.seen)).limit(4).toList();
    }

    static void contact(Canvas c, Phone phone, float x, float y, float wide, float high) {
        List<Contacts.Contact> all = people(phone);
        // Without anybody else, it's their own card.
        Contacts.Contact who = all.isEmpty() ? phone.contacts.me() : all.getFirst();
        int color = phone.contacts.faces.color(who);
        c.fade(x, y, wide, high, Widgets.ROUND, Canvas.mix(color, Canvas.WHITE, 0.35F), Canvas.mix(color, Canvas.BLACK, 0.28F));
        phone.contacts.faces.portrait(c, who, x + wide / 2 - 8, y + 3.2F, 16);
        c.boldCentered(c.boldFit(who.title(), 0.42F, wide - 4), x + wide / 2, y + 21.8F, 0.42F, Canvas.WHITE);
        c.rim(x, y, wide, high, Widgets.ROUND, 0.6F);
        c.spot(x, y, wide, high, () -> phone.open(App.CONTACTS, all.isEmpty() ? "me" : ContactsPage.SHOW + who.name));
    }

    static void contacts(Canvas c, Phone phone, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        List<Contacts.Contact> all = people(phone);
        if (all.isEmpty()) {
            Widgets.nothing(c, Canvas.Mark.PEOPLE, "no_contacts", x, y, wide, high);
            return;
        }
        float step = (wide - 3) / all.size(), size = 11.6F;
        for (int i = 0; i < all.size(); i++) {
            Contacts.Contact one = all.get(i);
            float left = x + 1.5F + step * i, middle = left + step / 2;
            phone.contacts.faces.portrait(c, one, middle - size / 2, y + 5.4F, size);
            c.centered(c.fit(one.title(), 0.3F, step - 1), middle, y + 20, 0.3F, Canvas.INK);
            c.spot(left, y, step, high, () -> phone.open(App.CONTACTS, ContactsPage.SHOW + one.name));
        }
    }
}
