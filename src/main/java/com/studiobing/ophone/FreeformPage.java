package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * All boards with a small picture of each, and one that's open. The pictures are drawn the same way as the boards themselves, one after the other, and
 * stay until something on theirs has changed, so a page full of large drawings opens as fast as an empty one.
 */
final class FreeformPage extends Page {
    private static final float SIDE = 4, GAP = 4, SHAPE = 0.74F, WORDS = 11.5F, BAR = Canvas.END - 13.5F, PILL = 11;
    /** How many small pictures are kept, and how many are drawn at a time. */
    private static final int KEPT = 20, ONCE = 2;
    /** For how long a picture to share waits until all photos on it are there. */
    private static final int LATEST = 6000;

    private record Seen(int version, boolean dark, boolean plain, int wide) {
    }

    private static final class Preview {
        final Easel easel;
        Seen seen;
        boolean waits;
        long made;

        Preview(int wide, int high) {
            easel = new Easel(wide, high);
        }
    }

    /** What's used next, which is what was used last. */
    final PenTray pens = new PenTray();
    int paper = BoardDesk.PAPERS[0], form = 0xFF30B0C7;

    private final Map<String, Preview> previews = new LinkedHashMap<>(16, 0.75F, true);
    private final BoardArt art;
    private final Popup menu = new Popup();
    private final Sharing sharing;
    private final Field search = new Field(40);
    private final Slide slide = new Slide();
    private @Nullable Ask ask;
    @Nullable BoardDesk desk;
    /** The one that's on its way out. */
    private @Nullable BoardDesk before;
    private float keep;
    private long frame;

    /** A picture of a board on its way to Photos. */
    private @Nullable Job job;
    private long tried;

    private record Job(Boards.Board board, boolean shares, long since) {
    }

    /** One that's only in Photos to be shared, and whether anything was done with it. */
    private @Nullable Path shared;
    private boolean used;

    FreeformPage(Phone phone) {
        super(phone, App.FREEFORM);
        art = new BoardArt(phone.photos, phone.boards);
        sharing = new Sharing(phone, question -> ask = question, () -> used = true);
        search.accent = BoardDesk.tint();
    }

    // ---------------------------------------------------------------- getting around

    void show(Boards.Board board) {
        if (before != null) before.close();
        before = null;
        desk = new BoardDesk(this, board);
        search.focused = false;
        keep = scroll.at;
        slide.go(true);
    }

    private void fresh() {
        if (phone.boards.full()) {
            phone.island.tell(Canvas.Mark.WARNING, Canvas.YELLOW, Canvas.say("freeform.too_many"));
            return;
        }
        show(phone.boards.add());
    }

    /** Back to all of them. A board with nothing on it was never there. */
    void leave() {
        if (desk == null) return;
        desk.rest();
        if (before != null) before.close();
        before = desk;
        desk = null;
        if (Boards.empty(before.board)) phone.boards.delete(before.board);
        phone.boards.save();
        scroll.at = keep;
        slide.go(false);
    }

    @Override
    boolean back() {
        if (menu.close() || sharing.back()) return true;
        if (ask != null) {
            ask.close();
            return true;
        }
        if (desk != null) {
            if (!desk.back()) leave();
            return true;
        }
        if (!search.focused && search.text.isEmpty()) return false;
        search.set("", false);
        search.focused = false;
        return true;
    }

    @Override
    void opened() {
        phone.photos.refresh();
    }

    @Override
    void closed() {
        if (desk != null) {
            desk.rest();
            if (Boards.empty(desk.board)) leave();
        }
        menu.close();
        sharing.close();
        if (ask != null) ask.close();
        search.focused = false;
        phone.boards.save();
    }

    private boolean asks() {
        return ask != null || menu.isOpen() || sharing.isOpen();
    }

    // ---------------------------------------------------------------- the finger and the keys

    @Override
    boolean touches(Vector2f at) {
        return !asks() && desk != null && !slide.moves() && desk.touches(at);
    }

    @Override
    void down(Vector2f at) {
        if (desk != null) desk.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (desk != null) desk.drag(at);
    }

    @Override
    void up(Vector2f at) {
        if (desk != null) desk.up(at);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (sharing.isOpen()) return sharing.sheet(down);
        return desk == null ? null : desk.sheet(from, down);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (desk != null && !asks()) desk.wheel(at, down);
        else super.wheel(at, down);
    }

