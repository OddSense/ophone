package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/** The address book as an app of its own. */
final class ContactsPage extends Page {
    private static final float SIDE = 4, BAR = Canvas.END - 13, HIGH = 11;
    /** Followed by whose card should be open. */
    static final String SHOW = "show:";
    private final ContactsView view;

    ContactsPage(Phone phone) {
        super(phone, App.CONTACTS);
        view = new ContactsView(phone);
    }

    @Override
    void start(String how) {
        if (how.equals("me")) view.jump(phone.contacts.me());
        else if (how.startsWith(SHOW)) view.jump(phone.contacts.anybody(how.substring(SHOW.length())));
    }

    @Override
    void closed() {
        view.closed();
    }

    @Override
    boolean pale() {
        return super.pale() && !view.colored();
    }

    @Override
    boolean paleBelow() {
        return super.pale();
    }

    @Override
    boolean back() {
        return view.back();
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
    @Nullable Sheet sheet(Vector2f from, float down) {
        return view.sheet(from, down);
    }

    @Override
    void draw(Canvas c) {
        view.draw(c, () -> {
            c.back();
            view.list(c, Canvas.LARGE, BAR - 1);
            c.large(Canvas.say("app.contacts"));
            c.titleButton(Canvas.Mark.PLUS, true, view::add);
            search(c);
        });
    }

    private void search(Canvas c) {
        c.fade(Canvas.X, BAR - 9, Canvas.WIDTH, Canvas.BOTTOM - BAR + 9, 0, Canvas.BACK & 0xFFFFFF, Canvas.BACK & 0xFFFFFF | 0xB8000000, Canvas.BACK & 0xFFFFFF | 0xF0000000);
        c.spot(Canvas.X, BAR, Canvas.WIDTH, Canvas.BOTTOM - BAR, () -> {
        });
        bar(c, view.search, Canvas.X + SIDE, BAR, Canvas.WIDTH - 2 * SIDE, HIGH);
    }

    /** Where it's written whom to look for. */
    static void bar(Canvas c, Field search, float x, float y, float wide, float high) {
        c.spot(x, y, wide, high, () -> search.focused = true);
        c.glass(x, y, wide, high, high / 2, Canvas.bar(false));
        c.mark(Canvas.Mark.SEARCH, x + 3.4F, y + high / 2 - 2.5F, 5, Canvas.SOFT);
        search.draw(c, x + 6, y, wide - 14, high, Canvas.say("search"), 0);
        if (search.text.isEmpty()) return;
        boolean lit = c.lit(c.spot(x + wide - 10, y, 10, high, () -> search.set("", false)));
        c.disc(x + wide - 5.6F, y + high / 2, 2.4F, lit ? Canvas.SOFT : Canvas.FAINT);
        c.mark(Canvas.Mark.CROSS, x + wide - 5.6F - 1.5F, y + high / 2 - 1.5F, 3, Canvas.BACK);
    }
}
