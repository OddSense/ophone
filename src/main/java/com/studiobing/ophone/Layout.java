package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What's on the home screen and where. Things stay where somebody puts them, also with gaps between them, and what was there makes room.
 * Nothing in here knows how it looks.
 */
final class Layout {
    static final int ACROSS = 4, DOWN = 6, DOCK = 4, IN_FOLDER = 9, PAGES = 9;

    /** How much of the screen a widget takes. */
    enum Size {
        SMALL(2, 2), MEDIUM(4, 2), LARGE(4, 4);

        final int wide, high;

        Size(int wide, int high) {
            this.wide = wide;
            this.high = high;
        }
    }

    /** All of them, in the order they have in the list of an app. */
    enum Widget {
        WEATHER(App.WEATHER, Size.values()), MAPS(App.MAPS, Size.values()), NOTES(App.NOTES, Size.values()), FITNESS(App.FITNESS, Size.SMALL, Size.MEDIUM),
        UP_NEXT(App.CALENDAR, Size.values()), MONTH(App.CALENDAR, Size.SMALL), CITY(App.CLOCK, Size.SMALL), CITIES(App.CLOCK, Size.MEDIUM),
        PHOTOS(App.PHOTOS, Size.values()), BATTERIES(App.SETTINGS, Size.SMALL, Size.MEDIUM), CONTACT(App.CONTACTS, Size.SMALL), CONTACTS(App.CONTACTS, Size.MEDIUM),
        JUKEBOX(App.JUKEBOX, Size.values()), TODAY(App.STORE, Size.values()), SUGGESTIONS(App.SETTINGS, Size.MEDIUM), GOOGLE(App.GOOGLE, Size.SMALL, Size.MEDIUM),
        APPLEMUSIC(App.APPLEMUSIC, Size.SMALL, Size.MEDIUM), SPOTIFY(App.SPOTIFY, Size.SMALL, Size.MEDIUM), YTMUSIC(App.YTMUSIC, Size.SMALL, Size.MEDIUM),
        YOUTUBE(App.YOUTUBE, Size.MEDIUM), CHATGPT(App.CHATGPT, Size.SMALL, Size.MEDIUM), CLAUDE(App.CLAUDE, Size.SMALL, Size.MEDIUM),
        REMINDERS(App.REMINDERS, Size.values()), SCREEN_TIME(App.SETTINGS, Size.values()), PEOPLE(App.FINDMY, Size.SMALL, Size.MEDIUM), PETS(App.FINDMY, Size.SMALL, Size.MEDIUM),
        TRADES(App.WALLET, Size.MEDIUM), SHAZAM(App.SHAZAM, Size.SMALL, Size.MEDIUM);

        final App app;
        final List<Size> sizes;

        Widget(App app, Size... sizes) {
            this.app = app;
            this.sizes = List.of(sizes);
        }

        /** What's below it, which is its app. These don't really have one. */
        String title() {
            return app == App.SETTINGS ? name(this) : app.title();
        }