    @Override
    void across(Vector2f at, double right) {
        if (desk != null && !asks()) desk.across(right);
    }

    @Override
    void slide(float by) {
        if (sharing.isOpen()) sharing.slide(by);
        else if (desk != null) desk.slide(by);
        else if (!asks()) super.slide(by);
    }

    @Override
    boolean typing() {
        if (ask != null) return ask.typing();
        return desk != null ? !asks() && desk.typing() : search.focused;
    }

    @Override
    void type(String text) {
        if (ask != null) ask.type(text);
        else if (desk != null) desk.type(text);
        else search.type(text);
    }

    @Override
    boolean hears(String text) {
        return desk != null && !asks() && desk.hears(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (ask != null) {
            if (!ask.typing()) return false;
            ask.key(input);
            return true;
        }
        if (desk != null) return !asks() && desk.key(input);
        if (!search.focused) return false;
        if (input.isEnter()) search.focused = false;
        else search.key(input);
        return true;
    }

    // ---------------------------------------------------------------- what can be done with a board

    /** @param inside whether it's the one that's open */
    List<Popup.Choice> choices(Boards.Board board, boolean inside) {
        List<Popup.Choice> all = new ArrayList<>();
        all.add(new Popup.Choice(Canvas.Mark.PENCIL, "rename", () -> ask = Ask.name(Canvas.say("freeform.rename"), board.name, Canvas.say("save"), name -> board.name(name))));
        if (!inside) all.add(new Popup.Choice(Canvas.Mark.COPY, "duplicate", () -> {
            if (phone.boards.full()) phone.island.tell(Canvas.Mark.WARNING, Canvas.YELLOW, Canvas.say("freeform.too_many"));
            else phone.boards.duplicate(board, Canvas.say("freeform.copy", board.title()));
            phone.boards.save();
        }));
        all.add(new Popup.Choice(board.favorite ? Canvas.Mark.STAR_OUT : Canvas.Mark.STAR, board.favorite ? "unfavorite" : "favorite", () -> board.favorite(!board.favorite)));
        if (inside && !board.items().isEmpty()) all.add(new Popup.Choice(Canvas.Mark.CONTRACT, "freeform.fit", () -> {
            if (desk != null) desk.fit();
        }));
        if (inside) all.add(new Popup.Choice(Canvas.Mark.GRID, board.plain ? "freeform.show_grid" : "freeform.hide_grid", () -> board.plain(!board.plain)));
        all.add(new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> ask = Ask.sure(Canvas.say("freeform.delete"), board.title(), Canvas.say("delete"), () -> {
            phone.boards.delete(board);
            close(board.id);
            if (desk != null && desk.board == board) leave();
        })));
        return all;
    }

    List<Popup.Choice> shares(Boards.Board board) {
        return List.of(new Popup.Choice(Canvas.Mark.SHARE, "freeform.share", () -> picture(board, true)), new Popup.Choice(Canvas.Mark.DOWNLOAD, "freeform.save", () -> picture(board, false)));
    }

    private void picture(Boards.Board board, boolean shares) {
        if (desk != null) desk.finish();
        if (!board.items().isEmpty()) job = new Job(board, shares, Util.getMeasuringTimeMs());
        tried = 0;
    }

    /** Draws all of a board and takes it over into Photos. Photos on it that aren't unpacked yet get a moment for that. */
    private void work() {
        long time = Util.getMeasuringTimeMs();
        if (job == null || time - tried < 100) return;
        tried = time;
        Job now = job;
        int[] size = BoardArt.size(now.board, MARGIN);
        Easel easel = new Easel(size[0], size[1]);
        art.whole(easel, now.board, MARGIN, 1000);
        if (art.waits && time - now.since < LATEST) {
            easel.close();
            return;
        }
        job = null;
        int wide = easel.width, high = easel.height;
        Facts.Fact fact = Facts.here(false, 1);
        fact.shape = (float) wide / high;
        fact.made = true;
        read(easel, image -> phone.photos.keep(image, fact, file -> {
            if (file == null) return;
            if (!now.shares) phone.island.tell(Canvas.Mark.PICTURES, Canvas.GREEN, Canvas.say("recording_saved"));
            else {
                shared = file;
                used = false;
                // Somebody who has left in the meantime doesn't want it anymore.
                if (phone.page() == this || phone.split.other() == this) sharing.open(List.of(file), false);
                else tidy();
            }
        }));
    }

