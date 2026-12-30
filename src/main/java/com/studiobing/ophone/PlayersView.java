package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/** Everybody with a phone, just like the address book: with a card for each of them, to write to them, call them, or make them a contact. */
final class PlayersView extends MessagesPage.View {
    private static final float SIDE = 4, BAR = Canvas.END - 13;
    private final ContactsView view;

    PlayersView(MessagesPage page) {
        super(page);
        view = new ContactsView(phone, phone.roster);
    }

    /** Whether there's a card with its own color at the top. */
    boolean colored() {
        return view.colored();
    }

    @Override
    void draw(Canvas c) {
        view.draw(c, () -> {
            c.back();
            view.list(c, Canvas.LIST, BAR - 1);
            int count = phone.roster.all().size();
            c.title(count < 2 ? Canvas.say("players") : Canvas.say("many_players", count), phone::back);
            c.fade(Canvas.X, BAR - 9, Canvas.WIDTH, Canvas.BOTTOM - BAR + 9, 0, Canvas.BACK & 0xFFFFFF, Canvas.BACK & 0xFFFFFF | 0xB8000000, Canvas.BACK & 0xFFFFFF | 0xF0000000);
            c.spot(Canvas.X, BAR, Canvas.WIDTH, Canvas.BOTTOM - BAR, () -> {
            });
            // Without that, it's only whoever is on the same server.
            boolean off = !phone.look().anywhere && phone.chats.far.able();
            if (off) c.link(Canvas.say("turn_on"), BAR - 9, () -> page.consent.ask(null));
            ContactsPage.bar(c, view.search, Canvas.X + SIDE, BAR, Canvas.WIDTH - 2 * SIDE, 11);
        });
    }

    // ---------------------------------------------------------------- everything else is the address book's

    @Override
    boolean back() {
        return view.back();
    }

    void closed() {
        view.closed();
    }

    @Override
    Field field() {
        return view.search;
    }

    @Override
    boolean typing() {
        return view.typing();
    }

    @Override
    void type(String text) {
        view.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        return view.key(input);
    }

    @Override
    boolean touches(Vector2f at) {
        return view.touches(at);
    }

    @Override
    void down(Vector2f at) {
        view.down(at);
    }

    @Override
    void drag(Vector2f at) {
        view.drag(at);
    }

    @Override
    void up(Vector2f at) {
        view.up(at);
    }

    @Override
    void across(Vector2f at, double right) {
        view.across(at, right);
    }

    @Override
    void slide(float by) {
        view.slide(by);
    }

    @Override
    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return view.sheet(from, down);
    }
}
