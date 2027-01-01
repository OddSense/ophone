package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Where players say what doesn't work, made like the app that Apple has for that. On the phone of whoever makes oPhone it also has what everybody else has said. */
final class DebuggerPage extends Page {
    static final int COLOR = 0xFF1FBF5A;
    private static final float CARD = 17, THUMB = 19, TEXT = 0.42F, LINE = 4.6F, SMALL = 0.36F;
    private static float ROOM;

    static {
        Canvas.fit(() -> ROOM = Rows.WIDE - 7.2F);
    }

    /** What's in the form: all of it, or one thing to choose or to read. */
    private enum Part { FORM, APP, FACTS }

    private final Tray tray = new Tray();
    private final Scroll form = new Scroll();
    private final Slide slide = new Slide();
    private final Draft draft = new Draft(10, false);
    private final PhotoPicker picker;
    private final Consent consent;
    private final Field title = new Field(Reports.TITLE), words = new Field(Reports.WORDS);
    private Part part = Part.FORM;
    private @Nullable App about;
    private boolean facts = true;
    private Reports.@Nullable Report open, before;
    /** Whether the ones from others are shown, where there are any. */
    private boolean others = true;
    private float keep;
    private long drawn;

    DebuggerPage(Phone phone) {
        super(phone, App.DEBUGGER);
        picker = new PhotoPicker(phone, draft);
        consent = new Consent(phone);
        words.accent = title.accent = COLOR;
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void start(String how) {
        Reports.Report report = phone.reports.get(how);
        if (report != null) show(report);
    }

    private void show(Reports.Report report) {
        others = !report.mine();
        before = open;
        if (open == null) keep = scroll.at;
        open = report;
        scroll.at = 0;
        slide.go(true);
        phone.reports.looked(report);
    }

    private void leave() {
        before = open;
        open = null;
        scroll.at = keep;
        slide.go(false);
    }

    private void write() {
        part = Part.FORM;
        form.at = 0;
        tray.open();
        focus(title.text.isBlank() ? title : null);
    }

    private void focus(@Nullable Field on) {
        title.focused = on == title;
        words.focused = on == words;
    }

    private void go(Part to) {
        part = to;
        form.at = 0;
        focus(null);
    }

    @Override
    boolean back() {
        if (consent.close() || picker.close()) return true;
        if (tray.isOpen()) {
            if (part != Part.FORM) go(Part.FORM);
            else shut();
            return true;
        }
        if (open == null) return false;
        leave();
        return true;
    }

    /** What's written stays until it's sent. */
    private void shut() {
        focus(null);
        tray.close();
    }

    @Override
    void closed() {
        focus(null);
        picker.close();
        consent.close();
        slide.stop();
    }

    @Override
    boolean typing() {
        return tray.isOpen() && (title.focused || words.focused) && !picker.isOpen() && !consent.isOpen();
    }

    @Override
    void type(String text) {
        if (title.focused) title.type(text);
        else if (words.focused) words.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (input.isEnter() || input.key() == GLFW.GLFW_KEY_TAB) focus(title.focused ? words : null);
        else (title.focused ? title : words).key(input);
        return true;
    }

    @Override
    void slide(float by) {
        if (consent.isOpen()) return;
        if (picker.isOpen()) picker.slide(by);
        else if (tray.isOpen()) form.by(by);
        else scroll.by(by);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (consent.isOpen()) return consent.sheet();
        if (picker.isOpen()) return picker.sheet(from, down);
        return tray.sheet(from, down, from.y > Tray.LIST && form.at > 0);
    }

    // ---------------------------------------------------------------- sending

    private boolean ready() {
        return phone.chats.far.able() && !title.text.isBlank() && !words.text.isBlank();
    }

    private void send() {
        if (!ready()) return;
        focus(null);
        if (!phone.look().anywhere) {
            consent.ask(this::send);
            return;
        }
        phone.reports.send(title.text, words.text, about, facts ? phone.reports.facts() : "", List.copyOf(draft.photos));
        title.set("", false);
        words.set("", false);
        draft.photos.clear();
        about = null;
        others = false;
        tray.close();
        scroll.at = 0;
        phone.island.tell(Canvas.Mark.SEND, Canvas.GREEN, Canvas.say("debugger.sent_short"));
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.clamp((now - drawn) / 1000F, 0, 0.1F);
        drawn = now;
        Reports.Report shown = open, was = before;
        slide.draw(c, () -> page(c, was), () -> page(c, shown));
        tray.draw(c, seconds, () -> tray(c));
        if (tray.shows()) picker.draw(c, seconds);
        consent.draw(c, seconds);
        while (draft.photos.size() > Reports.PHOTOS) draft.photos.removeLast();
    }

    private void page(Canvas c, Reports.@Nullable Report report) {
        c.grouped();
        if (report == null) list(c);
        else report(c, report);
    }

    private void list(Canvas c) {
        boolean decides = phone.reports.decides();
        List<Reports.Report> all = decides && others ? phone.reports.others() : phone.reports.mine();
        float top = Canvas.LARGE + (decides ? 11 : 0);
        c.clip(top, Canvas.BOTTOM);
        Rows r = new Rows(c, top + 1 - scroll.at);
        float from = r.y;
        for (Reports.Report one : all) {
            if (r.y < Canvas.BOTTOM && r.y + CARD > top) card(c, one, r.y);
            r.y += CARD + 2.6F;
        }
        scroll.fit(r.y - from + Pose.HOME + 14, Canvas.BOTTOM - top);
        c.clip();
        c.large(app.title());
        if (decides) {
            c.rect(Canvas.X, Canvas.LARGE, Canvas.WIDTH, 11, Canvas.GROUND);
            Pieces.choices(c, List.of(Canvas.say("debugger.received"), Canvas.say("debugger.sent")), others ? 0 : 1, Rows.LEFT, Canvas.LARGE + 0.6F, Rows.WIDE, one -> {
                others = one == 0;
                scroll.at = 0;
            });
        }
        if (all.isEmpty()) {
            c.icon(app, Canvas.MIDDLE - 11, 62, 22);
            c.boldCentered(Canvas.say("debugger.none"), Canvas.MIDDLE, 90, 0.56F, Canvas.INK);
        }
        // Where Apple has it: at the bottom, and always there.
        if (!decides || !others) c.button(Canvas.say("debugger.new"), Canvas.MIDDLE - 25, Canvas.END - 15, 50, 12, COLOR, this::write);
    }

    private void card(Canvas c, Reports.Report one, float y) {
        boolean lit = c.lit(c.spot(Rows.LEFT, y, Rows.WIDE, CARD, () -> show(one)));
        c.box(Rows.LEFT, y, Rows.WIDE, CARD, Rows.ROUND, lit ? Canvas.GRAY : Canvas.CARD);
        App of = one.app();
        float x = Rows.LEFT + 3, size = 10;
        if (of != null) c.icon(of, x, y + (CARD - size) / 2, size);
        else {
            c.box(x, y + (CARD - size) / 2, size, size, size * Canvas.BEND, 0xFF8E8E93);
            c.mark(Canvas.Mark.PHONE, x + size * 0.18F, y + (CARD - size) / 2 + size * 0.18F, size * 0.64F, Canvas.WHITE);
        }
        x += size + 2.8F;
        String when = Canvas.when(one.time);
        float right = Rows.RIGHT - 3, wide = c.width(when) * SMALL;
        if (!one.mine() && !one.seen) {
            c.disc(right - 1.2F, y + CARD - 5.2F, 1.2F, Canvas.BLUE);
        }
        c.right(when, right, y + 3.4F, SMALL, Canvas.SOFT);
        c.bold(c.boldFit(one.title, 0.44F, right - wide - 2 - x), x, y + 3, 0.44F, one.fixed ? Canvas.SOFT : Canvas.INK);
        c.text(c.fit(one.mine() ? one.words : Contacts.name(one.name) + ": " + one.words, SMALL, right - x - 3), x, y + 7.6F, SMALL, Canvas.SOFT);
        c.text(status(one), x, y + 11.6F, SMALL, color(one));
    }

    private static String status(Reports.Report one) {
        if (!one.mine()) return Canvas.say(one.fixed ? "debugger.fixed" : "debugger.open");
        if (one.state == null) return Canvas.say("debugger.waiting");
        return Canvas.say(switch (one.state) {
            case WAITING -> "debugger.waiting";
            case SENDING -> "debugger.sending";
            case SENT -> "debugger.sent";
            case ARRIVED, READ -> "debugger.arrived";
            case LOST -> "debugger.lost";
        });
    }

    private static int color(Reports.Report one) {
        if (!one.mine()) return one.fixed ? Canvas.GREEN : Canvas.ORANGE;
        return one.state == Far.State.LOST ? Canvas.RED : one.state == Far.State.ARRIVED || one.state == Far.State.READ ? Canvas.GREEN : Canvas.SOFT;
    }

    // ---------------------------------------------------------------- one of them

    private void report(Canvas c, Reports.Report one) {
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        float from = Canvas.LIST + 2 - scroll.at;
        Rows r = new Rows(c, from);
        List<OrderedText> head = Letters.SEMIBOLD.wrap(one.title, ROOM / 0.52F), text = c.wrap(one.words, TEXT, ROOM);
        float high = 5.6F + head.size() * 5.6F + 6 + text.size() * LINE + 1.4F, y = r.y + 3.6F;
        r.tall(high);
        for (OrderedText line : head) {
            c.text(line, Rows.LEFT + 3.6F, y, 0.52F, Canvas.INK);
            y += 5.6F;
        }
        App of = one.app();
        c.text((one.name == null ? "" : Contacts.name(one.name) + ", ") + (of == null ? Canvas.say("debugger.phone") : of.title()) + ", " + Canvas.when(one.time), Rows.LEFT + 3.6F, y, SMALL, Canvas.SOFT);
        y += 6;
        for (OrderedText line : text) {
            c.text(line, Rows.LEFT + 3.6F, y, TEXT, Canvas.INK);
            y += LINE;
        }
        r.end();
        for (Media.Shot shot : List.copyOf(one.shots)) picture(c, r, shot);
        if (one.mine()) r.card(1).fact(Canvas.say("debugger.status"), status(one)).end();
        if (!one.facts.isEmpty()) {
            r.head(Canvas.say("debugger.details"));
            facts(c, r, one.facts);
        }
        r.card(one.mine() ? 2 : 3);
        r.act(Canvas.say("debugger.copy"), Canvas.BLUE, () -> {
            MinecraftClient.getInstance().keyboard.setClipboard(Reports.text(one));
            phone.island.tell(Canvas.Mark.COPY, Canvas.WHITE, Canvas.say("copied"));
        });
        if (!one.mine()) r.act(Canvas.say(one.fixed ? "debugger.reopen" : "debugger.fix"), Canvas.BLUE, () -> phone.reports.fixed(one));
        r.act(Canvas.say("delete"), Canvas.RED, () -> {
            leave();
            phone.reports.delete(one);
        }).end();
        scroll.fit(r.y - from + Pose.HOME + 4, Canvas.BOTTOM - Canvas.LIST);
        c.clip();
        c.title(Canvas.say("debugger.report"), this::leave);
    }

    private static void facts(Canvas c, Rows r, String facts) {
        List<OrderedText> lines = new ArrayList<>();
        for (String line : facts.split("\n")) lines.addAll(line.isEmpty() ? List.of(OrderedText.EMPTY) : c.wrap(line, SMALL, ROOM));
        r.tall(6 + lines.size() * 4);
        for (int i = 0; i < lines.size(); i++) if (r.y + i * 4 > -8 && r.y + i * 4 < Canvas.BOTTOM) c.text(lines.get(i), Rows.LEFT + 3.6F, r.y + 3.2F + i * 4, SMALL, Canvas.SOFT);
        r.end();
    }

    /** As wide as a card. One from a stranger only shows when it's pressed. */
    private void picture(Canvas c, Rows r, Media.Shot shot) {
        float wide = Rows.WIDE, high = Math.clamp(wide * Math.max(1, shot.high) / Math.max(1, shot.wide), 22, 96), y = r.y, middle = y + high / 2;
        c.box(Rows.LEFT, y, wide, high, Rows.ROUND, Canvas.CARD);
        Photos.Shown seen = shot.hidden ? null : phone.chats.media.shown(shot, true);
        if (seen != null) PhotosPage.picture(c, seen, Rows.LEFT, y, wide, high, Rows.ROUND);
        float part = phone.reports.part(shot);
        if (shot.hidden) {
            c.mark(Canvas.Mark.EYE_OFF, Canvas.MIDDLE - 4, middle - 6, 8, Canvas.SOFT);
            c.boldCentered(Canvas.say(shot.video ? "show_video" : "show_photo"), Canvas.MIDDLE, middle + 4, 0.38F, Canvas.SOFT);
        } else if (shot.file == null) {
            c.disc(Canvas.MIDDLE, middle, 5.4F, 0x8C000000);
            if (shot.gone) c.mark(Canvas.Mark.RELOAD, Canvas.MIDDLE - 3, middle - 3, 6, Canvas.WHITE);
            else c.ring(Canvas.MIDDLE, middle, 3.4F, 0.8F, Math.max(0.03F, part), Canvas.WHITE);
        }
        c.spot(Rows.LEFT, y, wide, high, () -> {
            if (shot.file == null) {
                shot.hidden = false;
                phone.reports.fetch(shot);
            } else if (!shot.saved) {
                phone.chats.media.save(shot);
                phone.island.tell(Canvas.Mark.DOWNLOAD, Canvas.WHITE, Canvas.say("debugger.saved"));
            }
        });
        r.y += high + 5;
    }

    // ---------------------------------------------------------------- a new one

    private void tray(Canvas c) {
        c.clip(Tray.LIST - 3, Canvas.BOTTOM);
        float from = Tray.LIST - form.at;
        Rows r = new Rows(c, from);
        switch (part) {
            case FORM -> form(c, r);
            case APP -> apps(r);
            case FACTS -> facts(c, r, phone.reports.facts());
        }
        form.fit(r.y - from + Pose.HOME + 4, Canvas.BOTTOM - Tray.LIST);
        c.clip();
        if (part == Part.FORM) tray.bar(c, Canvas.say("debugger.new"), Canvas.Mark.CROSS, this::shut, ready(), COLOR, this::send);
        else tray.bar(c, Canvas.say(part == Part.APP ? "debugger.about" : "debugger.details"), Canvas.Mark.BACK, () -> go(Part.FORM), false, 0, null);
    }

    private void apps(Rows r) {
        List<App> all = new ArrayList<>();
        for (App one : App.values()) if (phone.has(one)) all.add(one);
        all.sort(java.util.Comparator.comparing(App::title, String.CASE_INSENSITIVE_ORDER));
        r.card(all.size() + 1).check(null, Canvas.say("debugger.phone"), about == null, () -> choose(null));
        for (App one : all) r.check(one, one.title(), about == one, () -> choose(one));
        r.end();
    }

    private void choose(@Nullable App app) {
        about = app;
        go(Part.FORM);
    }

    private void form(Canvas c, Rows r) {
        float x = Rows.LEFT + 3.6F, y = r.y;
        int lines = Math.max(5, Pieces.lines(words, ROOM, TEXT).size()), over = Math.max(1, Pieces.lines(title, ROOM, TEXT).size());
        float first = 7 + over * LINE;
        r.tall(first + 7.4F + lines * LINE);
        if (title.text.isEmpty()) c.text(Canvas.say("debugger.title"), x, y + 3.8F, TEXT, Canvas.FAINT);
        Pieces.area(c, title, x, y + 3.8F, ROOM, TEXT, LINE, 1, () -> focus(title));
        y += first;
        c.rect(x, y - 0.12F, Rows.RIGHT - x, 0.24F, Canvas.LINE);
        if (words.text.isEmpty()) c.text(Canvas.say("debugger.words"), x, y + 3.8F, TEXT, Canvas.FAINT);
        Pieces.area(c, words, x, y + 3.8F, ROOM, TEXT, LINE, lines, () -> focus(words));
        r.end();
        r.card(1).more(null, 0, Canvas.say("debugger.about"), about == null ? Canvas.say("debugger.phone") : about.title(), () -> go(Part.APP)).end();
        photos(c, r);
        r.card(facts ? 2 : 1).toggle(null, 0, Canvas.say("debugger.include"), facts, () -> facts = !facts);
        if (facts) r.more(null, 0, Canvas.say("debugger.view"), "", () -> go(Part.FACTS));
        r.end();
        r.gap(-4).foot(Canvas.say(phone.chats.far.able() ? "debugger.goes" : "debugger.unavailable"));
    }

    private void photos(Canvas c, Rows r) {
        List<Path> all = List.copyOf(draft.photos);
        boolean more = all.size() < Reports.PHOTOS;
        float strip = all.isEmpty() ? 0 : THUMB + 5, y = r.y;
        r.tall(strip + (more ? Rows.ROW : 0));
        float x = Rows.LEFT + 3;
        for (Path photo : all) {
            Photos.Shown small = phone.photos.small(photo);
            float wide = Math.min((Rows.WIDE - 6 - 2 * 1.6F) / 3, small == null ? THUMB : THUMB * small.width() / small.height());
            c.box(x, y + 2.6F, wide, THUMB, 3.2F, Canvas.FILL);
            if (small != null) PhotosPage.picture(c, small, x, y + 2.6F, wide, THUMB, 3.2F);
            if (VideoLink.is(photo)) c.mark(Canvas.Mark.VIDEO, x + 1.4F, y + THUMB - 2.6F, 4, Canvas.WHITE);
            float crossX = x + wide - 3, crossY = y + 5.6F;
            boolean lit = c.lit(c.spot(crossX - 3, crossY - 3, 6, 6, () -> draft.photos.remove(photo)));
            c.disc(crossX, crossY, 2.2F, lit ? 0xFF6A6A70 : 0xE6505056);
            c.mark(Canvas.Mark.CROSS, crossX - 1.2F, crossY - 1.2F, 2.4F, Canvas.WHITE);
            x += wide + 1.6F;
        }
        r.y += strip;
        if (more) r.act(Canvas.say("add_photo"), Canvas.BLUE, () -> {
            focus(null);
            picker.open();
        });
        r.end();
    }
}