    private static final float MARGIN = 6;

    /** Takes a picture back from the graphics chip, which is upside down there. The easel is gone after that. */
    private static void read(Easel easel, Consumer<NativeImage> then) {
        int wide = easel.width, high = easel.height;
        var device = RenderSystem.getDevice();
        GpuBuffer buffer = device.createBuffer(() -> "oPhone board", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, wide * high * 4);
        device.createCommandEncoder().copyTextureToBuffer(easel.picture(), buffer, 0, () -> {
            NativeImage image = new NativeImage(wide, high, false);
            try (easel; buffer; var view = device.createCommandEncoder().mapBuffer(buffer, true, false)) {
                long from = MemoryUtil.memAddress(view.data());
                int row = wide * 4;
                for (int y = 0; y < high; y++) MemoryUtil.memCopy(from + (long) (high - 1 - y) * row, image.imageId() + (long) y * row, row);
            }
            then.accept(image);
        }, 0);
    }

    /** One that nobody did anything with was never meant to stay in Photos. */
    private void tidy() {
        if (shared == null || sharing.isOpen() || ask != null) return;
        if (!used) {
            phone.photos.erase(List.of(shared));
            phone.photos.refresh();
        }
        shared = null;
    }

    /** A photo gets a file of its own, so it stays on the board when it's deleted in Photos. */
    void bring(BoardDesk to, Path photo) {
        String name = Boards.fresh() + ".jpg";
        Path file = phone.boards.photo(name);
        phone.photos.now(photo, 1080, new Grade(), image -> {
            if (image == null) return;
            float shape = (float) image.getWidth() / image.getHeight();
            Util.getIoWorkerExecutor().execute(() -> {
                try (image) {
                    Files.createDirectories(file.getParent());
                    Files.write(file, Jpeg.pack(image, 90));
                } catch (IOException | RuntimeException e) {
                    OPhone.LOG.warn("oPhone couldn't put a photo on a board", e);
                    return;
                }
                MinecraftClient.getInstance().execute(() -> to.photo(name, shape));
            });
        });
    }

    // ---------------------------------------------------------------- small pictures

    private void close(String board) {
        Preview gone = previews.remove(board);
        if (gone != null) gone.easel.close();
    }

    /** Null as long as nothing has been drawn yet. */
    private @Nullable Preview preview(Boards.Board board, float wide) {
        Preview now = previews.get(board.id);
        if (Canvas.bare || phone.again) return now;
        // In steps, so growing a little on the way in isn't another size.
        int pixels = Within.of(Math.round(wide * phone.scale() / 40) * 40, 120, 480);
        Seen seen = new Seen(board.version, Canvas.isDark(), board.plain, pixels);
        boolean moves = now != null && seen.version == now.seen.version && seen.dark == now.seen.dark && phone.moves();
        long time = Util.getMeasuringTimeMs();
        if (now != null && (now.seen.equals(seen) || moves) && (!now.waits || time - now.made < 200) || drew >= ONCE) return now;
        drew++;
        if (now != null && now.seen.wide != pixels) {
            close(board.id);
            now = null;
        }
        if (now == null) {
            now = new Preview(pixels, Math.round(pixels * SHAPE));
            previews.put(board.id, now);
        }
        art.whole(now.easel, board, 5, 1);
        now.seen = seen;
        now.made = time;
        now.waits = art.waits;
        while (previews.size() > KEPT) close(previews.keySet().iterator().next());
        return now;
    }

    private int drew;

