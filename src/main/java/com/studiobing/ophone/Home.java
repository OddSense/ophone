package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The home screen: pages of apps, folders, and widgets, the apps at the bottom, and the App Library after the last page. Holding makes everything
 * shake, and then it can be moved, removed, and put together.
 */
final class Home {
    /** From one icon to the next, and how much larger everything is than on a narrow phone. All of it is measured on real ones. */
    static float STEP, ROW, BIG;
    static final float BAR = 2.3F;
    /** How many pages are next to each other, and how far it is from one to the next. */
    static int SHOWN;
    private static float SPAN;
    /** What's usually at the bottom is on the right, like on everything that opens. */
    private static boolean SIDE;
    /** Large ones have no names below them, and keep their middle. */
    static float ICON, LEFT, FIRST, DOCK;
    /** The middle of the first icon, of the first one on a page that's on the right, and of a page. */
    private static float FIRST_X, SECOND_X, FIRST_Y, MIDDLE;
    /** The middle of what's always there, and the glass below it. */
    private static float DOCK_X, DOCK_Y, DOCK_ICON, DOCK_STEP, DOCK_TOP;
    /** How far a widget goes over the icons around it. */
    private static float MORE;
    /** Where it shows which page it is. */
    private static float DOTS_X, DOTS_Y;

    static void measure(boolean large) {
        float glass = Canvas.WIDTH, icon = 11.6F;
        SIDE = glass > 105;
        SHOWN = glass > 200 ? 2 : 1;
        SPAN = glass / SHOWN;
        DOCK_X = Canvas.MIDDLE;
        DOCK_Y = Canvas.BOTTOM - 12.5F;
        DOCK_TOP = 2 * DOCK_Y - Canvas.BOTTOM + BAR;
        MORE = 0;
        MIDDLE = DOTS_X = Canvas.MIDDLE;
        DOTS_Y = DOCK_TOP - 3.6F;
        if (SIDE) {
            STEP = SHOWN == 2 ? 18.7F : 19.9F;
            ROW = 22.4F;
            icon = SHOWN == 2 ? 13.2F : 13.5F;
            FIRST_X = Canvas.X + (SHOWN == 2 ? 35 : 15.7F);
            SECOND_X = Canvas.X + 15;
            FIRST_Y = Canvas.Y + 21.4F;
            MORE = 1.6F;
            DOCK_X = Canvas.RIGHT - Bezel.HOLE_X;
            DOCK_Y = Canvas.Y + 88.6F;
            if (SHOWN == 1) MIDDLE = FIRST_X + 1.5F * STEP;
            DOTS_X = SHOWN == 2 ? SECOND_X + SPAN + 1.5F * STEP : MIDDLE;
            DOTS_Y = Canvas.Y + 150.3F;
        } else {
            boolean wide = glass > 80;
            STEP = wide ? glass * 0.232F : 15.7F;
            ROW = wide ? 19.9F : 17.9F;
            if (wide) icon = 14;
            FIRST_X = Canvas.MIDDLE - 1.5F * STEP;
            // There's no island above them.
            FIRST_Y = Canvas.Y + (wide ? 16.7F : 20.9F);
        }
        BIG = icon / 11.6F;
        ICON = large ? icon * 1.172F : icon;
        DOCK_ICON = SIDE ? large ? 11.6F : 10.8F : ICON;
        DOCK_STEP = SIDE ? 14.3F : STEP;
        LEFT = FIRST_X - ICON / 2;
        FIRST = FIRST_Y - ICON / 2;
        DOCK = DOCK_Y - ICON / 2;
        PILL_Y = Canvas.Y + (glass > 80 && !SIDE ? 1.2F : 3);

        FOLDER_WIDE = 58 * BIG;
        FOLDER_HIGH = 63 * BIG;
        FOLDER_STEP = 17.5F * BIG;
        FOLDER_X = MIDDLE - FOLDER_WIDE / 2;
        FOLDER_Y = 81.5F - FOLDER_HIGH / 2;

        BOX = 28 * BIG;
        BOX_ICON = 10.6F * BIG;
        BOX_GAP = (BOX - 2 * BOX_ICON) / 3;
        BOX_SMALL = 4.8F * BIG;
        BOX_ROW = 35.4F * BIG;
        BOX_STEP = 31.8F * BIG;
        BOXES = SHOWN * 2;
        BOX_LEFT = MIDDLE - (BOXES * BOX_STEP - (BOX_STEP - BOX)) / 2;
        SHEET_WIDE = Math.min(glass, 104);
        SHEET_X = Canvas.MIDDLE - SHEET_WIDE / 2;
    }

    static final float LABEL = 0.265F, SHEET = 22;
    private static final float TAP = 2.5F;
    /** How round a widget is. */
    static final float WIDGET = 6;
    /** How long to hold until everything shakes, until something makes room, until a folder opens for an app, and until the next page comes. */
    private static final int HOLD = 450, ROOM = 170, FOLD = 380, TURN = 550, FLIP = 280, ARRIVES = 1900;
    private static float FOLDER_X, FOLDER_Y, FOLDER_WIDE, FOLDER_HIGH, FOLDER_STEP;
    /** The App Library: its boxes, what's in them, and how many are next to each other. */
    private static final float BOX_FIRST = 28;
    private static float BOX, BOX_ICON, BOX_GAP, BOX_SMALL, BOX_ROW, BOX_STEP, BOX_LEFT;
    private static int BOXES;
    /** What comes up from below, which doesn't get wider than this. */
    static float SHEET_X, SHEET_WIDE;

    /** The buttons while everything shakes, next to the island. */
    private static final float PILL_WIDE = 17, PILL_HIGH = 8;
    private static float PILL_Y;

    static {
        measure(false);
    }

    /** Where something is, and how round. */
    record Place(float x, float y, float wide, float high, float round) {
        static Place icon(float x, float y, float size) {
            return new Place(x, y, size, size, size * Canvas.BEND);
        }

        /** Right on it, or on its name. */
        boolean near(float atX, float atY) {
            return atX >= x - 0.3F && atX < x + wide + 0.3F && atY >= y - 0.3F && atY < y + high + 0.3F
                || !phoneLarge && wide > BOX_ICON + 0.1F && Math.abs(atX - x - wide / 2) < wide / 2 + 0.5F && atY >= y + high && atY < y + high + 4.2F * BIG;
        }
    }

    /** Whether the icons are the large ones, which have no names. */
    private static boolean phoneLarge;
    private boolean light;

    /** What's under a finger. In a folder and in the App Library there's only the app. */
    private record Touch(Layout.@Nullable Item item, @Nullable App app, Place place) {
    }

    /** One of the App Library. */
    private record Box(String title, List<App> apps) {
    }

    /** Where something would go if it was let go. The bottom is page -1. */
    private record Aim(Layout.@Nullable Item onto, int page, int x, int y) {
    }

    enum Over {
        NONE, MENU, WIDGETS, REMOVE, LOOK
    }

    private final Phone phone;
    private final Path file;
    private Layout layout;
    /** The page that shows, or comes next, and how far it is on the way there. The one after the last is the App Library. */
    private int page;
    private float at;
    private boolean editing;
    private float shake;
    private Over over = Over.NONE;
    /** The menu on its way out of its button, and the question on its way to the front. */
    private final Bloom menu = new Bloom(), asks = new Bloom();
    private final Pull sheet = new Pull();
    private final Page.Scroll library = new Page.Scroll();
    private final WidgetGallery gallery;
    /** What can be pressed on the widgets that show, before they were made larger. */
    private final Map<Layout.Item, List<Canvas.Spot>> presses = new IdentityHashMap<>();
    /** The sheet with the looks of the icons, and the slider the finger has there. */
    private final Pull looks = new Pull();
    private int slider = -1;
    /** How far the apps have come together again after unlocking. */
    float gather = 1;
    private Layout.@Nullable Item removing;

    private Layout.@Nullable Item folder, closing;
    private float opened;
    private final Field name = new Field(24);

