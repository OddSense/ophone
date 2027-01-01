package com.studiobing.ophone;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutTest {
    /** Nothing's on top of something else or next to the page, and no app is there twice. */
    private static Map<App, Integer> check(Layout layout, String after) {
        Map<App, Integer> apps = new EnumMap<>(App.class);
        assertTrue(layout.dock.size() <= Layout.DOCK, after);
        assertFalse(layout.pages.isEmpty(), after);
        for (List<Layout.Item> page : layout.pages) {
            boolean[] taken = new boolean[Layout.ACROSS * Layout.DOWN];
            for (Layout.Item item : page) {
                assertTrue(item.x >= 0 && item.y >= 0 && item.x + item.wide() <= Layout.ACROSS && item.y + item.high() <= Layout.DOWN, after);
                for (int y = item.y; y < item.y + item.high(); y++) {
                    for (int x = item.x; x < item.x + item.wide(); x++) {
                        assertFalse(taken[y * Layout.ACROSS + x], after + ": twice at " + x + ", " + y);
                        taken[y * Layout.ACROSS + x] = true;
                    }
                }
            }
        }
        for (Layout.Item item : layout.all()) {
            if (item.app != null) apps.merge(item.app, 1, Integer::sum);
            if (item.apps != null) {
                assertTrue(item.apps.size() <= Layout.IN_FOLDER, after);
                for (App app : item.apps) apps.merge(app, 1, Integer::sum);
            }
        }
        apps.forEach((app, count) -> {
            assertEquals(1, count, after + ": " + app);
            assertTrue(layout.has(app), after + ": " + app + " isn't installed");
        });
        return apps;
    }

    @Test
    void fresh() {
        Map<App, Integer> apps = check(Layout.fresh(List.of()), "new");
        for (App app : App.values()) assertEquals(!app.extra(), apps.containsKey(app), app + "");
        assertTrue(App.YOUTUBE.extra() && App.TIKTOK.extra() && App.INSTAGRAM.extra() && App.DISCORD.extra() && !App.GOOGLE.extra(), "Google comes with the phone");
        apps = check(Layout.fresh(List.of(App.YOUTUBE, App.DISCORD)), "with two");
        assertTrue(apps.containsKey(App.YOUTUBE) && apps.containsKey(App.DISCORD) && !apps.containsKey(App.TIKTOK));
    }

    /** A lot of moving around, like from somebody who never makes up their mind. */
    @Test
    void anything() {
        Random random = new Random(3);
        for (int round = 0; round < 60; round++) {
            Layout layout = Layout.fresh(List.of());
            for (int step = 0; step < 250; step++) {
                List<Layout.Item> all = layout.all();
                Layout.Item one = all.get(random.nextInt(all.size())), other = all.get(random.nextInt(all.size()));
                int count = check(layout, "before").size(), what = random.nextInt(8), widgets = (int) all.stream().filter(item -> item.widget != null).count();
                App extra = List.of(App.YOUTUBE, App.TIKTOK, App.INSTAGRAM, App.DISCORD).get(random.nextInt(4));
                String after = round + "/" + step + ", " + what;
                switch (what) {
                    case 0 -> layout.fold(one, other, "Folder");
                    case 1 -> layout.dock(one, random.nextInt(5));
                    case 2 -> {
                        // Dragged over a few places and back again changes nothing.
                        String was = new Gson().toJson(layout);
                        Layout.Before before = layout.before();
                        for (int i = 0; i < 5; i++) {
                            layout.put(one, random.nextInt(layout.pages.size() + 1), random.nextInt(4), random.nextInt(6), -1, -1);
                            check(layout, after);
                            layout.back(before);
                        }
                        assertEquals(was, new Gson().toJson(layout), after);
                    }
                    case 3 -> {
                        boolean there = layout.has(extra);
                        if (there) layout.uninstall(extra);
                        else layout.install(extra);
                        count += there ? -1 : 1;
                    }
                    case 4 -> {
                        if (widgets < 6) layout.add(some(layout, random), 0);
                    }
                    default -> {
                        int page = layout.page(one), to = random.nextInt(Math.min(layout.pages.size() + 1, Layout.PAGES));
                        layout.put(one, to, random.nextInt(4), random.nextInt(6), page == to ? one.x : -1, one.y);
                    }
                }
                layout.tidy();
                assertEquals(count, check(layout, after).size(), after + ": an app is lost");
                // The next time it's all still there.
                String saved = new Gson().toJson(layout);
                assertEquals(saved, new Gson().toJson(new Gson().fromJson(saved, Layout.class).mended()), after);
            }
        }
    }

    @Test
    void room() {
        Layout layout = Layout.fresh(List.of());
        Layout.Item photos = layout.with(App.PHOTOS), notes = layout.with(App.NOTES), maps = layout.with(App.MAPS), weather = layout.with(App.WEATHER);
        assertNotNull(photos);
        // One page can be full, so this makes some room first.
        layout.pages.getFirst().removeLast();
        assertEquals("0,3 2,2 3,2 1,3", at(maps) + " " + at(photos) + " " + at(weather) + " " + at(notes));
        // To the front, and the others close the gap.
        layout.put(notes, 0, 0, 2, notes.x, notes.y);
        assertEquals("1,3 3,2 0,3 0,2", at(maps) + " " + at(photos) + " " + at(weather) + " " + at(notes));
        // Somewhere with nothing around.
        layout.put(notes, 0, 3, 5, notes.x, notes.y);
        assertEquals("1,3 3,2 0,3 3,5", at(maps) + " " + at(photos) + " " + at(weather) + " " + at(notes));
        layout.fold(notes, photos, "Creativity");
        assertEquals(List.of(App.PHOTOS, App.NOTES), photos.apps);
        assertFalse(layout.dock(layout.with(App.SETTINGS), 0), "it's full");
        assertFalse(layout.dock(layout.pages.getFirst().getFirst(), 0));
    }

    /** Any widget in any size it has, of an app that's there. */
    private static Layout.Item some(Layout layout, Random random) {
        List<Layout.Widget> all = java.util.Arrays.stream(Layout.Widget.values()).filter(one -> layout.has(one.app)).toList();
        Layout.Widget widget = all.get(random.nextInt(all.size()));
        return Layout.Item.of(widget, widget.sizes.get(random.nextInt(widget.sizes.size())));
    }

    private static String at(Layout.Item item) {
        return item.x + "," + item.y;
    }

    /** Files from other versions, or changed by hand. */
    @Test
    void mended() {
        for (String file : new String[]{"{}", "{\"pages\":null,\"dock\":null,\"known\":null,\"installed\":null}", "{\"pages\":[[null,{\"app\":\"NOPE\"},{\"app\":\"MAPS\",\"x\":0,\"y\":0},{\"app\":\"MAPS\",\"x\":1,\"y\":0},{\"app\":\"PHOTOS\",\"x\":0,\"y\":0},{\"app\":\"YOUTUBE\",\"x\":2}]]}",
            "{\"pages\":[[{\"widget\":\"MAPS\",\"large\":true,\"x\":3,\"y\":9},{\"apps\":[],\"folder\":null},{\"apps\":[\"NOTES\",null,\"NOTES\"]}],[]],\"dock\":[{\"widget\":\"WEATHER\"},{\"app\":\"CALLS\"}]}"}) {
            Layout layout = new Gson().fromJson(file, Layout.class).mended();
            Map<App, Integer> apps = check(layout, file);
            for (App app : App.values()) assertEquals(!app.extra(), apps.containsKey(app), file + " " + app);
        }
        // What somebody has taken off the home screen stays off, but something new comes.
        Layout layout = Layout.fresh(List.of());
        layout.take(layout.with(App.PHOTOS));
        layout.take(layout.with(App.CALCULATOR));
        layout.known.remove(App.CALCULATOR);
        layout = new Gson().fromJson(new Gson().toJson(layout), Layout.class).mended();
        assertNull(layout.with(App.PHOTOS));
        assertNotNull(layout.with(App.CALCULATOR));
    }
}