        /** Its own name, as an app can have more than one. */
        static String name(Widget widget) {
            return Canvas.say("widget." + widget.name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** An app, a folder, or a widget. */
    static final class Item {
        @Nullable App app;
        /** The name and what's in it, for a folder. */
        @Nullable String folder;
        @Nullable List<App> apps;
        @Nullable Widget widget;
        /** As wide as the screen, and also twice as high. */
        boolean large, huge;
        /** On its page, from the top left. At the bottom only the order counts. */
        int x, y;

        static Item of(App app) {
            Item item = new Item();
            item.app = app;
            return item;
        }

        static Item of(Widget widget, boolean large) {
            Item item = new Item();
            item.widget = widget;
            item.large = large;
            return item;
        }

        static Item of(Widget widget, Size size) {
            Item item = of(widget, size != Size.SMALL);
            item.huge = size == Size.LARGE;
            return item;
        }

        static Item folder(String name, App... apps) {
            Item item = new Item();
            item.folder = name;
            item.apps = new ArrayList<>(List.of(apps));
            return item;
        }

        Item at(int x, int y) {
            this.x = x;
            this.y = y;
            return this;
        }

        Size size() {
            return huge ? Size.LARGE : large ? Size.MEDIUM : Size.SMALL;
        }

        int wide() {
            return widget == null ? 1 : size().wide;
        }

        int high() {
            return widget == null ? 1 : size().high;
        }

        boolean small() {
            return widget == null;
        }

        boolean has(int cellX, int cellY) {
            return cellX >= x && cellX < x + wide() && cellY >= y && cellY < y + high();
        }

        private int order() {
            return y * ACROSS + x;
        }
    }

    List<List<Item>> pages = new ArrayList<>();
    List<Item> dock = new ArrayList<>();
    /** The apps there were when this was saved. Others came with an update, so they still have to be put somewhere. */
    Set<App> known = EnumSet.noneOf(App.class);
    /** What's from the App Store. */
    Set<App> installed = EnumSet.noneOf(App.class);

    /** How a new phone comes: with the usual apps, and these ones from the App Store. */
    static Layout fresh(Collection<App> installed) {
        Layout layout = new Layout();
        List<Item> page = new ArrayList<>();
        page.add(Item.of(Widget.WEATHER, false).at(0, 0));
        page.add(Item.of(Widget.MAPS, false).at(2, 0));
        layout.pages.add(page);
        for (App app : new App[]{App.CALENDAR, App.CLOCK, App.PHOTOS, App.WEATHER, App.MAPS, App.NOTES, App.JUKEBOX, App.STORE, App.FITNESS, App.CONTACTS, App.MEMOS, App.SETTINGS, App.CALCULATOR, App.FINDMY, App.REMINDERS, App.WALLET, App.SHAZAM, App.FREEFORM, App.COMPASS, App.MEASURE, App.CLIPS, App.CUBIT, App.DEBUGGER}) layout.add(Item.of(app), 0);
        for (App app : installed) if (app.extra()) layout.install(app);
        for (App app : new App[]{App.CALLS, App.GOOGLE, App.MESSAGES, App.CAMERA}) layout.dock.add(Item.of(app));
        layout.known = EnumSet.allOf(App.class);
        return layout;
    }

    /** Takes out whatever can't be, as the file may be from another version or changed by hand. */
    Layout mended() {
        Layout good = new Layout();
        if (installed != null) for (App app : installed) if (app != null && app.extra()) good.installed.add(app);
        Set<App> seen = EnumSet.noneOf(App.class);
        if (dock != null) for (Item item : dock) if (good.fine(item, seen) && item.small() && good.dock.size() < DOCK) good.dock.add(item);
        List<Item> lost = new ArrayList<>();
        if (pages != null) for (List<Item> page : pages) {
            if (page == null) continue;
            List<Item> next = new ArrayList<>();
            good.pages.add(next);
            for (Item item : page) {
                if (!good.fine(item, seen)) continue;
                if (good.fits(next, item, item.x, item.y)) next.add(item);
                else lost.add(item);
            }
        }
        if (good.pages.isEmpty()) good.pages.add(new ArrayList<>());
        for (Item item : lost) good.add(item, 0);
        if (known != null) good.known.addAll(known.stream().filter(java.util.Objects::nonNull).toList());
        for (App app : App.values()) if (!app.extra() && !good.known.contains(app) && !seen.contains(app)) good.add(Item.of(app), 0);
        good.known = EnumSet.allOf(App.class);
        good.tidy();
        return good;
    }

    private boolean fine(@Nullable Item item, Set<App> seen) {
        if (item == null) return false;
        if (item.widget != null) {
            item.app = null;
            item.folder = null;
            item.apps = null;
            // The file can say a size that it doesn't come in.
            if (!item.widget.sizes.contains(item.size())) {
                Size size = item.widget.sizes.getFirst();
                item.large = size != Size.SMALL;
                item.huge = size == Size.LARGE;
            }
            return has(item.widget.app);
        }
        if (item.apps != null) {
            item.app = null;
            if (item.folder == null) item.folder = "";
            item.apps = new ArrayList<>(item.apps);
            item.apps.removeIf(app -> app == null || !has(app) || !seen.add(app));
            while (item.apps.size() > IN_FOLDER) seen.remove(item.apps.removeLast());
            return !item.apps.isEmpty();
        }
        return item.app != null && has(item.app) && seen.add(item.app);
    }

    // ---------------------------------------------------------------- the apps from the App Store

    boolean has(App app) {
        return !app.extra() || installed.contains(app);
    }

    void install(App app) {
        if (app.extra() && installed.add(app)) add(Item.of(app), 0);
    }

    void uninstall(App app) {
        if (!installed.remove(app)) return;
        // Its widgets go with it.
        for (List<Item> page : pages) page.removeIf(item -> item.widget != null && item.widget.app == app);
        Item there = with(app);
        if (there == null) return;
        if (there.apps == null) take(there);
        else there.apps.remove(app);
    }

    // ---------------------------------------------------------------- finding things

    @Nullable Item at(int page, int x, int y) {
        if (page < 0 || page >= pages.size()) return null;
        for (Item item : pages.get(page)) if (item.has(x, y)) return item;
        return null;
    }

    /** The one that has an app, which can be a folder. */
    @Nullable Item with(App app) {
        for (Item item : all()) if (item.app == app || item.apps != null && item.apps.contains(app)) return item;
        return null;
    }

    List<Item> all() {
        List<Item> all = new ArrayList<>(dock);
        for (List<Item> page : pages) all.addAll(page);
        return all;
    }

    /** The page something's on, or -1 at the bottom and nowhere. */
    int page(Item item) {
        for (int i = 0; i < pages.size(); i++) if (pages.get(i).contains(item)) return i;
        return -1;
    }

    private static boolean fits(List<Item> page, Item item, int x, int y) {
        if (x < 0 || y < 0 || x + item.wide() > ACROSS || y + item.high() > DOWN || !item.small() && x % 2 != 0) return false;
        for (Item one : page) {
            if (one != item && x < one.x + one.wide() && one.x < x + item.wide() && y < one.y + one.high() && one.y < y + item.high()) return false;
        }
        return true;
    }

    /** The first free place on a page, or null. */
    private static int @Nullable [] free(List<Item> page, Item item) {
        return near(page, item, 0);
    }

    /** The free place that's closest to another one, counted like somebody reads. */
    private static int @Nullable [] near(List<Item> page, Item item, int order) {
        int[] best = null;
        int least = Integer.MAX_VALUE;
        for (int i = 0; i < ACROSS * DOWN; i++) {
            int away = Math.abs(i - order);
            if (away >= least || !fits(page, item, i % ACROSS, i / ACROSS)) continue;
            least = away;
            best = new int[]{i % ACROSS, i / ACROSS};
        }
        return best;
    }

    // ---------------------------------------------------------------- changing it

    /** Everything as it was, to go back to while something's being dragged around. */
    record Before(List<List<Item>> pages, List<Item> dock, Map<Item, int[]> places) {
    }

    Before before() {
        List<List<Item>> copy = new ArrayList<>();
        Map<Item, int[]> places = new IdentityHashMap<>();
        for (List<Item> page : pages) copy.add(new ArrayList<>(page));
        for (Item item : all()) places.put(item, new int[]{item.x, item.y});
        return new Before(copy, new ArrayList<>(dock), places);
    }

    void back(Before before) {
        pages = new ArrayList<>();
        for (List<Item> page : before.pages) pages.add(new ArrayList<>(page));
        dock = new ArrayList<>(before.dock);
        before.places.forEach((item, at) -> item.at(at[0], at[1]));
    }

    void take(Item item) {
        dock.remove(item);
        for (List<Item> page : pages) page.remove(item);
    }

    /** Puts it in the first free place from a page on, and makes another page if there's none. Returns that page. */
    int add(Item item, int from) {
        for (int i = Math.max(0, from); ; i++) {
            if (i >= pages.size()) pages.add(new ArrayList<>());
            int[] at = free(pages.get(i), item);
            if (at == null) continue;
            pages.get(i).add(item.at(at[0], at[1]));
            return i;
        }
    }

    /** Among the ones at the bottom. */
    boolean dock(Item item, int at) {
        if (!item.small() || !dock.contains(item) && dock.size() >= DOCK) return false;
        take(item);
        dock.add(Within.of(at, 0, dock.size()), item);
        return true;
    }

    /**
     * Puts it on a page, and what's in the way moves over. An icon pushes the ones between it and the nearest gap along, like a row of people making
     * room for one more. Around a widget, icons go to the nearest free places.
     *
     * @param gapX where it came from if that was on the same page, which is the gap to close, or -1
     * @return false if there's no room, and then nothing has changed
     */
    boolean put(Item item, int page, int x, int y, int gapX, int gapY) {
        if (page < 0 || page > pages.size() || page >= PAGES) return false;
        Before before = before();
        take(item);
        if (page == pages.size()) pages.add(new ArrayList<>());
        List<Item> on = pages.get(page);
        x = Within.of(x, 0, ACROSS - item.wide());
        y = Within.of(y, 0, DOWN - item.high());
        if (!item.small()) x -= x % 2;
        if (fits(on, item, x, y)) {
            on.add(item.at(x, y));
            return true;
        }
        if (item.small()) {
            Item there = at(page, x, y);
            if (there == null || !there.small()) {
                int[] near = near(on, item, y * ACROSS + x);
                if (near == null) {
                    back(before);
                    return false;
                }
                on.add(item.at(near[0], near[1]));
                return true;
            }
            squeeze(item, page, y * ACROSS + x, gapX < 0 ? -1 : gapY * ACROSS + gapX);
            return true;
        }
        List<Item> moved = new ArrayList<>();
        Map<Item, Integer> were = new HashMap<>();
        for (Item one : on) {
            if (x < one.x + one.wide() && one.x < x + item.wide() && y < one.y + one.high() && one.y < y + item.high()) {
                moved.add(one);
                were.put(one, one.order());
            }
        }
        on.removeAll(moved);
        on.add(item.at(x, y));
        // The large ones first, as they need the most room.
        moved.sort(Comparator.comparingInt((Item one) -> -one.wide() * one.high()).thenComparingInt(were::get));
        for (Item one : moved) {
            int[] near = near(on, one, one.small() || gapX < 0 ? were.get(one) : gapY * ACROSS + gapX);
            if (near != null) on.add(one.at(near[0], near[1]));
            else add(one, page + 1);
        }
        return true;
    }

    /** One more icon in a place that's taken by another. */
    private void squeeze(Item item, int page, int at, int gap) {
        List<Item> on = pages.get(page);
        Item[] cells = new Item[ACROSS * DOWN];
        List<Integer> places = new ArrayList<>();
        for (int i = 0; i < cells.length; i++) {
            Item there = at(page, i % ACROSS, i / ACROSS);
            if (there != null && !there.small()) continue;
            cells[i] = there;
            places.add(i);
        }
        int to = places.indexOf(at), from = gap >= 0 ? places.indexOf(gap) : -1, empty = -1;
        // The first gap on the way to where it came from, which can be nearer than that.
        if (from >= 0) for (int i = to; empty < 0 && i != from + Integer.signum(from - to); i += Integer.signum(from - to)) if (cells[places.get(i)] == null) empty = i;
        for (int i = to; empty < 0 && i < places.size(); i++) if (cells[places.get(i)] == null) empty = i;
        for (int i = to; empty < 0 && i >= 0; i--) if (cells[places.get(i)] == null) empty = i;
        if (empty < 0) {
            // Nothing's free, so the last one goes to the next page.
            empty = places.size() - 1;
            Item last = cells[places.get(empty)];
            on.remove(last);
            if (page + 1 < pages.size() && at(page + 1, 0, 0) instanceof Item first && first.small()) put(last, page + 1, 0, 0, -1, -1);
            else add(last, page + 1);
        }
        int step = empty > to ? -1 : 1;
        for (int i = empty; i != to; i += step) {
            Item next = cells[places.get(i + step)];
            next.at(places.get(i) % ACROSS, places.get(i) / ACROSS);
        }
        on.add(item.at(at % ACROSS, at / ACROSS));
    }

    /** Whether something can go into the same folder as something else, or make one with it. */
    static boolean folds(Item item, Item onto) {
        return item != onto && item.app != null && (onto.app != null || onto.apps != null && onto.apps.size() < IN_FOLDER);
    }

    /** One app on another one makes a folder. */
    void fold(Item item, Item onto, String name) {
        if (!folds(item, onto)) return;
        take(item);
        if (onto.apps == null) {
            onto.apps = new ArrayList<>(List.of(onto.app));
            onto.folder = name;
            onto.app = null;
        }
        onto.apps.add(item.app);
    }

    /** Folders with nothing in them and pages with nothing on them go away. */
    void tidy() {
        dock.removeIf(item -> item.apps != null && item.apps.isEmpty());
        for (List<Item> page : pages) page.removeIf(item -> item.apps != null && item.apps.isEmpty());
        pages.removeIf(List::isEmpty);
        if (pages.isEmpty()) pages.add(new ArrayList<>());
    }
}