    /** Where everything is drawn on its way to where it belongs, with the pages next to each other. */
    private final Map<Layout.Item, float[]> seats = new IdentityHashMap<>();
    /** The same in the open folder. */
    private final Map<App, float[]> inside = new java.util.EnumMap<>(App.class);
    private final Map<App, Long> arriving = new java.util.EnumMap<>(App.class);
    private long lastDrawn, flipped;
    private final Lean lean = new Lean();

    private boolean down, moved, swiping;
    private final Vector2f start = new Vector2f(), finger = new Vector2f();
    private long since;
    private float from;
    private @Nullable Touch touched;

    private Layout.@Nullable Item held;
    /** Still in the folder it's from. */
    private boolean within;
    private float grabX, grabY, grown;
    private Layout.@Nullable Before before;
    private int fromPage, fromX, fromY;
    private @Nullable Aim aim;
    private long aimSince, edgeSince;
    private boolean aimed;
    private Layout.@Nullable Item folding;

    /** The widget an app came out of, to go back into it. */
    private @Nullable Place widget;
    private @Nullable App widgetApp;

    Home(Phone phone) {
        this.phone = phone;
        gallery = new WidgetGallery(phone, this::add, () -> over = Over.NONE);
        file = phone.settings.folder().resolve("home.json");
        Layout read = Kept.read(file, Layout.class);
        // Whoever has used an app before still has it.
        layout = read != null ? read.mended() : Layout.fresh(Arrays.stream(App.values()).filter(app -> app.extra() && app.site != null && (phone.settings.linked(app.site) || phone.settings.skipped(app.site))).toList());
    }

    Layout layout() {
        return layout;
    }

    private void save() {
        seats.keySet().retainAll(new HashSet<>(layout.all()));
        presses.keySet().retainAll(seats.keySet());
        Kept.write(file, layout);
    }

    // ---------------------------------------------------------------- where things are

    /** With all pages next to each other. */
    private static float cellX(int x, int page) {
        return (page % SHOWN == 0 ? FIRST_X : SECOND_X) - ICON / 2 + page * SPAN + x * STEP;
    }

    /** The first page of those that show together with one. */
    private static int front(int page) {
        return Math.max(0, page) / SHOWN * SHOWN;
    }

    /** Where the App Library is, right after the last ones. */
    private int end() {
        return front(layout.pages.size() + SHOWN - 1);
    }

    private static float cellY(int y) {
        return FIRST + y * ROW;
    }

    private static float wide(Layout.Item item) {
        return (item.wide() - 1) * STEP + ICON;
    }

    /** Widgets leave a little more room above their names than icons do. */
    private static float high(Layout.Item item) {
        return (item.high() - 1) * ROW + ICON - (item.small() ? 0 : 0.7F);
    }

    /** One of those that are always there. With fewer than there's room for, they're in the middle. */
    private static Place docked(int at, int count) {
        float away = (at - (count - 1) / 2F) * DOCK_STEP;
        return Place.icon(DOCK_X + (SIDE ? 0 : away) - DOCK_ICON / 2, DOCK_Y + (SIDE ? away : 0) - DOCK_ICON / 2, DOCK_ICON);
    }

    private static Place place(Layout.Item item, float x, float y, float size) {
        return item.small() ? Place.icon(x, y, size) : new Place(x - MORE, y - MORE * 0.8F, wide(item) + 2 * MORE, high(item) + 1.3F * MORE, WIDGET * BIG);
    }

    /** Whether it's so bright that everything on it is black instead of white. */
    boolean light() {
        return light;
    }

    private int ink() {
        return light ? 0xFF1C1C1E : Canvas.WHITE;
    }

