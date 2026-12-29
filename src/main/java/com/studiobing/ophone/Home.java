package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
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
    /** From one icon to the next, and where the middle of the first one is. All of it is measured on a real iPhone. */
    static final float STEP = 15.7F, ROW = 17.9F, BAR = 2.3F;
    private static final float FIRST_X = Canvas.MIDDLE - 1.5F * STEP, FIRST_Y = Canvas.Y + 20.9F, DOCK_Y = Canvas.BOTTOM - 12.5F;
    /** Large ones have no names below them, and keep their middle. */
    static float ICON, GAP, LEFT, FIRST, DOCK;

    static {
        measure(false);
    }

    static void measure(boolean large) {
        ICON = large ? 13.6F : 11.6F;
        GAP = STEP - ICON;
        LEFT = FIRST_X - ICON / 2;
        FIRST = FIRST_Y - ICON / 2;
        DOCK = DOCK_Y - ICON / 2;
    }

    /** The glass below the apps at the bottom. */
    private static final float DOCK_TOP = DOCK_Y - (Canvas.BOTTOM - BAR - DOCK_Y);
    private static final float LABEL = 0.265F, TAP = 2.5F, SHEET = 22;
    /** How round a widget is. */
    static final float WIDGET = 6;
    /** How long to hold until everything shakes, until something makes room, until a folder opens for an app, and until the next page comes. */
    private static final int HOLD = 450, ROOM = 170, FOLD = 380, TURN = 550, FLIP = 280, ARRIVES = 1900;
    private static final float FOLDER_X = Canvas.MIDDLE - 29, FOLDER_Y = 50, FOLDER_WIDE = 58, FOLDER_HIGH = 63, FOLDER_STEP = 17.5F;
    private static final float BOX = 28, BOX_ICON = 10.6F, BOX_GAP = (BOX - 2 * BOX_ICON) / 3, BOX_SMALL = 4.8F, BOX_ROW = 35.4F, BOX_FIRST = 28, BOX_LEFT = Canvas.MIDDLE - BOX - 1.9F, BOX_STEP = BOX + 3.8F;
    /** The buttons while everything shakes, next to the island. */
    private static final float PILL_Y = Canvas.Y + 3, PILL_WIDE = 17, PILL_HIGH = 8;

    /** Where something is, and how round. */
    record Place(float x, float y, float wide, float high, float round) {
        static Place icon(float x, float y, float size) {
            return new Place(x, y, size, size, size * Canvas.BEND);
        }

        /** Right on it, or on its name. */
        boolean near(float atX, float atY) {
            return atX >= x - 0.3F && atX < x + wide + 0.3F && atY >= y - 0.3F && atY < y + high + 0.3F
                || !phoneLarge && wide > BOX_ICON + 0.1F && Math.abs(atX - x - wide / 2) < wide / 2 + 0.5F && atY >= y + high && atY < y + high + 4.2F;
        }
    }

    /** Whether the icons are the large ones, which have no names. */
    private static boolean phoneLarge;

    /** What's under a finger. In a folder and in the App Library there's only the app. */
    private record Touch(Layout.@Nullable Item item, @Nullable App app, Place place) {
    }

    /** One of the App Library. */
    private record Box(String title, List<App> apps) {
    }

    /** Where something would go if it was let go. The bottom is page -1. */
    private record Aim(Layout.@Nullable Item onto, int page, int x, int y) {
    }

    private enum Over {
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
    private final Pull sheet = new Pull();
    private final Page.Scroll widgets = new Page.Scroll(), library = new Page.Scroll();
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
        Kept.write(file, layout);
    }

    // ---------------------------------------------------------------- where things are

    private static float cellX(int x) {
        return LEFT + x * STEP;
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

    /** With fewer than there's room for, they're in the middle. */
    private static float dockX(int at, int count) {
        return Canvas.MIDDLE + (at - (count - 1) / 2F) * STEP - ICON / 2;
    }

    private static Place place(Layout.Item item, float x, float y) {
        return item.small() ? Place.icon(x, y, ICON) : new Place(x, y, wide(item), high(item), WIDGET);
    }

    /** A name under something. A long one gets smaller first, so it stays away from its neighbors. */
    private static void label(Canvas c, String text, float middleX, float y, float room) {
        float size = Math.clamp(room * 0.99F / Math.max(1, c.width(text)), LABEL * 0.82F, LABEL);
        c.clearCentered(Letters.REGULAR.of(c.fit(text, size, room)), middleX, y + (LABEL - size) * 4, size, Canvas.WHITE, 0.07F);
    }

    /** Where it belongs on the glass, or null if its page doesn't show. */
    private @Nullable Place place(Layout.Item item) {
        int dock = layout.dock.indexOf(item);
        if (dock >= 0) return library() ? null : place(item, dockX(dock, layout.dock.size()), DOCK);
        return layout.page(item) == page ? place(item, cellX(item.x), cellY(item.y)) : null;
    }

    private static Place inFolder(int at) {
        return Place.icon(Canvas.MIDDLE - ICON / 2 + (at % 3 - 1) * FOLDER_STEP, FOLDER_Y + 5.5F + at / 3 * ROW, ICON);
    }

    /** One of the small ones that show what's in a folder. */
    private static Place mini(float x, float y, int at) {
        float size = ICON * 0.24F, step = ICON * 0.29F, first = (ICON - 2 * step - size) / 2;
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
        if (place != null) return item.apps == null ? place : mini(place.x, place.y, item.apps.indexOf(app));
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
        return BOX_LEFT + at % 2 * BOX_STEP;
    }

    private float boxY(int at) {
        return BOX_FIRST + at / 2 * BOX_ROW - library.at;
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
            if (page < layout.pages.size()) for (Layout.Item item : layout.pages.get(page)) all.add(new Touch(item, item.app, place(item)));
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
        float to = from - (point.x - start.x) / Canvas.WIDTH, last = layout.pages.size();
        // There's nothing there, so it follows less and less.
        at = to < 0 ? to / 3 : to > last ? last + (to - last) / 3 : to;
    }

    void up(Vector2f point) {
        if (!down) return;
        down = false;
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
            flip(Math.abs(far) > 0.18F ? far > 0 ? 1 : -1 : 0);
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
        else if (on.item != null && on.item.widget != null) {
            Place out = on.place;
            App app = on.item.widget.app;
            phone.open(app);
            widget = out;
            widgetApp = app;
        }
    }

    /** To another page, or back to this one. */
    private void flip(int by) {
        page = Math.clamp(page + by, 0, layout.pages.size());
        widget = null;
    }

    void wheel(double up, double sideways) {
        if (over == Over.WIDGETS) {
            widgets.by((float) -up * 14);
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
        if (over != Over.WIDGETS || down < 0 || from.y < SHEET || from.y > SHEET + 13 && widgets.at > 0) return null;
        return Page.sheet(sheet, Canvas.BOTTOM - SHEET, open -> {
            if (!open) over = Over.NONE;
        });
    }

    /** Whether something on it can be longer than the screen. */
    boolean slides() {
        return over == Over.WIDGETS;
    }

    void slide(float by) {
        widgets.by(by);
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
            page = layout.pages.size() - 1;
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
        return page + 1 < layout.pages.size() || layout.pages.size() < Layout.PAGES && page < layout.pages.size() && layout.pages.get(page).stream().anyMatch(item -> item != held);
    }

    /** Makes room for what's held, wherever it stays for a moment. */
    private void hover() {
        long now = Util.getMeasuringTimeMs();
        if (within) {
            if (finger.x < FOLDER_X - 2 || finger.x > FOLDER_X + FOLDER_WIDE + 2 || finger.y < FOLDER_Y - 3 || finger.y > FOLDER_Y + FOLDER_HIGH + 3) out();
            else {
                int column = Math.clamp(Math.round((finger.x - grabX - Canvas.MIDDLE + ICON / 2 + FOLDER_STEP) / FOLDER_STEP), 0, 2), row = Math.clamp(Math.round((finger.y - grabY - FOLDER_Y - 5.5F) / ROW), 0, 2);
                int to = Math.min(row * 3 + column, folder.apps.size() - 1);
                if (folder.apps.indexOf(held.app) != to) {
                    folder.apps.remove(held.app);
                    folder.apps.add(to, held.app);
                }
            }
            return;
        }
        int edge = finger.x > Canvas.RIGHT - 4.5F ? 1 : finger.x < Canvas.X + 4.5F ? -1 : 0;
        if (edge == 0 || edge < 0 && page == 0 || edge > 0 && !more()) edgeSince = now;
        else if (now - edgeSince > TURN) {
            page += edge;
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
        if (held.small() && y + ICON / 2 > DOCK_TOP) {
            for (int i = 0; i < layout.dock.size(); i++) if (onto(layout.dock.get(i), x, y, dockX(i, layout.dock.size()), DOCK)) return new Aim(layout.dock.get(i), -1, i, 0);
            int count = layout.dock.size() + (layout.dock.contains(held) ? 0 : 1);
            return count > Layout.DOCK ? null : new Aim(null, -1, Math.clamp((int) ((x + ICON / 2 - dockX(0, count) + GAP / 2) / STEP), 0, count - 1), 0);
        }
        int cellX = Math.clamp(Math.round((x - LEFT) / STEP), 0, Layout.ACROSS - held.wide()), cellY = Math.clamp(Math.round((y - FIRST) / ROW), 0, Layout.DOWN - held.high());
        if (!held.small()) cellX = Math.clamp(Math.round((x - LEFT) / STEP / 2) * 2, 0, Layout.ACROSS - held.wide());
        Layout.Item there = layout.at(page, cellX, cellY);
        return new Aim(there != null && onto(there, x, y, cellX(cellX), cellY(cellY)) ? there : null, page, cellX, cellY);
    }

    private boolean onto(Layout.Item there, float x, float y, float atX, float atY) {
        return Layout.folds(held, there) && Math.abs(x - atX) < ICON * 0.33F && Math.abs(y - atY) < ICON * 0.4F;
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
            if (!dock) page = layout.page(let) < 0 ? layout.add(let, Math.min(page, layout.pages.size() - 1)) : layout.page(let);
            seats.put(let, new float[]{finger.x - grabX + (dock ? 0 : at * Canvas.WIDTH), finger.y - grabY});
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
        for (Map.Entry<Layout.Item, float[]> one : seats.entrySet()) {
            int before = were.get(one.getKey()), after = layout.page(one.getKey());
            if (before >= 0 && after >= 0) one.getValue()[0] += (after - before) * Canvas.WIDTH;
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

    /** The phone's put away. */
    void rest() {
        leave();
        arrive();
    }

    boolean typing() {
        return name.focused;
    }

    void type(String text) {
        name.type(text);
    }

    void key(KeyInput input) {
        if (input.isEnter()) named();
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

    private void add(Layout.Widget which, boolean large) {
        over = Over.NONE;
        page = layout.add(Layout.Item.of(which, large), Math.min(page, layout.pages.size() - 1));
        save();
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c) {
        long time = System.nanoTime(), now = Util.getMeasuringTimeMs();
        float seconds = Math.min((time - lastDrawn) / 1e9F, 0.1F);
        lastDrawn = time;
        if (down && !moved && held == null && now - since > HOLD) {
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
        measure(phoneLarge);
        behind(c);
        if (Canvas.isDark() && !Wallpaper.photo(phone.settings.wallpaper())) c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x1F000000);
        // The App Library is on top of a softer wallpaper, and the bottom goes out of its way.
        float shelf = held != null ? 0 : Math.clamp(at - layout.pages.size() + 1, 0, 1);
        if (shelf > 0) {
            c.frost(phone.wall.soft(), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Math.round(255 * shelf) << 24 | 0xFFFFFF);
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x40 * shelf) << 24);
        }
        for (int i = Math.max(0, (int) Math.floor(at)); i <= at + 0.999F && i <= layout.pages.size(); i++) page(c, i, seconds);
        if (shelf < 1) dock(c, -shelf * Canvas.WIDTH, seconds);
        dots(c, shelf);
        if (opened > 0) folder(c, seconds);
        if (editing) {
            pill(c, "edit", Canvas.X + 3.5F, () -> over = Over.MENU);
            pill(c, "done", Canvas.RIGHT - 3.5F - PILL_WIDE, this::done);
        }
        if (held != null) {
            Place at = place(held, finger.x - grabX, finger.y - grabY);
            c.paint.shift(Paint.Shift.around(at.x + at.wide / 2, at.y + at.high / 2, 0, folding == null ? grown : 0.8F, 0));
            picture(c, held, at);
            c.paint.shift(Paint.Shift.NONE);
        }
        if (over == Over.MENU) menu(c);
        if (sheet.part > 0) sheet(c);
        if (looks.part > 0) looks(c);
        if (over == Over.REMOVE && removing != null) question(c);
    }

    /** Moves towards its place. New ones are there right away. */
    private float[] seat(Layout.Item item, float x, float y, float seconds) {
        float[] seat = seats.computeIfAbsent(item, one -> new float[]{x, y});
        seat[0] = Phone.toward(seat[0], x, seconds * 15);
        seat[1] = Phone.toward(seat[1], y, seconds * 15);
        return seat;
    }

    private void page(Canvas c, int i, float seconds) {
        float right = (i - at) * Canvas.WIDTH;
        if (Math.abs(right) >= Canvas.WIDTH) return;
        c.sides(Canvas.X - right, Canvas.RIGHT - right);
        if (i < layout.pages.size()) {
            for (Layout.Item item : List.copyOf(layout.pages.get(i))) {
                if (item == held) continue;
                float[] seat = seat(item, cellX(item.x) + i * Canvas.WIDTH, cellY(item.y), seconds);
                item(c, item, place(item, seat[0] - i * Canvas.WIDTH, seat[1]), right, true);
            }
        } else if (held == null) shelf(c, right);
        c.sides(Canvas.X, Canvas.RIGHT);
        c.paint.shift(Paint.Shift.NONE);
    }

    private void dock(Canvas c, float right, float seconds) {
        c.sides(Canvas.X - right, Canvas.RIGHT - right);
        c.paint.shift(new Paint.Shift(right, 0, 1));
        c.glass(Canvas.X + BAR, DOCK_TOP, Canvas.WIDTH - 2 * BAR, Canvas.BOTTOM - BAR - DOCK_TOP, Canvas.ROUND - BAR, Canvas.isDark() ? 0x40808088 : 0x59FFFFFF);
        int count = layout.dock.size();
        for (int i = 0; i < count; i++) {
            Layout.Item item = layout.dock.get(i);
            if (item == held) continue;
            float[] seat = seat(item, dockX(i, count), DOCK, seconds);
            item(c, item, place(item, seat[0], seat[1]), right, false);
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
            c.glass(place.x - more, place.y - more, ICON + 2 * more, ICON + 2 * more, (ICON + 2 * more) * Canvas.BEND, 0x73FFFFFF);
            if (item.app != null) c.paint.shift(Paint.Shift.around(middleX, middleY, right, 0.8F, angle(item, false)));
        }
        // An open folder is out of its place.
        if (item != closing || opened < 0.02F) picture(c, item, place);
        if (free && !editing && !swiping && right == 0) {
            boolean pressed = down && !moved && touched != null && touched.item == item;
            if (pressed) c.box(place.x, place.y, place.wide, place.high, place.round, 0x4D000000);
            else if (c.mouse != null && !down && place.near(c.mouse.x, c.mouse.y)) c.box(place.x, place.y, place.wide, place.high, place.round, item.small() ? 0x40FFFFFF : 0x24FFFFFF);
        }
        if (label && !(phoneLarge && item.small())) label(c, title(item), middleX, place.y + place.high + (item.small() ? 1.35F : 2.05F), place.wide + (item.small() ? 4.2F : 2));
        if (item.app != null) c.badge(phone.unread(item.app), place.x + ICON + 1.6F, place.y - 1.6F, 0.42F);
        else if (item.apps != null) c.badge(item.apps.stream().mapToInt(phone::unread).sum(), place.x + ICON + 1.6F, place.y - 1.6F, 0.42F);
        if (editing && right == 0) {
            if (over == Over.NONE && folder == null) c.spot(place.x - 3, place.y - 3, 7, 7, () -> {
                removing = item;
                over = Over.REMOVE;
            });
            float middle = 0.6F;
            c.disc(place.x + middle, place.y + middle, 2.6F, 0xF2D5D5DB);
            c.box(place.x + middle - 1.3F, place.y + middle - 0.3F, 2.6F, 0.6F, 0.3F, 0xFF1C1C1E);
        }
    }

    private static String title(Layout.Item item) {
        return item.apps != null ? item.folder : item.app != null ? item.app.title() : item.widget.app.title();
    }

    private void picture(Canvas c, Layout.Item item, Place at) {
        if (item.widget != null) Widgets.draw(c, phone, item.widget, item.large, at.x, at.y, at.wide, at.high);
        else if (item.app != null) {
            c.home(item.app, at.x, at.y, ICON);
            float part = arrived(item.app);
            if (part < 1) {
                c.box(at.x, at.y, ICON, ICON, ICON * Canvas.BEND, 0x99000000);
                c.ring(at.x + ICON / 2, at.y + ICON / 2, 3.6F, 0.9F, part, Canvas.WHITE);
            }
        }
        else {
            c.glass(at.x, at.y, ICON, ICON, ICON * Canvas.BEND, 0x59FFFFFF);
            for (int i = 0; i < item.apps.size(); i++) {
                Place mini = mini(at.x, at.y, i);
                c.home(item.apps.get(i), mini.x, mini.y, mini.wide);
            }
        }
    }

    /** Which page it is. The last one is the App Library. */
    private void dots(Canvas c, float shelf) {
        int count = layout.pages.size() + 1, on = Math.clamp(Math.round(at), 0, count - 1);
        if (shelf >= 1) return;
        float step = 3, x = Canvas.MIDDLE - (count - 1) * step / 2, y = DOCK_TOP - 3.6F;
        for (int i = 0; i < count; i++) c.disc(x + i * step, y, 0.75F, Math.round((i == on ? 255 : 0x73) * (1 - shelf)) << 24 | 0xFFFFFF);
    }

    private void shelf(Canvas c, float right) {
        c.paint.shift(new Paint.Shift(right, 0, 1));
        List<Box> boxes = boxes();
        library.fit((boxes.size() + 1) / 2 * BOX_ROW + 4, Canvas.BOTTOM - BOX_FIRST);
        c.clip(Canvas.TOP + 1, Canvas.BOTTOM);
        c.clearCentered(Letters.SEMIBOLD.of(Canvas.say("app_library")), Canvas.MIDDLE, Canvas.TOP + 4 - library.at, 0.52F, Canvas.WHITE, 0.08F);
        for (int i = 0; i < boxes.size(); i++) {
            if (boxY(i) > Canvas.BOTTOM || boxY(i) + BOX_ROW < Canvas.TOP) continue;
            c.glass(boxX(i), boxY(i), BOX, BOX, 7, 0x40FFFFFF);
            c.clearCentered(Letters.REGULAR.of(boxes.get(i).title), boxX(i) + BOX / 2, boxY(i) + BOX + 1.5F, 0.3F, Canvas.WHITE, 0.07F);
        }
        for (Touch one : shelf()) {
            Place at = one.place;
            c.paint.shift(Paint.Shift.around(at.x + at.wide / 2, at.y + at.high / 2, right, 1, angle(one.app, false)));
            if (at.y > Canvas.BOTTOM || at.y + at.high < Canvas.TOP) continue;
            c.home(one.app, at.x, at.y, at.wide);
            if (right == 0 && !editing && !down && c.mouse != null && at.near(c.mouse.x, c.mouse.y)) c.box(at.x, at.y, at.wide, at.high, at.round, 0x40FFFFFF);
            if (at.wide == BOX_ICON) c.badge(phone.unread(one.app), at.x + at.wide + 1.6F, at.y - 1.6F, 0.42F);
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
        if (opened > 0) c.frost(phone.wall.soft(), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Math.round(255 * opened) << 24 | 0xFFFFFF);
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x38 * opened) << 24);
        if (icon == null || open.apps == null) return;
        if (folder != null) c.cover();
        float size = icon.wide / FOLDER_WIDE;
        size += (1 - size) * opened;
        float x = icon.x + (FOLDER_X - icon.x) * opened, y = icon.y + (FOLDER_Y - icon.y) * opened;
        Paint.Shift whole = new Paint.Shift(x - FOLDER_X * size, y - FOLDER_Y * size, size);
        c.paint.shift(whole);
        c.glass(FOLDER_X, FOLDER_Y, FOLDER_WIDE, FOLDER_HIGH, 9, 0x59FFFFFF);
        for (int i = 0; i < open.apps.size(); i++) {
            App app = open.apps.get(i);
            Place to = inFolder(i);
            float[] seat = inside.computeIfAbsent(app, one -> new float[]{to.x, to.y});
            seat[0] = Phone.toward(seat[0], to.x, seconds * 15);
            seat[1] = Phone.toward(seat[1], to.y, seconds * 15);
            if (within && held != null && held.app == app) continue;
            // Its own turn, and then with the folder.
            float angle = angle(app, false), middleX = seat[0] + ICON / 2, middleY = seat[1] + ICON / 2;
            c.paint.shift(new Paint.Shift(whole.x(), whole.y(), size, middleX, middleY, (float) Math.cos(angle), (float) Math.sin(angle)));
            c.home(app, seat[0], seat[1], ICON);
            if (!editing && !down && c.mouse != null && opened == 1 && to.near(c.mouse.x, c.mouse.y)) c.box(seat[0], seat[1], ICON, ICON, ICON * Canvas.BEND, 0x40FFFFFF);
            label(c, app.title(), middleX, seat[1] + ICON + 1.4F, ICON + 4.2F);
            c.badge(phone.unread(app), seat[0] + ICON + 1.6F, seat[1] - 1.6F, 0.42F);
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
        } else c.clearCentered(Letters.SEMIBOLD.of(c.boldFit(folder.folder, 0.85F, Canvas.WIDTH - 8)), Canvas.MIDDLE, titleY + 2, 0.85F, Canvas.WHITE, 0.1F);
    }

    private void pill(Canvas c, String key, float x, Runnable action) {
        boolean lit = c.lit(c.spot(x - 3, Canvas.Y, PILL_WIDE + 5, Canvas.TOP - Canvas.Y + 1, action));
        c.glass(x, PILL_Y, PILL_WIDE, PILL_HIGH, PILL_HIGH / 2, lit ? 0x73C8C8DC : 0x4DB4B4C8);
        c.boldCentered(Canvas.say(key), x + PILL_WIDE / 2, PILL_Y + 2.6F, 0.4F, Canvas.WHITE);
    }

    private void menu(Canvas c) {
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> over = Over.NONE);
        float x = Canvas.X + 3.5F, y = PILL_Y + PILL_HIGH + 2, wide = 46, row = 12;
        c.glass(x, y, wide, 3 * row, 6, 0xB82A2A30);
        choice(c, Canvas.Mark.APPS, "add_widget", x, y, wide, row, () -> {
            widgets.at = 0;
            over = Over.WIDGETS;
        });
        c.rect(x + 4, y + row, wide - 8, 0.25F, 0x33FFFFFF);
        choice(c, Canvas.Mark.PALETTE, "customize", x, y + row, wide, row, () -> over = Over.LOOK);
        c.rect(x + 4, y + 2 * row, wide - 8, 0.25F, 0x33FFFFFF);
        choice(c, Canvas.Mark.IMAGE, "wallpaper", x, y + 2 * row, wide, row, () -> phone.open(App.SETTINGS, "wallpaper"));
    }

    private static void choice(Canvas c, Canvas.Mark mark, String key, float x, float y, float wide, float high, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, high, action));
        c.mark(mark, x + 4, y + high / 2 - 2.7F, 5.4F, lit ? Canvas.BLUE : Canvas.WHITE);
        c.text(Canvas.say(key), x + 12.5F, y + high / 2 - 1.6F, 0.45F, lit ? Canvas.BLUE : Canvas.WHITE);
    }

    /** Every widget as it would look, from below. */
    private void sheet(Canvas c) {
        boolean open = over == Over.WIDGETS;
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * sheet.part) << 24);
        if (open) {
            c.cover();
            c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> over = Over.NONE);
        }
        c.lower((1 - sheet.part) * (Canvas.BOTTOM - SHEET), () -> gallery(c, open));
    }

    private void gallery(Canvas c, boolean open) {
        float top = SHEET, list = top + 13;
        c.box(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, 9, 0xF21C1C1E);
        // Next to the widgets isn't outside.
        if (open) c.spot(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, () -> {
        });
        c.boldCentered(Canvas.say("widgets"), Canvas.MIDDLE, top + 4.5F, 0.52F, Canvas.WHITE);
        boolean lit = open && c.lit(c.spot(Canvas.RIGHT - 13, top, 13, 12, () -> over = Over.NONE));
        c.box(Canvas.MIDDLE - 5, top + 1.6F, 10, 1, 0.5F, 0x66FFFFFF);
        c.disc(Canvas.RIGHT - 8, top + 6.5F, 3.6F, lit ? 0xFF5A5A5F : Canvas.GRAY);
        c.mark(Canvas.Mark.CROSS, Canvas.RIGHT - 10.3F, top + 4.2F, 4.6F, 0xFFD8D8DE);
        float high = ROW + ICON, each = high + 11;
        widgets.fit(each * 2 * Layout.Widget.values().length + 4, Canvas.BOTTOM - list);
        c.clip(list, Canvas.BOTTOM);
        float y = list + 2 - widgets.at;
        for (Layout.Widget one : Layout.Widget.values()) {
            for (boolean large : new boolean[]{false, true}) {
                float wide = (large ? 3 : 1) * STEP + ICON, x = Canvas.MIDDLE - wide / 2;
                if (y < Canvas.BOTTOM && y + each > list) {
                    boolean over = open && c.lit(c.spot(x, y, wide, high, () -> add(one, large)));
                    Widgets.draw(c, phone, one, large, x, y, wide, high);
                    if (over) c.box(x, y, wide, high, WIDGET, 0x33FFFFFF);
                    c.centered(one.app.title(), Canvas.MIDDLE, y + high + 1.8F, LABEL, Canvas.WHITE);
                }
                y += each;
            }
        }
        c.clip();
    }

    private void question(Canvas c) {
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x66000000);
        Layout.Item item = removing;
        String what = item.app != null ? item.app.title() : Canvas.say(item.apps != null ? "folder" : "widget");
        boolean extra = item.app != null && item.app.extra();
        float wide = Canvas.WIDTH - 12, x = Canvas.X + 6, high = extra ? 52 : item.widget != null ? 27 : 33, y = 81 - high / 2, inside = wide - 8;
        c.glass(x, y, wide, high, 8, 0xB82A2A30);
        c.boldCentered(c.boldFit(Canvas.say("remove_what", what), 0.52F, inside), Canvas.MIDDLE, y + 5, 0.52F, Canvas.WHITE);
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

    private static final float LOOK_TOP = 100, SLIDER_X = Canvas.X + 9, SLIDER_WIDE = Canvas.WIDTH - 18, SLIDER_Y = LOOK_TOP + 41, SLIDER_STEP = 6.6F;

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
            float x = Canvas.X + 1.5F, wide = Canvas.WIDTH - 3, high = Canvas.BOTTOM - 1.5F - LOOK_TOP;
            c.glass(x, LOOK_TOP, wide, high, Canvas.ROUND - 1.5F, 0xA62A2A30);
            c.boldCentered(Canvas.say("customize"), Canvas.MIDDLE, LOOK_TOP + 4, 0.5F, Canvas.WHITE);
            press(c, open, Canvas.X + 5, () -> phone.dark(!look.dark));
            c.mark(Canvas.isDark() ? Canvas.Mark.MOON : Canvas.Mark.SUN, Canvas.X + 5.5F, LOOK_TOP + 3, 5.4F, 0xD9FFFFFF);
            press(c, open, Canvas.RIGHT - 13.5F, () -> {
                look.large = !look.large;
                phone.settings.changed();
            });
            float right = Canvas.RIGHT - 6;
            c.box(right - 7.2F, LOOK_TOP + 5.6F, 2.2F, 2.2F, 0.6F, look.large ? 0x80FFFFFF : Canvas.WHITE);
            c.box(right - 4.4F, LOOK_TOP + 3.4F, 4.4F, 4.4F, 1.2F, look.large ? Canvas.WHITE : 0x80FFFFFF);
            c.box(right - 3.8F, LOOK_TOP + 4, 3.2F, 3.2F, 0.8F, 0xFF3C3C42);
            float size = 11.2F, y = LOOK_TOP + (tinted ? 13 : 18);
            Look.Icons[] all = Look.Icons.values();
            for (int i = 0; i < all.length; i++) {
                Look.Icons one = all[i];
                float middle = Canvas.MIDDLE + (i - 1.5F) * 16;
                boolean lit = open && c.lit(c.spot(middle - 7.5F, y - 1, 15, 22, () -> {
                    look.icons = one;
                    phone.settings.changed();
                }));
                c.dressed(App.WEATHER, one, look.tint, middle - size / 2, y, size);
                if (one == look.icons) c.box(middle - 7, y + size + 2.4F, 14, 5.4F, 2.7F, 0x40FFFFFF);
                if (one == look.icons || lit) c.boldCentered(one.title(), middle, y + size + 3.9F, 0.33F, Canvas.WHITE);
                else c.clearCentered(Letters.SEMIBOLD.of(one.title()), middle, y + size + 3.9F, 0.33F, Canvas.WHITE, 0.05F);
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
