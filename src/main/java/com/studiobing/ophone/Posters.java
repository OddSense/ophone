package com.studiobing.ophone;

import java.util.List;

/**
 * All of the player's lock screens. The one that's in use is where it has always been, in the look and the settings, so everything else that changes it
 * never has to know that there are more. Here it's only put away when another one takes its place.
 */
final class Posters {
    static final int MOST = 12;
    private final Phone phone;
    private boolean focused;
    /** The one from before Focus came on, or -1. */
    private int before = -1;

    Posters(Phone phone) {
        this.phone = phone;
    }

    private Look look() {
        return phone.look();
    }

    /** The one that's in use, as it is right now. */
    Poster now() {
        Look look = look();
        Poster now = new Poster();
        now.wallpaper = phone.settings.wallpaper();
        now.line = look.line;
        now.dial = look.dial;
        now.widgets = look.widgets;
        now.left = look.noLeft ? null : look.left;
        now.right = look.noRight ? null : look.right;
        now.deep = look.deep;
        now.focus = look.posters.size() > look.poster && look.posters.get(look.poster).focus;
        return now;
    }

    List<Poster> all() {
        Look look = look();
        if (look.posters.isEmpty()) look.posters.add(now().copy());
        look.poster = Within.of(look.poster, 0, look.posters.size() - 1);
        look.posters.set(look.poster, now().copy());
        return look.posters;
    }

    int at() {
        return look().poster;
    }

    /** Everything as it is on that one. */
    void wear(Poster what) {
        Look look = look();
        phone.settings.wallpaper(what.wallpaper);
        look.line = what.line;
        look.dial = what.dial.copy();
        look.widgets = new java.util.ArrayList<>(what.widgets);
        look.noLeft = what.left == null;
        look.noRight = what.right == null;
        if (what.left != null) look.left = what.left;
        if (what.right != null) look.right = what.right;
        look.deep = what.deep;
        if (look.posters.size() > look.poster) look.posters.set(look.poster, what.copy());
        phone.settings.changed();
    }

    /** Another one. */
    void use(int which) {
        List<Poster> all = all();
        if (which < 0 || which >= all.size() || which == at()) return;
        Poster from = all.get(at()), to = all.get(which);
        look().poster = which;
        wear(to);
        // Whoever changes to the one of Focus wants it on, and off with any other.
        if (to.focus != from.focus && phone.settings.quiet() != to.focus) {
            focused = to.focus;
            before = -1;
            phone.settings.quiet(to.focus);
        }
    }

    /** @return where it is now, or -1 if there are too many */
    int add(String wallpaper) {
        List<Poster> all = all();
        if (all.size() >= MOST) return -1;
        Poster next = new Poster();
        next.wallpaper = wallpaper;
        all.add(next);
        use(all.size() - 1);
        return all.size() - 1;
    }

    /** The last one always stays. */
    void remove(int which) {
        List<Poster> all = all();
        if (all.size() < 2 || which < 0 || which >= all.size()) return;
        if (which == at()) use(which == 0 ? 1 : which - 1);
        all.remove(which);
        if (look().poster > which) look().poster--;
        before = -1;
        phone.settings.changed();
    }

    /** There's one for Focus at most. */
    void focus(int which, boolean on) {
        List<Poster> all = all();
        for (int i = 0; i < all.size(); i++) all.get(i).focus = on && i == which;
        phone.settings.changed();
    }

    /** Again and again: Focus brings its own lock screen, and takes it away again. */
    void tick() {
        boolean now = phone.settings.quiet();
        if (now == focused) return;
        focused = now;
        List<Poster> all = look().posters;
        if (now) {
            for (int i = 0; i < all.size(); i++) {
                if (!all.get(i).focus || i == at()) continue;
                int was = at();
                use(i);
                before = was;
                return;
            }
            return;
        }
        if (before >= 0 && before < all.size() && all().get(at()).focus) use(before);
        before = -1;
    }
}