    // ---------------------------------------------------------------- drawing it

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = 0;
        if (!Canvas.bare && !phone.again) {
            seconds = Math.min((now - frame) / 1000F, 0.1F);
            frame = now;
            drew = 0;
            work();
            tidy();
        }
        if (before != null && !slide.moves()) {
            before.close();
            before = null;
        }
        BoardDesk one = desk, last = before;
        if (one != null) slide.draw(c, () -> list(c), () -> one.draw(c));
        else slide.draw(c, () -> {
            if (last != null) last.draw(c);
        }, () -> list(c));
        menu.draw(c, seconds, true);
        sharing.draw(c, seconds);
        if (ask != null) {
            ask.draw(c, seconds);
            if (ask.gone()) ask = null;
        }
    }

    private void list(Canvas c) {
        c.back();
        boolean looks = !search.text.isBlank();
        List<Boards.Board> all = phone.boards.shown(search.text);
        int across = Canvas.columns(2);
        float wide = (Canvas.WIDTH - 2 * SIDE - (across - 1) * GAP) / across, high = wide * SHAPE, row = high + WORDS + 3;
        c.clip(Canvas.LARGE, Canvas.BOTTOM);
        float top = Canvas.LARGE + 3 - scroll.at;
        for (int i = 0; i < all.size(); i++) {
            float x = Canvas.X + SIDE + i % across * (wide + GAP), y = top + i / across * row;
            if (y + row > Canvas.LARGE && y < Canvas.BOTTOM) board(c, all.get(i), x, y, wide, high);
        }
        if (desk == null) scroll.fit((all.size() + across - 1) / across * row + 6 + Canvas.BOTTOM - BAR, Canvas.BOTTOM - Canvas.LARGE);
        if (all.isEmpty()) c.lines(Canvas.say(looks ? "no_results" : "freeform.none"), 82, 0.55F, Canvas.SOFT);
        c.clip();
        c.large(Canvas.say("app.freeform"));
        bar(c);
    }

    private void board(Canvas c, Boards.Board board, float x, float y, float wide, float high) {
        boolean lit = c.lit(c.spot(x, y, wide, high + WORDS, () -> show(board)));
        c.box(x - 0.25F, y - 0.25F, wide + 0.5F, high + 0.5F, 4.25F, Canvas.isDark() ? 0xFF3A3A3E : 0xFFDCDCE2);
        Preview preview = preview(board, wide);
        if (preview == null || preview.easel.view() == null) c.box(x, y, wide, high, 4, BoardArt.paper());
        else c.still(preview.easel.view(), x, y, wide, high, 4, Canvas.WHITE);
        if (lit) c.box(x, y, wide, high, 4, Canvas.isDark() ? 0x20FFFFFF : 0x10000000);
        float left = x + 1, room = wide - 2;
        if (board.favorite) {
            c.mark(Canvas.Mark.STAR, left - 0.4F, y + high + 2.1F, 3.6F, Canvas.YELLOW);
            left += 4;
            room -= 4;
        }
        c.bold(c.boldFit(board.title(), 0.4F, room), left, y + high + 2.4F, 0.4F, Canvas.INK);
        c.text(c.fit(when(board.changed), 0.36F, wide - 10), x + 1, y + high + 7, 0.36F, Canvas.SOFT);
        float middle = x + wide - 3.4F, at = y + high + 8.3F;
        if (c.lit(c.spot(middle - 5, at - 4.5F, 9.5F, 9, () -> menu.open(middle + 3, at + (at > 105 ? -4 : 4), at > 105, choices(board, false))))) c.disc(middle, at, 3.3F, Canvas.FILL);
        c.mark(Canvas.Mark.MORE, middle - 2.3F, at - 2.3F, 4.6F, Canvas.SOFT);
    }

    static String when(long time) {
        LocalDate day = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate(), today = LocalDate.now();
        return !day.isBefore(today) ? Canvas.say("today") : day.equals(today.minusDays(1)) ? Canvas.say("yesterday") : Shelf.date(day);
    }

    private void bar(Canvas c) {
        float wide = Canvas.WIDTH - 2 * SIDE - PILL - 3, x = Canvas.X + SIDE, plus = Canvas.RIGHT - SIDE - PILL;
        c.spot(x, BAR - 1, wide, PILL + 2, () -> search.focused = true);
        c.glass(x, BAR, wide, PILL, PILL / 2, Canvas.bar(false));
        c.mark(Canvas.Mark.SEARCH, x + 3, BAR + 2.8F, 5.4F, Canvas.INK);
        search.draw(c, x + 6, BAR, wide - (search.text.isEmpty() ? 7 : 14), PILL, Canvas.say("search"), 0);
        if (!search.text.isEmpty()) c.glassMark(Canvas.Mark.CROSS, x + wide - 5.5F, BAR + PILL / 2, 7.5F, () -> search.set("", false));
        c.glassMark(Canvas.Mark.PLUS, plus + PILL / 2, BAR + PILL / 2, PILL, this::fresh);
    }
}
