package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/** What an app shows. Places are in the phone's own pixels, on the glass below the status bar. */
abstract class Page {
    final Phone phone;
    final App app;
    /** For the lists that most pages are. */
    final Scroll scroll = new Scroll();

    Page(Phone phone, App app) {
        this.phone = phone;
        this.app = app;
    }

    /** A list that can be longer than the screen. */
    static final class Scroll {
        float at, most;

        void by(float amount) {
            at = Within.of(at + amount, 0, most);
        }

        /** @param length how long everything is, and how much of it fits */
        void fit(float length, float room) {
            most = Math.max(0, length - room);
            at = Within.of(at, 0, most);
        }
    }

    abstract void draw(Canvas c);

    void opened() {
    }

    /** The glass is wider or narrower than before, so whatever has been worked out for it is wrong now. */
    void fitted() {
    }

    /** Before every picture of the phone. @param pane what it has of the glass */
    void before(Pane pane) {
    }

    void closed() {
    }

    /** Right after it was opened by a button somewhere else that wants something from it, like a new timer. */
    void start(String how) {
    }

    /** Whether it stays as narrow as on a phone, in the middle of a screen that's as wide as two of them. */
    boolean narrow() {
        return false;
    }

    /** Whether what's behind all of it is there already. */
    boolean backed;
    /** How wide its part of the glass was the last time. */
    int had;

    /** What's behind all of it, on glass with a strip for the clock next to the page. @return whether there's more to see than one color that goes on there */
    boolean back(Canvas c) {
        return false;
    }

    /** Whether it's always dark, like the camera, whatever the phone's look is. */
    boolean night() {
        return false;
    }

    /** Whether the top of it is light, so the clock there has to be black. */
    boolean pale() {
        return !Canvas.isDark() && !night();
    }

    /** The same for its bottom, where the line to go home is. */
    boolean paleBelow() {
        return pale();
    }

    /** Draws it in the right look. */
    final void show(Canvas c) {
        // The wallpaper isn't under a page, so glass on one shows the page itself.
        var was = Canvas.behind;
        var moved = Canvas.along;
        var shine = Canvas.shine;
        Canvas.shine = null;
        try {
            Canvas.always(night() || Canvas.isDark(), () -> {
                Canvas.behind = Canvas.bare || !glassy ? null : phone.under(this);
                Canvas.along = c.paint.shift();
                Canvas.glassy = false;
                draw(c);
            });
            if (!Canvas.bare) glassy = Canvas.glassy;
        } finally {
            Canvas.behind = was;
            Canvas.along = moved;
            Canvas.shine = shine;
        }
    }

    /** Whether there's glass on it, so it has to be drawn once more for what's behind that. */
    private boolean glassy;

    /** Twenty times a second while it's open, also with the phone in the hand. */
    void tick() {
    }

    /** Goes one step back in the app. Without one, the home screen is next. */
    boolean back() {
        return false;
    }

    /** Whether dragging does something other than scrolling a list, so the page wants to know right when the finger comes down. */
    boolean touches(Vector2f at) {
        return false;
    }

    void down(Vector2f at) {
    }

    void drag(Vector2f at) {
    }

    void up(Vector2f at) {
    }

    /** The finger is gone without having pressed anything. */
    void lost() {
        up(new Vector2f(-999, -999));
    }

    /** Something that comes from below and stays with the finger. */
    interface Sheet {
        /** @param down how far the finger has gone since it came down */
        void move(float down);

        /** @param speed of the finger, down */
        void let(float speed);
    }

    /** What a finger that came down there and goes up or down takes along, if it isn't a list. */
    @Nullable Sheet sheet(Vector2f from, float down) {
        return null;
    }

    /** What moves something as high as this that's at the bottom, and tells where it's gone. */
    static Sheet sheet(Pull pull, float high, java.util.function.Consumer<Boolean> open) {
        pull.grab();
        return new Sheet() {
            @Override
            public void move(float down) {
                pull.by(-down / high);
            }

            @Override
            public void let(float speed) {
                open.accept(pull.let(-speed));
            }
        };
    }

    /** The mouse moves without a button. */
    void hover(Vector2f at) {
    }

    /** @param down in notches */
    void wheel(Vector2f at, double down) {
        slide((float) down * 14);
    }

    /** The wheel or the trackpad goes sideways. */
    void across(Vector2f at, double right) {
    }

    /** Moves a list, by the wheel or by the finger. */
    void slide(float by) {
        scroll.by(by);
    }

    /** Whether letters go to the page and not to the game. */
    boolean typing() {
        return false;
    }

    void type(String text) {
    }

    /** A letter while nothing's being written, so walking and everything else still works. */
    boolean hears(String text) {
        return false;
    }

    /** @return whether the key did something */
    boolean key(KeyInput input) {
        return false;
    }

    /** Whether every key is for the page, also the ones for walking, because it's something to play. */
    boolean plays() {
        return false;
    }

    // ---------------------------------------------------------------- something that fills the whole phone

    /** Whether it has all of the glass. */
    boolean full() {
        return false;
    }

    /** Whether the phone is turned for that. One that's open is wide enough already. */
    boolean sideways() {
        return false;
    }

    /** Whether that needs all of the glass, also what's kept free for the camera otherwise. */
    boolean whole() {
        return false;
    }

    /** Whether it moves all the time, so the game behind the phone can take it slow. */
    boolean film() {
        return false;
    }

    /** Whether a touch right at its bottom, where the line to go home is, is for the page. Moving up from there never is. */
    boolean below() {
        return false;
    }

    /** @return whether Escape does something in what's played, instead of putting the phone away */
    boolean escape() {
        return false;
    }

    /** Whether the mouse belongs to what's played, so nobody sees it. */
    boolean catches() {
        return false;
    }

    /** How far the mouse has moved then, in the measure of the window. */
    void moved(double right, double down) {
    }

    /**
     * A mouse button that isn't a finger, or any of them once the mouse belongs to the page.
     *
     * @param on where, or null once it does
     * @return whether it's for the page
     */
    boolean button(int button, boolean down, @Nullable Vector2f on, int with) {
        return false;
    }

    /** A key has come up again. */
    void released(KeyInput input) {
    }
}
