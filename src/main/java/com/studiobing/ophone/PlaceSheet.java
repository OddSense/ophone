package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Shares a place from the map: with somebody there has just been a conversation with, with anybody else in Messages, or as words for the clipboard. */
final class PlaceSheet {
    private static final int PEOPLE = 4;
    private static final float FACE = 11, ROW = 22;
    private final Phone phone;
    private final Pull pull = new Pull();
    private @Nullable Pin pin;
    private List<String> people = List.of();
    private boolean open;

    PlaceSheet(Phone phone) {
        this.phone = phone;
    }

    void open(Pin pin) {
        this.pin = pin;
        Set<String> names = new LinkedHashSet<>();
        for (Chats.Talk talk : phone.chats.all()) if (!talk.everyone() && !talk.stranger() && (talk.group == null || !talk.group.left)) names.add(talk.name);
        for (Contacts.Contact one : phone.contacts.all()) names.add(one.name);
        names.removeIf(phone.contacts::blocks);
        people = new ArrayList<>(names).subList(0, Math.min(PEOPLE, names.size()));
        open = true;
    }

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    boolean back() {
        boolean was = open;
        open = false;
        return was;
    }

    private float high() {
        return people.isEmpty() ? 68 : 68 + ROW;
    }

    Page.@Nullable Sheet sheet(float down) {
        return down < 0 ? null : Page.sheet(pull, high(), still -> open = still);
    }

    private void act(Runnable what) {
        open = false;
        what.run();
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        Pin place = pin;
        if (place == null) return;
        float high = high(), top = Canvas.BOTTOM - high;
        Sharing.sheet(c, pull.part, high, this::close, () -> {
            Glimpse.draw(c, phone.atlas, place, Canvas.X + 5, top + 6, 11, 11, 2, 0.4F, 7.5F);
            MapsPage.pin(c, Canvas.X + 10.5F, top + 13.5F, 0.62F, Canvas.RED);
            Sharing.head(c, top, place.title(), place.at(), this::close);
            float y = top + 21, wide = (Canvas.WIDTH - 6) / PEOPLE;
            for (int i = 0; i < people.size(); i++) {
                String name = people.get(i);
                float x = Canvas.X + 3 + i * wide, middle = x + wide / 2;
                boolean lit = c.lit(c.spot(x, y, wide, 19, () -> act(() -> phone.share(place, name))));
                MessagesPage.avatar(c, name, middle - FACE / 2, y + 1, FACE);
                if (lit) c.disc(middle, y + 1 + FACE / 2, FACE / 2, 0x26FFFFFF);
                c.centered(c.fit(MessagesPage.title(name), 0.32F, wide - 1), middle, y + 13.8F, 0.32F, Canvas.INK);
            }
            if (!people.isEmpty()) y += ROW;
            c.rect(Canvas.X, y - 1.5F, Canvas.WIDTH, 0.2F, Canvas.LINE);
            Sharing.app(c, App.MESSAGES, Canvas.X + 3 + wide / 2, y + 1.5F, () -> act(() -> phone.share(place, null)));
            y += ROW;
            c.rect(Canvas.X, y - 0.5F, Canvas.WIDTH, 0.2F, Canvas.LINE);
            Sharing.card(c, List.of(new Sharing.Row(Canvas.Mark.COPY, Canvas.say("copy"), () -> act(() -> MinecraftClient.getInstance().keyboard.setClipboard(place.text())))), y + 3);
        });
    }
}