    /** Away with what's behind a folder or the App Library, whatever their names are written in. */
    private void calm(Canvas c, float part, int shade) {
        c.frost(phone.wall.soft(), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Math.round(255 * part) << 24 | 0xFFFFFF);
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(shade * part) << 24 | (light ? 0xFFFFFF : 0));
    }

    /** An app's icon, which is darker while Screen Time keeps the app closed. */
    private void icon(Canvas c, App app, float x, float y, float size) {
        c.home(app, x, y, size);
        if (phone.screen.closed(app)) c.box(x, y, size, size, size * Canvas.BEND, 0x8C000000);
    }

    /** Its name, with a small hourglass in front of it for the same reason. */
    private void label(Canvas c, @Nullable App app, String text, float middleX, float y, float room) {
        if (app == null || !phone.screen.closed(app)) {
            label(c, text, middleX, y, room);
            return;
        }
        // Most names have some room left at their sides.
        float glass = 3 * BIG, size = LABEL * BIG, most = room - glass / 4, wide = Math.min(c.width(text) * size, most);
        c.mark(Canvas.Mark.HOURGLASS, middleX - (wide + glass) / 2, y - 0.1F * BIG, 2.6F * BIG, ink());
        label(c, text, middleX + glass / 2, y, most);
    }

    /** A name under something. A long one gets smaller first, so it stays away from its neighbors. */
    private void label(Canvas c, String text, float middleX, float y, float room) {
        float most = LABEL * BIG, size = Within.of(room * 0.99F / Math.max(1, c.width(text)), most * 0.82F, most);
        solid(c, Letters.REGULAR.of(c.fit(text, size, room)), middleX, y + (most - size) * 4, size);
    }

    /** What's written on the wallpaper is solid, with only as much of a shadow as it takes to read it on something bright. */
    private void solid(Canvas c, OrderedText text, float middle, float y, float size) {
        if (!light) c.centered(text, middle, y + 0.16F * size, size, 0x38000000);
        c.firmCentered(text, middle, y, size, ink());
    }

    /** Where it belongs on the glass, or null if its page doesn't show. */
    private @Nullable Place place(Layout.Item item) {
        int dock = layout.dock.indexOf(item);
        if (dock >= 0) return library() ? null : docked(dock, layout.dock.size());
        int on = layout.page(item);
        return on >= 0 && front(on) == page ? place(item, cellX(item.x, on) - page * SPAN, cellY(item.y), ICON) : null;
    }

    private static Place inFolder(int at) {
        return Place.icon(MIDDLE - ICON / 2 + (at % 3 - 1) * FOLDER_STEP, FOLDER_Y + 5.5F * BIG + at / 3 * 17.9F * BIG, ICON);
    }

    /** One of the small ones that show what's in a folder. */
    private static Place mini(float x, float y, float icon, int at) {
        float size = icon * 0.24F, step = icon * 0.29F, first = (icon - 2 * step - size) / 2;
        return Place.icon(x + first + at % 3 * step, y + first + at / 3 * step, size);
    }

    private boolean library() {
        return page >= layout.pages.size() && held == null;
    }

    /** Where an app comes out of, and goes back into. */
    Place place(App app) {
        if (widget != null && widgetApp == app) return widget;
        if (folder != null && folder.apps != null && folder.apps.contains(app)) return inFolder(folder.apps.indexOf(app));
        if (library()) for (Touch one : shelf()) if (one.app == app) return one.place;
        Layout.Item item = layout.with(app);
        Place place = item == null ? null : place(item);
        if (place != null) return item.apps == null ? place : mini(place.x, place.y, place.wide, item.apps.indexOf(app));
        return Place.icon(Canvas.MIDDLE - ICON / 2, 74, ICON);
    }

    /** The boxes of the App Library, first the apps that were used last. */
    private List<Box> boxes() {
        List<App> last = new ArrayList<>(phone.recents());
        last.removeIf(app -> !layout.has(app));
        for (App app : new App[]{App.MESSAGES, App.CAMERA, App.MAPS, App.NOTES}) if (!last.contains(app)) last.add(app);
        List<Box> boxes = new ArrayList<>(List.of(new Box(Canvas.say("suggestions"), last.subList(0, 4))));
        for (App.Group group : App.Group.values()) {
            List<App> apps = Arrays.stream(App.values()).filter(app -> app.group == group && layout.has(app)).toList();
            if (!apps.isEmpty()) boxes.add(new Box(group.title(), apps));
        }
        return boxes;
    }

    private static float boxX(int at) {
        return BOX_LEFT + at % BOXES * BOX_STEP;
    }

    private float boxY(int at) {
        return BOX_FIRST + at / BOXES * BOX_ROW - library.at;
    }

    private List<Touch> shelf() {
        List<Touch> all = new ArrayList<>();
        List<Box> boxes = boxes();
        for (int i = 0; i < boxes.size(); i++) {
            List<App> apps = boxes.get(i).apps;
            // With more than four, the last place is for small ones.
            int large = apps.size() > 4 ? 3 : 4;
            for (int j = 0; j < Math.min(apps.size(), 7); j++) {
                int at = Math.min(j, large), small = j - large;
                float x = boxX(i) + BOX_GAP + Math.min(at, 3) % 2 * (BOX_ICON + BOX_GAP), y = boxY(i) + BOX_GAP + Math.min(at, 3) / 2 * (BOX_ICON + BOX_GAP), step = BOX_ICON - BOX_SMALL;
                all.add(new Touch(null, apps.get(j), small < 0 ? Place.icon(x, y, BOX_ICON) : Place.icon(x + small % 2 * step, y + small / 2 * step, BOX_SMALL)));
            }
        }
        return all;
    }

    private @Nullable Touch under(Vector2f point) {
        List<Touch> all = new ArrayList<>();
        if (folder != null) for (int i = 0; i < folder.apps.size(); i++) all.add(new Touch(null, folder.apps.get(i), inFolder(i)));
        else if (library()) all = shelf();
        else {
            for (Layout.Item item : layout.dock) all.add(new Touch(item, item.app, place(item)));
            for (int i = page; i < Math.min(page + SHOWN, layout.pages.size()); i++) for (Layout.Item item : layout.pages.get(i)) all.add(new Touch(item, item.app, place(item)));
        }
        for (Touch one : all) if (one.place.near(point.x, point.y)) return one;
        return null;
    }

    // ---------------------------------------------------------------- the finger

    boolean editing() {
        return editing;
    }

    void down(Vector2f point) {
        down = true;
        moved = swiping = false;
        start.set(point);
        finger.set(point);
        since = Util.getMeasuringTimeMs();
        from = at;
        if (over == Over.WIDGETS) {
            touched = null;
            gallery.down(point);
            return;
        }
        touched = under(point);
        if (name.focused) named();
        if (over == Over.LOOK) {
            slider = slider(point);
            touched = null;
            if (slider >= 0) drag(point);
        }
    }

    void drag(Vector2f point) {
        float up = finger.y - point.y;
        finger.set(point);
        if (over == Over.WIDGETS) {
            gallery.drag(point);
            return;
        }
        if (over == Over.LOOK) {
            if (slider >= 0) slide(slider, Math.clamp((point.x - SLIDER_X) / SLIDER_WIDE, 0, 1));
            return;
        }
        if (held != null) return;
        if (!moved && point.distance(start) > TAP) {
            moved = true;
            if (editing && touched != null) {
                lift(touched);
                return;
            }
            swiping = folder == null && Math.abs(point.x - start.x) > Math.abs(point.y - start.y);
        }
        if (!swiping) {
            if (moved && library() && folder == null) library.by(up);
            return;
        }
        float to = from - (point.x - start.x) / SPAN, last = end();
        // There's nothing there, so it follows less and less.
        at = to < 0 ? to / 3 : to > last ? last + (to - last) / 3 : to;
    }

    void up(Vector2f point) {
        if (!down) return;
        down = false;
        if (over == Over.WIDGETS) {
            gallery.up();
            return;
        }
        if (over == Over.LOOK) {
            if (slider < 0 && point.y < LOOK_TOP) over = Over.NONE;
            slider = -1;
            return;
        }
        Touch was = touched;
        touched = null;
        if (held != null) {
            finger.set(point);
            drop();
        } else if (swiping) {
            float far = at - from;
            flip(Math.abs(far) > 0.18F * SHOWN ? far > 0 ? 1 : -1 : 0);
        } else if (!moved) tap(was, point);
        swiping = false;
    }

    private void tap(@Nullable Touch on, Vector2f point) {
        if (folder != null && on == null) {
            if (point.x < FOLDER_X || point.x >= FOLDER_X + FOLDER_WIDE || point.y < FOLDER_Y || point.y >= FOLDER_Y + FOLDER_HIGH) shut();
            return;
        }
        if (on == null) {
            done();
            return;
        }
        if (on.item != null && on.item.apps != null) {
            folder = on.item;
            inside.clear();
            return;
        }
        if (editing) return;
        if (on.app != null) phone.open(on.app);
        else if (on.item != null && on.item.widget != null) press(on.item, on.place, point);
    }

    /** Something on a widget, or all of it, which opens its app. */
    private void press(Layout.Item item, Place out, Vector2f point) {
        // It was drawn as on a narrow phone, and then made larger.
        Vector2f inside = new Vector2f(out.x + (point.x - out.x) / BIG, out.y + (point.y - out.y) / BIG);
        List<Canvas.Spot> all = presses.getOrDefault(item, List.of());
        Canvas.Spot pressed = null;
        for (Canvas.Spot one : all) if (one.has(inside)) pressed = one;
        Page before = phone.page();
        if (pressed == null) phone.open(item.widget.app);
        else pressed.action().run();
        if (phone.page() == null || phone.page() == before) return;
        // One of the suggestions comes out of its own icon.
        widget = pressed == null || item.widget != Layout.Widget.SUGGESTIONS ? out
            : Place.icon(out.x + (pressed.x() - out.x) * BIG, out.y + (pressed.y() - out.y) * BIG, pressed.width() * BIG);
        widgetApp = phone.page().app;
    }

    /** To another page, or back to this one. */
    private void flip(int by) {
        page = Within.of(page + by * SHOWN, 0, end());
        widget = null;
    }

    void wheel(double up, double sideways) {
        if (over == Over.WIDGETS) {
            gallery.wheel(up, sideways);
            return;
        }
        double to = Math.abs(sideways) > Math.abs(up) ? -sideways : -up;
        long now = Util.getMeasuringTimeMs();
        // The App Library is longer than the screen, and only its start leads back to the apps.
        if (library() && Math.abs(up) >= Math.abs(sideways) && (to > 0 || library.at > 0)) {
            library.by((float) to * 14);
            flipped = now;
            return;
        }
        if (to == 0 || folder != null || over != Over.NONE || held != null || now - flipped < FLIP) return;
        flipped = now;
        flip(to > 0 ? 1 : -1);
    }

    /** The widgets go back down by their title, or by the list when that's at its start. */
    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (over == Over.LOOK && down > 0 && from.y >= LOOK_TOP && slider(from) < 0) return Page.sheet(looks, Canvas.BOTTOM - LOOK_TOP, open -> {
            if (!open) over = Over.NONE;
        });
        if (over != Over.WIDGETS || down < 0 || from.y < SHEET || !gallery.lets(from)) return null;
        return Page.sheet(sheet, Canvas.BOTTOM - SHEET, open -> {
            if (!open) over = Over.NONE;
        });
    }

    /** Whether something on it can be longer than the screen. */
    boolean slides() {
        return over == Over.WIDGETS;
    }

    void slide(float by) {
        gallery.slide(by);
    }

    // ---------------------------------------------------------------- holding, moving, and letting go

    private void lift(Touch what) {
        grabX = finger.x - what.place.x;
        grabY = finger.y - what.place.y;
        // It's under the finger the same way when it was smaller.
        if (what.place.wide < ICON) {
            grabX *= ICON / what.place.wide;
            grabY *= ICON / what.place.high;
        }
        grown = 1;
        aim = null;
        aimed = false;
        folding = null;
        edgeSince = Util.getMeasuringTimeMs();
        fromPage = -2;
        within = folder != null;
        if (within) {
            held = Layout.Item.of(what.app);
            return;
        }
        if (what.item != null) {
            held = what.item;
            fromPage = layout.page(held);
            fromX = held.x;
            fromY = held.y;
        } else {
            // Out of the App Library, which is never without an app. It goes to the last page with it.
            Layout.Item there = layout.with(what.app);
            if (there != null && there.app != null) held = there;
            else {
                if (there != null) there.apps.remove(what.app);
                held = Layout.Item.of(what.app);
            }
            layout.take(held);
            page = front(layout.pages.size() - 1);
        }
        before = layout.before();
    }

    /** Out of its folder and onto the page. */
    private void out() {
        within = false;
        folder.apps.remove(held.app);
        shut();
        before = layout.before();
        aim = null;
        edgeSince = Util.getMeasuringTimeMs();
    }

    /** Whether one more page after the last one makes sense. */
    private boolean more() {
        int next = page + SHOWN, size = layout.pages.size();
        return next < size || next == size && size < Layout.PAGES && layout.pages.getLast().stream().anyMatch(item -> item != held);
    }

    /** Makes room for what's held, wherever it stays for a moment. */
    private void hover() {
        long now = Util.getMeasuringTimeMs();
        if (within) {
            if (finger.x < FOLDER_X - 2 || finger.x > FOLDER_X + FOLDER_WIDE + 2 || finger.y < FOLDER_Y - 3 || finger.y > FOLDER_Y + FOLDER_HIGH + 3) out();
            else {
                int column = Math.clamp(Math.round((finger.x - grabX - MIDDLE + ICON / 2 + FOLDER_STEP) / FOLDER_STEP), 0, 2), row = Math.clamp(Math.round((finger.y - grabY - FOLDER_Y - 5.5F * BIG) / 17.9F / BIG), 0, 2);
                int to = Math.min(row * 3 + column, folder.apps.size() - 1);
                if (folder.apps.indexOf(held.app) != to) {
                    folder.apps.remove(held.app);
                    folder.apps.add(to, held.app);
                }
            }
            return;
        }
        int edge = finger.x > Canvas.RIGHT - (SIDE ? 2.4F : 4.5F) ? 1 : finger.x < Canvas.X + 4.5F ? -1 : 0;
        if (edge == 0 || edge < 0 && page == 0 || edge > 0 && !more()) edgeSince = now;
        else if (now - edgeSince > TURN) {
            page += edge * SHOWN;
            edgeSince = now + TURN;
        }
        Aim next = edge != 0 && edgeSince != now || Math.abs(at - page) > 0.04F ? null : aim();
        if (next == null || !next.equals(aim)) {
            aim = next;
            aimSince = now;
            aimed = false;
            folding = null;
        }
        if (aim == null || aimed || now - aimSince < (aim.onto == null ? ROOM : FOLD)) return;
        aimed = true;
        if (aim.onto != null) folding = aim.onto;
        else apply(aim);
    }

    private @Nullable Aim aim() {
        float x = finger.x - grabX, y = finger.y - grabY;
        int count = layout.dock.size() + (layout.dock.contains(held) ? 0 : 1);
        if (held.small() && (SIDE ? x + ICON / 2 > DOCK_X - 8 && Math.abs(y + ICON / 2 - DOCK_Y) < (count + 1) * DOCK_STEP / 2 : y + ICON / 2 > DOCK_TOP)) {
            for (int i = 0; i < layout.dock.size(); i++) if (onto(layout.dock.get(i), x, y, docked(i, layout.dock.size()))) return new Aim(layout.dock.get(i), -1, i, 0);
            float away = SIDE ? y + ICON / 2 - DOCK_Y : x + ICON / 2 - DOCK_X;
            return count > Layout.DOCK ? null : new Aim(null, -1, Within.of((int) Math.floor(away / DOCK_STEP + count / 2F), 0, count - 1), 0);
        }
        // The one that's under the finger, of two.
        int on = Math.min(page + (SHOWN == 2 && finger.x >= Canvas.MIDDLE ? 1 : 0), layout.pages.size());
        float far = (x + page * SPAN - cellX(0, on)) / STEP;
        int cellX = Within.of(held.small() ? Math.round(far) : Math.round(far / 2) * 2, 0, Layout.ACROSS - held.wide()), cellY = Within.of(Math.round((y - FIRST) / ROW), 0, Layout.DOWN - held.high());
        Layout.Item there = layout.at(on, cellX, cellY);
        return new Aim(there != null && onto(there, x, y, Place.icon(cellX(cellX, on) - page * SPAN, cellY(cellY), ICON)) ? there : null, on, cellX, cellY);
    }

    private boolean onto(Layout.Item there, float x, float y, Place at) {
        return Layout.folds(held, there) && Math.abs(x + ICON / 2 - at.x - at.wide / 2) < at.wide * 0.33F && Math.abs(y + ICON / 2 - at.y - at.wide / 2) < at.wide * 0.4F;
    }

    private void apply(Aim to) {
        layout.back(before);
        if (to.page < 0) layout.dock(held, to.x);
        else layout.put(held, to.page, to.x, to.y, fromPage == to.page ? fromX : -1, fromY);
    }

    private void drop() {
        Layout.Item let = held;
        if (within) {
            within = false;
            inside.put(let.app, new float[]{finger.x - grabX, finger.y - grabY});
            held = null;
            save();
            return;
        }
        if (folding != null) {
            layout.back(before);
            layout.fold(let, folding, folding.app == null ? "" : folding.app.group.title());
        } else {
            // Let go at the edge or while the page was still moving, it goes to the nearest place of the page that shows.
            Aim last = aim != null ? aim : aim();
            if (last != null && !aimed) apply(new Aim(null, last.page, last.x, last.y));
            boolean dock = layout.dock.contains(let);
            if (!dock) page = front(layout.page(let) < 0 ? layout.add(let, Math.min(page, layout.pages.size() - 1)) : layout.page(let));
            seats.put(let, new float[]{finger.x - grabX + (dock ? 0 : at * SPAN), finger.y - grabY, ICON});
        }
        held = null;
        before = null;
        folding = null;
        aim = null;
        tidy();
        save();
    }

    /** Pages can go away, and what shows stays. */
    private void tidy() {
        List<Layout.Item> shown = page < layout.pages.size() ? layout.pages.get(page) : null;
        Map<Layout.Item, Integer> were = new IdentityHashMap<>();
        for (Layout.Item item : seats.keySet()) were.put(item, layout.page(item));
        layout.tidy();
        int now = Math.min(page, layout.pages.size() - 1);
        for (int i = 0; i < layout.pages.size(); i++) if (layout.pages.get(i) == shown) now = i;
        now = front(now);
        for (Map.Entry<Layout.Item, float[]> one : seats.entrySet()) {
            int before = were.get(one.getKey()), after = layout.page(one.getKey());
            if (before >= 0 && after >= 0) one.getValue()[0] += (after - before) * SPAN;
        }
        at += now - page;
        page = now;
    }

    // ---------------------------------------------------------------- what else can be done

    /** Everything stays where it is now. */
    void done() {
        if (held != null) drop();
        editing = false;
        over = Over.NONE;
        removing = null;
        if (name.focused) named();
    }

    /** Closes the open folder. */
    void shut() {
        if (name.focused) named();
        folder = null;
    }

    /** One step back, or false if there's none. */
    boolean back() {
        if (over == Over.WIDGETS && gallery.back()) return true;
        if (over != Over.NONE) over = Over.NONE;
        else if (name.focused) named();
        else if (folder != null) shut();
        else if (editing) done();
        else return false;
        return true;
    }

    /** The finger is gone without having come up. */
    void cancel() {
        if (held != null) drop();
        else if (swiping) flip(0);
        down = swiping = false;
        touched = null;
    }

    /** An app opens on top of it. */
    void leave() {
        cancel();
        done();
        widget = null;
    }

    /** Back from an app. If it was in a folder, that's closed by now. */
    void arrive() {
        shut();
        opened = 0;
    }

    /** It's on other glass, where everything has another place. */
    void fitted() {
        cancel();
        boolean library = page >= layout.pages.size();
        measure(phone.look().large);
        at = page = library ? end() : front(page);
        seats.clear();
        inside.clear();
        widget = null;
    }

    /** The phone's put away. */
    void rest() {
        leave();
        arrive();
    }

    boolean typing() {
        return name.focused || over == Over.WIDGETS && gallery.search.focused;
    }

    void type(String text) {
        if (over == Over.WIDGETS) gallery.type(text);
        else name.type(text);
    }

    void key(KeyInput input) {
        if (over == Over.WIDGETS) gallery.key(input);
        else if (input.isEnter()) named();
        else name.key(input);
    }

    private void named() {
        name.focused = false;
        if (folder == null) return;
        if (!name.text.isBlank()) folder.folder = name.text.strip();
        save();
    }

    private void remove(Layout.Item item) {
        layout.take(item);
        over = Over.NONE;
        removing = null;
        tidy();
        save();
    }

    /** It's on the home screen right away, and gets ready there. */
    void install(App app) {
        if (layout.has(app)) return;
        layout.install(app);
        arriving.put(app, Util.getMeasuringTimeMs());
        save();
    }

    void uninstall(App app) {
        layout.uninstall(app);
        arriving.remove(app);
        tidy();
        save();
    }

    /** How much of an app is there, from 0 to 1. */
    float arrived(App app) {
        Long since = arriving.get(app);
        if (since == null) return 1;
        float part = (Util.getMeasuringTimeMs() - since) / (float) ARRIVES;
        if (part >= 1) arriving.remove(app);
        return Math.min(1, part);
    }

    private void add(Layout.Widget which, Layout.Size size) {
        over = Over.NONE;
        page = front(layout.add(Layout.Item.of(which, size), Math.min(page, layout.pages.size() - 1)));
        save();
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c) {
        long time = System.nanoTime(), now = Util.getMeasuringTimeMs();
        float seconds = Math.min((time - lastDrawn) / 1e9F, 0.1F);
        lastDrawn = time;
        lean.tick(seconds);
        if (down && !moved && held == null && over == Over.NONE && now - since > HOLD) {
            editing = moved = true;
            if (touched != null) lift(touched);
        }
        if (held != null) hover();
        if (!swiping) at = Phone.toward(at, page, seconds * 13);
        shake = Phone.toward(shake, editing ? 1 : 0, seconds * 12);
        opened = Phone.toward(opened, folder != null ? 1 : 0, seconds * 16);
        sheet.go(over == Over.WIDGETS, seconds * 15);
        looks.go(over == Over.LOOK, seconds * 15);
        gather = Phone.toward(gather, 1, seconds * 8);
        grown = Phone.toward(grown, 1.14F, seconds * 14);

        phoneLarge = phone.look().large;
        light = Wallpaper.light(phone);
        measure(phoneLarge);
        behind(c);
        if (Canvas.isDark() && !Wallpaper.photo(phone.settings.wallpaper())) c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x1F000000);
        // The App Library is on top of a softer wallpaper, and the bottom goes out of its way.
        float shelf = held != null ? 0 : Math.clamp((at - end()) / SHOWN + 1, 0, 1);
        if (shelf > 0) {
            calm(c, shelf, 0x40);
        }
        for (int i = front((int) Math.floor(at)); i < at + SHOWN - 0.001F && i <= end(); i += SHOWN) pages(c, i, seconds);
        if (shelf < 1) dock(c, SIDE ? shelf * (Canvas.RIGHT - DOCK_X + 10) : -shelf * Canvas.WIDTH, seconds);
        dots(c, shelf);
        if (opened > 0) folder(c, seconds);
        if (editing) {
            pill(c, "edit", Canvas.X + (SHOWN == 2 ? 8 : 3.5F), () -> over = Over.MENU);
            pill(c, "done", (SIDE ? DOCK_X - 10 : Canvas.RIGHT - 3.5F) - PILL_WIDE, this::done);
        }
        if (held != null) {
            Place at = place(held, finger.x - grabX + (held.small() ? 0 : MORE), finger.y - grabY + (held.small() ? 0 : MORE * 0.8F), ICON);
            c.paint.shift(Paint.Shift.around(at.x + at.wide / 2, at.y + at.high / 2, 0, folding == null ? grown : 0.8F, 0));
            picture(c, held, at);
            c.paint.shift(Paint.Shift.NONE);
        }
        if (menu.go(over == Over.MENU)) menu(c);
        if (sheet.part > 0) sheet(c, seconds);
        if (looks.part > 0) looks(c);
        if (asks.go(over == Over.REMOVE && removing != null)) {
            if (removing != null) question(c, removing);
            else asks.leave(c);
        }
    }

    /** Moves towards its place, and gets as large as it is there. New ones are there right away. */
    private float[] seat(Layout.Item item, float x, float y, float size, float seconds) {
        float[] seat = seats.computeIfAbsent(item, one -> new float[]{x, y, size});
        seat[0] = Phone.toward(seat[0], x, seconds * 15);
        seat[1] = Phone.toward(seat[1], y, seconds * 15);
        seat[2] = Phone.toward(seat[2], size, seconds * 15);
        return seat;
    }

    /** All that show together, from the first one on. */
    private void pages(Canvas c, int first, float seconds) {
        float right = (first - at) * SPAN;
        if (Math.abs(right) >= Canvas.WIDTH) return;
        c.sides(Canvas.X - right, Canvas.RIGHT - right);
        for (int i = first; i < Math.min(first + SHOWN, layout.pages.size()); i++) {
            for (Layout.Item item : List.copyOf(layout.pages.get(i))) {
                if (item == held) continue;
                float[] seat = seat(item, cellX(item.x, i), cellY(item.y), ICON, seconds);
                item(c, item, place(item, seat[0] - first * SPAN, seat[1], seat[2]), right, true);
            }
        }
        if (first >= layout.pages.size() && held == null) shelf(c, right);
        c.sides(Canvas.X, Canvas.RIGHT);
        c.paint.shift(Paint.Shift.NONE);
    }

    private void dock(Canvas c, float right, float seconds) {
        c.sides(Canvas.X - right, Canvas.RIGHT - right);
        c.paint.shift(new Paint.Shift(right, 0, 1));
        int count = layout.dock.size(), color = Canvas.isDark() ? 0x40808088 : 0x59FFFFFF;
        if (SIDE) {
            float wide = 15.2F, high = count * DOCK_STEP + 0.9F;
            if (count > 0) c.glass(DOCK_X - wide / 2, DOCK_Y - high / 2, wide, high, 4.8F, color);
        } else c.glass(Canvas.X + BAR, DOCK_TOP, Canvas.WIDTH - 2 * BAR, Canvas.BOTTOM - BAR - DOCK_TOP, Canvas.ROUND - BAR, color);
        for (int i = 0; i < count; i++) {
            Layout.Item item = layout.dock.get(i);
            if (item == held) continue;
            Place to = docked(i, count);
            float[] seat = seat(item, to.x, to.y, to.wide, seconds);
            item(c, item, place(item, seat[0], seat[1], seat[2]), right, false);
        }
        c.sides(Canvas.X, Canvas.RIGHT);
        c.paint.shift(Paint.Shift.NONE);
    }

    private float angle(Object of, boolean large) {
        if (shake == 0) return 0;
        double now = Util.getMeasuringTimeMs() % 1_000_000 / 1000.0;
        int some = System.identityHashCode(of);
        return (float) Math.sin(now * (22 + some % 5) + some % 63 / 10.0) * (large ? 0.011F : 0.032F) * shake;
    }

    private void item(Canvas c, Layout.Item item, Place place, float right, boolean label) {
        boolean free = held == null && over == Over.NONE && folder == null;
        float middleX = place.x + place.wide / 2, middleY = place.y + place.high / 2;
        c.paint.shift(Paint.Shift.around(middleX, middleY, right, 1, angle(item, !item.small())));
        if (item == folding) {
            float more = 1.8F;
            c.glass(place.x - more, place.y - more, place.wide + 2 * more, place.wide + 2 * more, (place.wide + 2 * more) * Canvas.BEND, 0x73FFFFFF);
            if (item.app != null) c.paint.shift(Paint.Shift.around(middleX, middleY, right, 0.8F, angle(item, false)));
        }
        Paint.Shift still = c.paint.shift();
        boolean calm = free && !editing && !swiping && right == 0, pressed = calm && down && !moved && touched != null && touched.item == item;
        c.paint.shift(lean.of(item, middleX, middleY, item.small(), calm && !down && c.mouse != null && place.near(c.mouse.x, c.mouse.y) ? c.mouse : null, still));
        // An open folder is out of its place.
        if (item != closing || opened < 0.02F) picture(c, item, place);
        if (pressed) c.box(place.x, place.y, place.wide, place.high, place.round, 0x4D000000);
        Paint.Shift leans = c.paint.shift();
        // Only what's above it moves, and not its name.
        c.paint.shift(still);
        if (label && !(phoneLarge && item.small())) label(c, item.app, title(item), middleX, place.y + place.high + (item.small() ? 1.35F : 2.05F) * BIG, place.wide + (item.small() ? STEP - 11.5F * BIG : 2));
        c.paint.shift(leans);
        if (item.app != null) c.badge(phone.unread(item.app), place.x + place.wide + 1.6F, place.y - 1.6F, 0.42F * BIG);
        else if (item.apps != null) c.badge(item.apps.stream().mapToInt(phone::unread).sum(), place.x + place.wide + 1.6F, place.y - 1.6F, 0.42F * BIG);
        c.paint.shift(still);
        if (editing && right == 0) {
            if (over == Over.NONE && folder == null) c.spot(place.x - 3, place.y - 3, 7, 7, () -> {
                removing = item;
                over = Over.REMOVE;
            });
            float middle = 0.6F, size = 2.6F * BIG;
            c.disc(place.x + middle, place.y + middle, size, 0xF2D5D5DB);
            c.box(place.x + middle - size / 2, place.y + middle - 0.3F * BIG, size, 0.6F * BIG, 0.3F * BIG, 0xFF1C1C1E);
        }
    }

    private static String title(Layout.Item item) {
        return item.apps != null ? item.folder : item.app != null ? item.app.title() : item.widget.title();
    }

    private void picture(Canvas c, Layout.Item item, Place at) {
        if (item.widget != null) {
            int before = c.spots.size();
            widget(c, phone, item.widget, item.size(), at.x, at.y, at.wide, at.high);
            // A finger here can also move the page or the widget, so they only count once it's let go.
            List<Canvas.Spot> mine = c.spots.subList(before, c.spots.size());
            presses.put(item, List.copyOf(mine));
            mine.clear();
        }
        else if (item.app != null) {
            icon(c, item.app, at.x, at.y, at.wide);
            float part = arrived(item.app);
            if (part < 1) {
                c.box(at.x, at.y, at.wide, at.wide, at.wide * Canvas.BEND, 0x99000000);
                c.ring(at.x + at.wide / 2, at.y + at.wide / 2, 3.6F * BIG, 0.9F * BIG, part, Canvas.WHITE);
            }
        }
        else {
            c.glass(at.x, at.y, at.wide, at.wide, at.wide * Canvas.BEND, 0x59FFFFFF);
            for (int i = 0; i < item.apps.size(); i++) {
                Place mini = mini(at.x, at.y, at.wide, i);
                icon(c, item.apps.get(i), mini.x, mini.y, mini.wide);
            }
        }
    }

    /**
     * The first page as it is on a new phone, on whatever glass there is right now. That's what the phones of others show, so nothing on it depends on how
     * this player's own looks.
     */
    static void fresh(Canvas c, Phone phone, boolean light) {
        measure(false);
        Layout layout = Layout.fresh(List.of());
        int ink = light ? 0xFF1C1C1E : Canvas.WHITE;
        float size = LABEL * BIG;
        for (int i = 0; i < Math.min(SHOWN, layout.pages.size()); i++) for (Layout.Item item : layout.pages.get(i)) {
            Place at = place(item, cellX(item.x, i), cellY(item.y), ICON);
            if (item.widget != null) widget(c, phone, item.widget, item.size(), at.x, at.y, at.wide, at.high);
            else c.dressed(item.app, Look.Icons.DEFAULT, 0, at.x, at.y, at.wide);
            String name = title(item);
            float room = at.wide + (item.small() ? STEP - 11.5F * BIG : 2), fits = Within.of(room * 0.99F / Math.max(1, c.width(name)), size * 0.82F, size);
            c.firmCentered(Letters.REGULAR.of(c.fit(name, fits, room)), at.x + at.wide / 2, at.y + at.high + (item.small() ? 1.35F : 2.05F) * BIG + (size - fits) * 4, fits, ink);
        }
        // Real glass would show what's behind everything on this player's own phone.
        int count = layout.dock.size(), color = 0x59FFFFFF;
        if (SIDE) c.box(DOCK_X - 7.6F, DOCK_Y - count * DOCK_STEP / 2 - 0.45F, 15.2F, count * DOCK_STEP + 0.9F, 4.8F, color);
        else c.box(Canvas.X + BAR, DOCK_TOP, Canvas.WIDTH - 2 * BAR, Canvas.BOTTOM - BAR - DOCK_TOP, Math.max(2, Canvas.ROUND - BAR), color);
        for (int i = 0; i < count; i++) {
            Place at = docked(i, count);
            c.dressed(layout.dock.get(i).app, Look.Icons.DEFAULT, 0, at.x, at.y, at.wide);
        }
        int dots = (layout.pages.size() + SHOWN - 1) / SHOWN + 1;
        for (int i = 0; i < dots; i++) c.disc(DOTS_X + (i - (dots - 1) / 2F) * 3 * BIG, DOTS_Y, 0.75F * BIG, (i == 0 ? 0xFF000000 : 0x73000000) | ink & 0xFFFFFF);
    }

    /** The same picture as on a narrow phone, only larger. */
    static void widget(Canvas c, Phone phone, Layout.Widget which, Layout.Size size, float x, float y, float wide, float high) {
        c.larger(x, y, BIG, () -> Widgets.draw(c, phone, which, size, x, y, wide / BIG, high / BIG));
    }

    /** How wide and how high one is. */
    static float[] room(Layout.Size size) {
        return new float[]{(size.wide - 1) * STEP + ICON + 2 * MORE, (size.high - 1) * ROW + ICON - 0.7F + 1.3F * MORE};
    }

    /** Which page it is. The last one is the App Library. */
    private void dots(Canvas c, float shelf) {
        int count = end() / SHOWN + 1, on = Within.of(Math.round(at / SHOWN), 0, count - 1);
        if (shelf >= 1) return;
        float step = 3 * BIG, x = DOTS_X - (count - 1) * step / 2, y = DOTS_Y;
        for (int i = 0; i < count; i++) c.disc(x + i * step, y, 0.75F * BIG, Math.round((i == on ? 255 : 0x73) * (1 - shelf)) << 24 | ink() & 0xFFFFFF);
    }

    private void shelf(Canvas c, float right) {
        c.paint.shift(new Paint.Shift(right, 0, 1));
        List<Box> boxes = boxes();
        library.fit((boxes.size() + BOXES - 1) / BOXES * BOX_ROW + 4, Canvas.BOTTOM - BOX_FIRST);
        c.clip(Canvas.TOP + 1, Canvas.BOTTOM);
        solid(c, Letters.SEMIBOLD.of(Canvas.say("app_library")), MIDDLE, Canvas.TOP + 4 - library.at, 0.52F);
        for (int i = 0; i < boxes.size(); i++) {
            if (boxY(i) > Canvas.BOTTOM || boxY(i) + BOX_ROW < Canvas.TOP) continue;
            c.glass(boxX(i), boxY(i), BOX, BOX, 7 * BIG, 0x40FFFFFF);
            solid(c, Letters.REGULAR.of(boxes.get(i).title), boxX(i) + BOX / 2, boxY(i) + BOX + 1.5F * BIG, 0.3F * BIG);
        }
        List<Touch> shelf = shelf();
        for (int i = 0; i < shelf.size(); i++) {
            Touch one = shelf.get(i);
            Place at = one.place;
            float middleX = at.x + at.wide / 2, middleY = at.y + at.high / 2;
            // The same app can be in two boxes, so it's by its place.
            c.paint.shift(lean.of("shelf " + i, middleX, middleY, true, right == 0 && !editing && !down && c.mouse != null && at.near(c.mouse.x, c.mouse.y) ? c.mouse : null,
                Paint.Shift.around(middleX, middleY, right, 1, angle(one.app, false))));
            if (at.y > Canvas.BOTTOM || at.y + at.high < Canvas.TOP) continue;
            icon(c, one.app, at.x, at.y, at.wide);
            if (at.wide == BOX_ICON) c.badge(phone.unread(one.app), at.x + at.wide + 1.6F, at.y - 1.6F, 0.42F * BIG);
        }
        c.clip();
        c.paint.shift(Paint.Shift.NONE);
    }

    /** Grows out of its icon, with its apps in the same places. */
    private void folder(Canvas c, float seconds) {
        if (folder != null) closing = folder;
        Layout.Item open = closing;
        Place icon = open == null ? null : place(open);
        // Everything behind it goes away, as it would only make the names in the folder hard to read.
        if (opened > 0) calm(c, opened, 0x38);
        if (icon == null || open.apps == null) return;
        if (folder != null) c.cover();
        float size = icon.wide / FOLDER_WIDE;
        size += (1 - size) * opened;
        float x = icon.x + (FOLDER_X - icon.x) * opened, y = icon.y + (FOLDER_Y - icon.y) * opened;
        Paint.Shift whole = new Paint.Shift(x - FOLDER_X * size, y - FOLDER_Y * size, size);
        c.paint.shift(whole);
        c.glass(FOLDER_X, FOLDER_Y, FOLDER_WIDE, FOLDER_HIGH, 9 * BIG, 0x59FFFFFF);
        for (int i = 0; i < open.apps.size(); i++) {
            App app = open.apps.get(i);
            Place to = inFolder(i);
            float[] seat = inside.computeIfAbsent(app, one -> new float[]{to.x, to.y});
            seat[0] = Phone.toward(seat[0], to.x, seconds * 15);
            seat[1] = Phone.toward(seat[1], to.y, seconds * 15);
            if (within && held != null && held.app == app) continue;
            // Its own turn, and then with the folder.
            float angle = angle(app, false), middleX = seat[0] + ICON / 2, middleY = seat[1] + ICON / 2;
            Paint.Shift still = new Paint.Shift(whole.x(), whole.y(), size, middleX, middleY, (float) Math.cos(angle), (float) Math.sin(angle));
            c.paint.shift(still);
            label(c, app, app.title(), middleX, seat[1] + ICON + 1.4F * BIG, ICON + 4.2F * BIG);
            c.paint.shift(lean.of(app, middleX, middleY, true, !editing && !down && c.mouse != null && opened == 1 && to.near(c.mouse.x, c.mouse.y) ? c.mouse : null, still));
            icon(c, app, seat[0], seat[1], ICON);
            c.badge(phone.unread(app), seat[0] + ICON + 1.6F, seat[1] - 1.6F, 0.42F * BIG);
        }
        c.paint.shift(Paint.Shift.NONE);
        if (opened < 0.9F || folder == null) return;
        float titleY = FOLDER_Y - 15;
        if (editing || name.focused) {
            c.spot(FOLDER_X, titleY, FOLDER_WIDE, 11, () -> {
                name.set(folder.folder, true);
                name.focused = true;
            });
            if (!name.focused) name.set(folder.folder, false);
            name.draw(c, FOLDER_X, titleY, FOLDER_WIDE, 11, Canvas.say("folder_name"), 0x59FFFFFF);
        } else solid(c, Letters.SEMIBOLD.of(c.boldFit(folder.folder, 0.85F, FOLDER_WIDE + 6)), MIDDLE, titleY + 2, 0.85F);
    }

    private void pill(Canvas c, String key, float x, Runnable action) {
        boolean lit = c.lit(c.spot(x - 3, Canvas.Y, PILL_WIDE + 5, Canvas.TOP - Canvas.Y + 1, action));
        c.glass(x, PILL_Y, PILL_WIDE, PILL_HIGH, PILL_HIGH / 2, lit ? 0x73C8C8DC : 0x4DB4B4C8);
        c.boldCentered(Canvas.say(key), x + PILL_WIDE / 2, PILL_Y + 2.6F, 0.4F, ink());
    }

    private void menu(Canvas c) {
        float x = Canvas.X + (SHOWN == 2 ? 8 : 3.5F), y = PILL_Y + PILL_HIGH + 2, wide = 46, row = 12;
        menu.draw(c, new Bloom.Plate(x, PILL_Y, PILL_WIDE, PILL_HIGH, PILL_HIGH / 2), new Bloom.Plate(x, y, wide, 3 * row, 6), 0xB82A2A30, false, () -> over = Over.NONE, on -> {
            choice(on, Canvas.Mark.APPS, "add_widget", x, y, wide, row, () -> {
                gallery.open();
                over = Over.WIDGETS;
            });
            on.rect(x + 4, y + row, wide - 8, 0.25F, 0x33FFFFFF);
            choice(on, Canvas.Mark.PALETTE, "customize", x, y + row, wide, row, () -> over = Over.LOOK);
            on.rect(x + 4, y + 2 * row, wide - 8, 0.25F, 0x33FFFFFF);
            choice(on, Canvas.Mark.IMAGE, "wallpaper", x, y + 2 * row, wide, row, () -> {
                over = Over.NONE;
                phone.open(App.SETTINGS, "wallpaper");
            });
        });
    }

    private static void choice(Canvas c, Canvas.Mark mark, String key, float x, float y, float wide, float high, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, high, action));
        c.mark(mark, x + 4, y + high / 2 - 2.7F, 5.4F, lit ? Canvas.BLUE : Canvas.WHITE);
        c.text(Canvas.say(key), x + 12.5F, y + high / 2 - 1.6F, 0.45F, lit ? Canvas.BLUE : Canvas.WHITE);
    }

    /** Every widget as it would look, from below. */
    private void sheet(Canvas c, float seconds) {
        boolean open = over == Over.WIDGETS;
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * sheet.part) << 24);
        if (open) {
            c.cover();
            // Only around it, as a finger on the widgets themselves turns to the next one.
            c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, SHEET - Canvas.Y, () -> over = Over.NONE);
            c.spot(Canvas.X, SHEET, SHEET_X - Canvas.X, Canvas.BOTTOM - SHEET, () -> over = Over.NONE);
            c.spot(SHEET_X + SHEET_WIDE, SHEET, Canvas.RIGHT - SHEET_X - SHEET_WIDE, Canvas.BOTTOM - SHEET, () -> over = Over.NONE);
        }
        c.lower((1 - sheet.part) * (Canvas.BOTTOM - SHEET), () -> gallery.draw(c, open, seconds));
    }

    private void question(Canvas c, Layout.Item item) {
        String what = item.app != null ? item.app.title() : Canvas.say(item.apps != null ? "folder" : "widget");
        boolean extra = item.app != null && item.app.extra();
        float wide = Math.min(76, Canvas.WIDTH - 12), x = Canvas.MIDDLE - wide / 2, high = extra ? 52 : item.widget != null ? 27 : 33, y = 81 - high / 2;
        asks.alert(c, new Bloom.Plate(x, y, wide, high, 8), 0xB82A2A30, 0x66, null, on -> question(on, item, what, extra, x, y, wide, high));
    }

    private void question(Canvas c, Layout.Item item, String what, boolean extra, float x, float y, float wide, float high) {
        c.boldCentered(c.boldFit(Canvas.say("remove_what", what), 0.52F, wide - 8), Canvas.MIDDLE, y + 5, 0.52F, Canvas.WHITE);
        Runnable cancel = () -> {
            over = Over.NONE;
            removing = null;
        };
        if (extra) {
            Shade.choice(c, "delete_app", x + 3, y + 13, wide - 6, Canvas.RED, () -> {
                App app = item.app;
                cancel.run();
                phone.delete(app);
            });
            Shade.choice(c, "remove_from_home", x + 3, y + 25.5F, wide - 6, 0x5CB8B8C8, () -> remove(item));
            Shade.choice(c, "cancel", x + 3, y + 38, wide - 6, 0x5CB8B8C8, cancel);
            return;
        }
        if (item.widget == null) c.centered(Canvas.say("stays_in_library"), Canvas.MIDDLE, y + 11.5F, 0.4F, 0xFFC8C8CE);
        float half = (wide - 9) / 2;
        Shade.choice(c, "cancel", x + 3, y + high - 14, half, 0x5CB8B8C8, cancel);
        Shade.choice(c, "remove", x + 6 + half, y + high - 14, half, Canvas.RED, () -> remove(item));
    }

    // ---------------------------------------------------------------- the looks of the icons

    private static final float LOOK_TOP = 100, SLIDER_Y = LOOK_TOP + 41, SLIDER_STEP = 6.6F;
    private static float SLIDER_X, SLIDER_WIDE;

    static {
        Canvas.fit(() -> {
            SLIDER_WIDE = Math.min(Canvas.WIDTH, 104) - 18;
            SLIDER_X = Canvas.MIDDLE - SLIDER_WIDE / 2;
        });
    }

    private int slider(Vector2f point) {
        if (phone.look().icons != Look.Icons.TINTED || point.x < SLIDER_X - 3 || point.x > SLIDER_X + SLIDER_WIDE + 3) return -1;
        int at = (int) Math.floor((point.y - SLIDER_Y + SLIDER_STEP / 2) / SLIDER_STEP);
        return at == 0 || at == 1 ? at : -1;
    }

    /** The upper one is for the color, and the lower one for how strong it is. */
    private void slide(int which, float to) {
        Look look = phone.look();
        float[] was = java.awt.Color.RGBtoHSB(look.tint >> 16 & 255, look.tint >> 8 & 255, look.tint & 255, null);
        look.tint = which == 0 ? color(Math.min(to, 0.999F), Math.max(was[1], 0.05F)) : color(was[0], Math.max(to, 0.02F));
        phone.settings.changed();
    }

    private static int color(float hue, float strong) {
        return 0xFF000000 | java.awt.Color.HSBtoRGB(hue, strong, 1);
    }

    /** From below, on glass, with what the icons behind it would look like. */
    private void looks(Canvas c) {
        boolean open = over == Over.LOOK;
        Look look = phone.look();
        boolean tinted = look.icons == Look.Icons.TINTED;
        c.cover();
        c.lower((1 - looks.part) * (Canvas.BOTTOM - LOOK_TOP), () -> {
            float x = SHEET_X + 1.5F, wide = SHEET_WIDE - 3, high = Canvas.BOTTOM - 1.5F - LOOK_TOP;
            c.glass(x, LOOK_TOP, wide, high, Canvas.ROUND - 1.5F, 0xA62A2A30);
            c.boldCentered(Canvas.say("customize"), Canvas.MIDDLE, LOOK_TOP + 4, 0.5F, Canvas.WHITE);
            press(c, open, SHEET_X + 5, () -> phone.dark(!look.dark));
            c.mark(Canvas.isDark() ? Canvas.Mark.MOON : Canvas.Mark.SUN, SHEET_X + 5.5F, LOOK_TOP + 3, 5.4F, 0xD9FFFFFF);
            press(c, open, SHEET_X + SHEET_WIDE - 13.5F, () -> {
                look.large = !look.large;
                phone.settings.changed();
            });
            float right = SHEET_X + SHEET_WIDE - 6;
            c.box(right - 7.2F, LOOK_TOP + 5.6F, 2.2F, 2.2F, 0.6F, look.large ? 0x80FFFFFF : Canvas.WHITE);
            c.box(right - 4.4F, LOOK_TOP + 3.4F, 4.4F, 4.4F, 1.2F, look.large ? Canvas.WHITE : 0x80FFFFFF);
            c.box(right - 3.8F, LOOK_TOP + 4, 3.2F, 3.2F, 0.8F, 0xFF3C3C42);
            float size = 11.2F, y = LOOK_TOP + (tinted ? 13 : 18);
            Look.Icons[] all = Look.Icons.values();
            for (int i = 0; i < all.length; i++) {
                Look.Icons one = all[i];
                float middle = Canvas.MIDDLE + (i - 1.5F) * SHEET_WIDE * 0.2222F;
                boolean lit = open && c.lit(c.spot(middle - 7.5F, y - 1, 15, 22, () -> {
                    look.icons = one;
                    phone.settings.changed();
                }));
                c.dressed(App.WEATHER, one, look.tint, middle - size / 2, y, size);
                if (one == look.icons) c.box(middle - 7, y + size + 2.4F, 14, 5.4F, 2.7F, 0x40FFFFFF);
                if (one == look.icons || lit) c.boldCentered(one.title(), middle, y + size + 3.9F, 0.33F, Canvas.WHITE);
                else c.centered(Letters.SEMIBOLD.of(one.title()), middle, y + size + 3.9F, 0.33F, 0xB3FFFFFF);
            }
            if (!tinted) return;
            float[] now = java.awt.Color.RGBtoHSB(look.tint >> 16 & 255, look.tint >> 8 & 255, look.tint & 255, null);
            int parts = 12;
            for (int i = 0; i < parts; i++) {
                float from = SLIDER_X + SLIDER_WIDE * i / parts, step = SLIDER_WIDE / parts;
                c.across(from, SLIDER_Y - 1.1F, step + 0.05F, 2.2F, 0, color((float) i / parts, 0.85F), color(Math.min(0.999F, (i + 1F) / parts), 0.85F));
            }
            c.disc(SLIDER_X, SLIDER_Y, 1.1F, color(0, 0.85F));
            c.disc(SLIDER_X + SLIDER_WIDE, SLIDER_Y, 1.1F, color(0, 0.85F));
            c.across(SLIDER_X - 1.1F, SLIDER_Y + SLIDER_STEP - 1.1F, SLIDER_WIDE + 2.2F, 2.2F, 1.1F, Canvas.WHITE, color(now[0], 1));
            for (int i = 0; i < 2; i++) {
                float at = SLIDER_X + SLIDER_WIDE * now[i], line = SLIDER_Y + i * SLIDER_STEP;
                c.disc(at, line, 2.3F, Canvas.WHITE);
                c.disc(at, line, 1.7F, i == 0 ? color(now[0], 0.85F) : look.tint);
            }
        });
    }

    private static void press(Canvas c, boolean open, float x, Runnable action) {
        if (open && c.lit(c.spot(x - 1, LOOK_TOP + 1, 10, 9, action))) c.box(x - 0.5F, LOOK_TOP + 1.7F, 8, 8, 4, 0x26FFFFFF);
    }

    // ---------------------------------------------------------------- the wallpaper

    /** Everything about the icons, from below. */
    void customize() {
        over = Over.LOOK;
    }

    /** What the icons are on, which can be soft so they're easier to see. */
    void behind(Canvas c) {
        if (phone.look().blur) c.frost(Canvas.wall, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
        else wallpaper(c);
    }

    void wallpaper(Canvas c) {
        Wallpaper.draw(c, phone, Wallpaper.now(phone), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
    }
}
