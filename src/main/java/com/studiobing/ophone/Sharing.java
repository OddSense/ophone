package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** What can be done with photos, on a sheet from below: other apps in a row, and everything else in a list. */
final class Sharing {
    private static final float MOST = 124, ROW = 11.2F;
    private final Phone phone;
    private final Consumer<Ask> ask;
    /** Runs once something was done with them, so nothing's chosen anymore. */
    private final Runnable done;
    private final Pull pull = new Pull();
    private final Page.Scroll scroll = new Page.Scroll();
    private List<Path> photos = List.of();
    private boolean open, albums;
    /** As high as what's on it. */
    private float high = MOST;

    Sharing(Phone phone, Consumer<Ask> ask, Runnable done) {
        this.phone = phone;
        this.ask = ask;
        this.done = done;
    }

    void open(List<Path> photos, boolean albums) {
        this.photos = List.copyOf(photos);
        this.albums = albums;
        scroll.at = 0;
        open = !photos.isEmpty();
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

    void slide(float by) {
        scroll.by(by);
    }

    Page.@Nullable Sheet sheet(float down) {
        if (scroll.at > 0 || down < 0) return null;
        return Page.sheet(pull, high, still -> open = still);
    }

    private void act(Runnable what) {
        open = false;
        what.run();
        done.run();
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        float top = Canvas.BOTTOM - high;
        sheet(c, pull.part, high, this::close, () -> {
            c.clip(top + 19, Canvas.BOTTOM);
            if (albums) albums(c, top + 21 - scroll.at);
            else actions(c, top + 21 - scroll.at);
            c.clip();
            head(c, top);
        });
    }

    /** What's behind everything else, on this sheet and on the one for places. */
    static void sheet(Canvas c, float part, float high, Runnable away, Runnable what) {
        if (part < 0.004F) return;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, away);
        float top = Canvas.BOTTOM - high;
        c.lower((1 - part) * high, () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, high + 12, 8.5F, Canvas.isDark() ? 0xFF1C1C1E : 0xFFF2F2F7);
            c.spot(Canvas.X, top, Canvas.WIDTH, high, () -> {
            });
            what.run();
        });
    }

    private void head(Canvas c, float top) {
        Photos.Shown small = phone.photos.small(photos.getFirst());
        if (small != null) PhotosPage.picture(c, small, Canvas.X + 5, top + 6, 11, 11, 2);
        boolean one = photos.size() == 1;
        String title = albums ? Canvas.say("add_to_album") : one ? Canvas.say(Photos.video(photos.getFirst()) ? "video" : "one_photo_title") : Shelf.count(photos);
        String under = one && !albums ? Shelf.date(phone.photos.when(photos.getFirst()).toLocalDate()) : albums ? Shelf.count(photos) : "";
        head(c, top, title, under, this::close);
    }

    /** The words at the top, next to a small picture, and the way out. */
    static void head(Canvas c, float top, String title, String under, Runnable away) {
        c.box(Canvas.MIDDLE - 5, top + 2, 10, 1, 0.5F, Canvas.FAINT);
        c.bold(c.boldFit(title, 0.44F, 36), Canvas.X + 19, top + (under.isEmpty() ? 10 : 7.6F), 0.44F, Canvas.INK);
        if (!under.isEmpty()) c.text(c.fit(under, 0.36F, 36), Canvas.X + 19, top + 12.6F, 0.36F, Canvas.SOFT);
        float middle = Canvas.RIGHT - 9.5F, y = top + 11;
        boolean lit = c.lit(c.spot(middle - 6, y - 6, 12, 12, away));
        c.disc(middle, y, 4.4F, lit ? Canvas.GRAY : Canvas.isDark() ? 0xFF3A3A3C : 0xFFE3E3E8);
        c.mark(Canvas.Mark.CROSS, middle - 2.2F, y - 2.2F, 4.4F, Canvas.SOFT);
    }

    static void app(Canvas c, App app, float middle, float y, Runnable action) {
        boolean lit = c.lit(c.spot(middle - 7.5F, y - 1, 15, 19, action));
        c.icon(app, middle - 5.5F, y, 11);
        if (lit) c.box(middle - 5.5F, y, 11, 11, 11 * Canvas.BEND, 0x30FFFFFF);
        c.centered(app.title(), middle, y + 12.8F, 0.32F, Canvas.INK);
    }

    /** To players who are near. It's no app, but it's always the first one here. */
    private void drop(Canvas c, float middle, float y) {
        List<Path> these = photos;
        boolean lit = c.lit(c.spot(middle - 7.5F, y - 1, 15, 19, () -> act(() -> phone.drops.open(these))));
        c.box(middle - 5.5F, y, 11, 11, 11 * Canvas.BEND, lit ? 0xFFD8D8DE : Canvas.WHITE);
        c.mark(Canvas.Mark.AIRDROP, middle - 4.1F, y + 1.4F, 8.2F, Canvas.BLUE);
        c.centered("AirDrop", middle, y + 12.8F, 0.32F, Canvas.INK);
    }

    private void actions(Canvas c, float from) {
        Path first = photos.getFirst();
        boolean one = photos.size() == 1, still = one && !Photos.video(first), mine = photos.stream().allMatch(phone.photos::mine);
        float y = from;
        c.rect(Canvas.X, y - 2, Canvas.WIDTH, 0.2F, Canvas.LINE);
        float x = Canvas.X + 13;
        drop(c, x, y + 1.5F);
        if (mine) {
            if (one) app(c, App.MESSAGES, x += 16, y + 1.5F, () -> act(() -> phone.open(App.MESSAGES, "send:" + first.getFileName())));
            app(c, App.CLIPS, x + 16, y + 1.5F, () -> act(() -> phone.open(App.CLIPS, "new:" + names())));
        }
        y += 22;
        c.rect(Canvas.X, y - 1.5F, Canvas.WIDTH, 0.2F, Canvas.LINE);
        y += 2;
        String wallpaper = phone.settings.wallpaper();
        boolean used = one && first.getFileName().toString().equals(wallpaper);
        List<Row> rows = new ArrayList<>();
        if (still) rows.add(new Row(Canvas.Mark.COPY, Canvas.say("copy_photo"), () -> act(() -> copy(first))));
        if (mine) {
            rows.add(new Row(Canvas.Mark.ALBUMS, Canvas.say("add_to_album"), () -> {
                albums = true;
                scroll.at = 0;
            }));
            rows.add(new Row(Canvas.Mark.LAYERS, Canvas.say("duplicate"), () -> act(() -> phone.photos.duplicate(photos, () -> {
            }))));
        } else rows.add(new Row(Canvas.Mark.DOWNLOAD, Canvas.say("add_to_library"), () -> act(() -> phone.photos.bring(photos))));
        if (still && mine) rows.add(new Row(Canvas.Mark.IMAGE, Canvas.say(used ? "remove_wallpaper" : "set_wallpaper"), () -> act(() -> phone.settings.wallpaper(used ? null : first.getFileName().toString()))));
        if (one && !still && phone.turner.ready()) rows.add(new Row(Canvas.Mark.VIDEO, Canvas.say("save_mp4"), () -> act(() -> phone.turner.save(first))));
        if (one) rows.add(new Row(Canvas.Mark.FOLDER, Canvas.say("show_in_folder"), () -> act(() -> reveal(first))));
        y = card(c, rows, y);
        fit(y - from);
    }

    private void fit(float content) {
        high = Within.of(content + 28, 70, MOST);
        scroll.fit(content + 7, high - 21);
    }

    record Row(Canvas.Mark mark, String text, Runnable action) {
    }

    /** Words on the left and their symbol on the right, as they are when something's shared and nowhere else. */
    static float card(Canvas c, List<Row> rows, float y) {
        float x = Canvas.X + 3.4F, wide = Canvas.WIDTH - 6.8F, high = rows.size() * ROW;
        c.box(x, y, wide, high, 5.6F, Canvas.isDark() ? 0xFF2C2C2E : 0xFFFFFFFF);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            float at = y + i * ROW;
            if (c.lit(c.spot(x, at, wide, ROW, row.action))) c.part(x, y, wide, high, 5.6F, x, at, x + wide, at + ROW, Canvas.GRAY);
            c.text(c.fit(row.text, 0.43F, wide - 18), x + 4, at + ROW / 2 - 3.5F * 0.43F, 0.43F, Canvas.INK);
            c.mark(row.mark, x + wide - 9.4F, at + ROW / 2 - 2.7F, 5.4F, Canvas.INK);
            if (i > 0) c.rect(x + 4, at - 0.1F, wide - 4, 0.2F, Canvas.LINE);
        }
        return y + high + 5;
    }

    private String names() {
        return photos.stream().map(photo -> photo.getFileName().toString()).collect(Collectors.joining("|"));
    }

    private void albums(Canvas c, float from) {
        float y = card(c, List.of(new Row(Canvas.Mark.PLUS, Canvas.say("new_album"), () -> {
            List<Path> these = photos;
            open = false;
            ask.accept(Ask.name(Canvas.say("new_album"), "", Canvas.say("save"), name -> put(these, name)));
        })), from);
        List<String> all = phone.photos.facts.albums();
        if (!all.isEmpty()) y = card(c, all.stream().map(name -> new Row(Canvas.Mark.ALBUMS, name, () -> put(photos, name))).toList(), y);
        fit(y - from);
    }

    private void put(List<Path> these, String name) {
        open = false;
        phone.photos.facts.album(name, true);
        phone.photos.change(these, fact -> {
            if (!fact.albums.contains(name)) fact.albums.add(name);
        });
        done.run();
    }

    // ---------------------------------------------------------------- the computer

    private static void run(String... command) {
        Thread thread = new Thread(() -> {
            try {
                new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start().waitFor();
            } catch (IOException e) {
                OPhone.LOG.info("oPhone found no {} here", command[0]);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "oPhone sharing");
        thread.setDaemon(true);
        thread.start();
    }

    /** The picture itself, for pasting it anywhere. The game's own clipboard is only for words. */
    private static void copy(Path photo) {
        String file = photo.toAbsolutePath().toString();
        boolean png = file.endsWith(".png");
        switch (Util.getOperatingSystem()) {
            // The name of the file is handed over as it is, whatever it's called.
            case OSX -> run("/usr/bin/osascript", "-e", "on run these", "-e", "set the clipboard to (read (POSIX file (item 1 of these)) as " + (png ? "«class PNGf»" : "JPEG picture") + ")", "-e", "end run", file);
            case WINDOWS -> run("powershell", "-NoProfile", "-Command", "Set-Clipboard", "-LiteralPath", "'" + file.replace("'", "''") + "'");
            default -> run("sh", "-c", "wl-copy -t \"$1\" < \"$0\" || xclip -selection clipboard -t \"$1\" -i \"$0\"", file, png ? "image/png" : "image/jpeg");
        }
    }

    static void reveal(Path photo) {
        String file = photo.toAbsolutePath().toString();
        switch (Util.getOperatingSystem()) {
            case OSX -> run("/usr/bin/open", "-R", file);
            case WINDOWS -> run("explorer.exe", "/select," + file);
            default -> Util.getOperatingSystem().open(photo.toAbsolutePath().getParent());
        }
    }
}
