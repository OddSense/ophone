package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** One conversation. Its messages go on behind the glass at the top and at the bottom. */
final class TalkView extends MessagesPage.View {
    private static final float HEAD = Canvas.TOP + 20.5F, ASIDE = 15, ASKS = 18;
    private static final int HOLD = 380;

    final Chats.Talk talk;
    final Draft draft;
    private final Bubbles bubbles;
    private final PhotoPicker picker;
    private final EmojiPanel emoji;
    private final Popup popup = new Popup();
    private final long[] frame = {0};
    /** How far it's scrolled up from the newest message, and how far a new one still has to go up. */
    private float up, rises;

    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean down, along, across, strip, faces;
    private long since;
    /** How far the messages are pushed aside for their times, and the one that's pushed to answer it. */
    private float aside;
    private Bubbles.@Nullable Piece touched;
    private float answer;

    /** The message that's been held, where it was, and how much of what's around it shows. */
    private Bubbles.@Nullable Piece held;
    private float heldY;
    private final Pull holds = new Pull();
    /** One that was looked for lights up for a moment. */
    private Chats.@Nullable Line sought;
    private long soughtAt;

    TalkView(MessagesPage page, Chats.Talk talk, Draft draft) {
        super(page);
        this.talk = talk;
        this.draft = draft;
        bubbles = new Bubbles(phone, talk);
        picker = new PhotoPicker(phone, draft);
        emoji = new EmojiPanel(phone, draft, this::typed);
        draft.field.focused = !shut() && !talk.stranger();
    }

    /** Whether nothing can be written, because it's a group that somebody unknown has started, or one that the player isn't in. */
    private boolean shut() {
        return talk.group != null && (talk.stranger() || talk.group.left);
    }

    /** Whether somebody has written who isn't a contact and hasn't got an answer. */
    private boolean asks() {
        return talk.stranger() && talk.group == null;
    }

    void latest() {
        up = 0;
    }

    void rest() {
        draft.field.focused = false;
        picker.close();
        emoji.close();
        popup.close();
        held = null;
        down = false;
        aside = answer = 0;
    }

    @Override
    void tick() {
        if (phone.used()) phone.chats.read(talk);
    }

    @Override
    boolean back() {
        if (picker.close() || popup.close()) {
            held = null;
            return true;
        }
        if (held != null) {
            held = null;
            return true;
        }
        if (emoji.back()) return true;
        if (draft.about == null) return false;
        draft.about = null;
        return true;
    }

    @Override
    @Nullable Field field() {
        return shut() ? null : emoji.search.focused ? emoji.search : draft.field;
    }

    @Override
    boolean key(KeyInput input) {
        if (!shut() && emoji.search.focused) return emoji.search.key(input);
        if (shut() || !draft.field.focused) return false;
        if (!input.isEnter()) return draft.key(input);
        send();
        return true;
    }

    void typed() {
        if (!draft.field.text.isBlank()) phone.chats.types(talk);
    }

    private void send() {
        if (draft.empty() || shut()) return;
        // The first message to somebody who's somewhere else is the moment to ask.
        if (phone.chats.invites(talk) && !phone.chats.asked) {
            phone.chats.asked = true;
            draft.field.focused = false;
            page.consent.ask(this::deliver);
            return;
        }
        deliver();
    }

    private void deliver() {
        String text = draft.field.real();
        Chats.Line about = draft.about;
        Chats.Talk to = phone.chats.answer(talk);
        if (draft.pin != null) phone.chats.send(to, draft.pin);
        for (Path photo : draft.photos) phone.chats.send(to, photo);
        // The words come after the photos, which take a moment to be made small.
        if (draft.photos.isEmpty()) phone.chats.send(to, text, about);
        else phone.chats.media.after(() -> phone.chats.send(to, text, about));
        draft.clear();
        if (to != talk) {
            // There was already something from before with them.
            page.renamed(to);
            return;
        }
        draft.field.focused = !emoji.search.focused;
        up = 0;
    }

    /** Opens the emoji, or puts them away. */
    private void faces() {
        if (emoji.close()) return;
        emoji.open();
        draft.field.focused = true;
        up = 0;
    }

    /** Goes to where a message is. */
    void seek(Chats.Line line) {
        Bubbles.Piece piece = bubbles.find(line);
        if (piece == null) return;
        up = Math.max(0, bubbles.high() - piece.y - piece.high / 2 - 50);
        sought = line;
        soughtAt = Util.getMeasuringTimeMs();
        draft.field.focused = false;
    }

    // ---------------------------------------------------------------- where everything is

    private float bottom() {
        return shut() ? talk.stranger() ? Canvas.END - 33 : Canvas.END - 9 : draft.top() - (asks() ? ASKS : 0);
    }

    private boolean types() {
        return !talk.many() && System.currentTimeMillis() - talk.types < 6000;
    }

    private float length() {
        return bubbles.high() + (types() ? Bubbles.DOTS + 3 : 0);
    }

    private float top() {
        float room = bottom() - 2 - HEAD, length = length();
        return HEAD + Math.min(0, room - length) + up + rises;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        if (picker.isOpen() || popup.isOpen() || held != null) return false;
        return at.y >= Canvas.TOP;
    }

    @Override
    void down(Vector2f at) {
        faces = emoji.has(at);
        if (faces) {
            emoji.down(at);
            return;
        }
        down = true;
        along = across = false;
        strip = !shut() && draft.onPhotos(at);
        start.set(at);
        last.set(at);
        since = Util.getMeasuringTimeMs();
        touched = at.y < bottom() - 1 && at.y > HEAD - 4 ? bubbles.at(at.x, at.y - top()) : null;
    }

    @Override
    void drag(Vector2f at) {
        if (faces) emoji.drag(at);
        if (!down || held != null) return;
        if (!along && !across && at.distance(start) > 2.5F) {
            across = Math.abs(at.x - start.x) > Math.abs(at.y - start.y);
            along = !across;
        }
        if (along) slide(last.y - at.y);
        else if (across) {
            float by = at.x - start.x;
            if (strip) draft.push(last.x - at.x);
            else if (by < 0) aside = Math.min(ASIDE, -by * 0.8F);
            else if (touched != null && answers(touched.line)) answer = Math.min(13, by * 0.7F);
        }
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (faces) emoji.up(at);
        faces = false;
        if (!down) return;
        down = false;
        if (across && answer > 9 && touched != null) reply(touched.line);
        if (along || across) return;
        if (held != null) return;
        if (!shut() && draft.has(at)) {
            draft.touch(at);
            return;
        }
        if (touched != null) press(touched.line, at);
        else draft.field.focused = false;
    }

    private void press(Chats.Line line, Vector2f at) {
        Media.Shot shot = line.shot;
        if (line.failed()) failed(line, at);
        else if (touched.pin != null) place(touched, at);
        else if (touched.post != null) phone.open(App.CUBIT, touched.post[2] + ":" + touched.post[1]);
        else if (shot == null) draft.field.focused = false;
        else if (shot.hidden || shot.gone && shot.letter != null) {
            shot.hidden = shot.gone = false;
            phone.chats.fetch(talk, line);
        } else if (shot.file != null) page.large(talk, line);
    }

    private boolean answers(Chats.Line line) {
        return phone.chats.taps(line) && !shut() && !asks();
    }

    private void reply(Chats.Line line) {
        draft.about = line;
        draft.field.focused = true;
        up = 0;
    }

    /** What can be done about one that didn't get there. */
    private void failed(Chats.Line line, Vector2f at) {
        List<Popup.Choice> all = new ArrayList<>();
        all.add(new Popup.Choice(Canvas.Mark.RELOAD, "try_again", () -> phone.chats.again(talk, line)));
        if (line.shot == null && !talk.many() && Chats.player(talk.player()) != null) all.add(new Popup.Choice(Canvas.Mark.CHAT, "as_text", () -> phone.chats.plainly(talk, line)));
        all.add(new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> phone.chats.remove(talk, line)));
        boolean above = at.y > 100;
        popup.open(Canvas.RIGHT - Bubbles.SIDE, above ? at.y - 5 : at.y + 5, above, all);
    }

    private void hold(Bubbles.Piece piece) {
        Chats.Line line = piece.line;
        List<Popup.Choice> all = new ArrayList<>();
        if (answers(line)) all.add(new Popup.Choice(Canvas.Mark.UNDO, "reply", () -> reply(line)));
        if (!line.text.isEmpty()) all.add(new Popup.Choice(Canvas.Mark.COPY, "copy", () -> MinecraftClient.getInstance().keyboard.setClipboard(line.text)));
        if (line.shot != null && line.shot.file != null && !line.shot.hidden) {
            if (!line.mine) all.add(new Popup.Choice(Canvas.Mark.DOWNLOAD, "save", () -> phone.chats.media.save(line.shot)));
            all.add(new Popup.Choice(Canvas.Mark.FORWARD, "forward", () -> page.forward(phone.chats.media.file(line.shot.file))));
        }
        all.add(new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> phone.chats.remove(talk, line)));
        held = piece;
        aside = answer = 0;
        float menu = Popup.high(all.size()) + 3, reacts = answers(line) ? 15 : 3;
        // It moves as far as it has to, so everything around it is on the glass.
        heldY = Within.of(top() + piece.y, Canvas.TOP + reacts, Math.max(Canvas.TOP + reacts, Canvas.END - menu - piece.high));
        holds.part = 0;
        popup.open(line.mine ? piece.x + piece.wide : piece.x, heldY + piece.high + 2.5F, false, all);
    }

    @Override
    Page.@Nullable Sheet sheet(Vector2f from, float by) {
        return picker.isOpen() ? picker.sheet(from, by) : null;
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (emoji.has(at) && held == null && !popup.isOpen() && !picker.isOpen()) emoji.slide((float) down * 14);
        else super.wheel(at, down);
    }

    @Override
    void across(Vector2f at, double right) {
        if (emoji.has(at) && held == null && !popup.isOpen() && !picker.isOpen()) emoji.slide((float) right * 14);
    }

    @Override
    void slide(float by) {
        if (picker.isOpen()) picker.slide(by);
        else if (held == null && !popup.isOpen()) {
            up -= by;
            if (up > length() - (bottom() - 2 - HEAD) - 30 && bubbles.older()) bubbles.refresh();
        }
    }

    // ---------------------------------------------------------------- how it looks

    @Override
    void draw(Canvas c) {
        float seconds = MessagesPage.seconds(frame);
        c.back();
        float more = bubbles.refresh();
        // Whoever has scrolled up keeps reading, and everybody else sees it come in.
        if (up > 1) up += more;
        else rises = Math.min(40, rises + more);
        rises = Phone.toward(rises, 0, seconds * 14);
        if (rises < 0.02F) rises = 0;
        up = Within.of(up, 0, Math.max(0, length() - (bottom() - 2 - HEAD)));
        if (!down) {
            aside = Phone.toward(aside, 0, seconds * 16);
            answer = Phone.toward(answer, 0, seconds * 16);
            if (aside < 0.05F) aside = 0;
            if (answer < 0.05F) answer = 0;
        }
        if (down && !along && !across && held == null && touched != null && Util.getMeasuringTimeMs() - since > HOLD) hold(touched);

        draft.lift = emoji.lift();
        float top = top(), bottom = bottom();
        if (sought != null) light(c, top);
        bubbles.lifted = held == null ? null : held.line;
        if (answer > 0 && touched != null) {
            float part = Math.min(1, answer / 9), x = bubbles.push(touched, answer), y = top + touched.y + touched.high / 2;
            c.disc(x, y, 3.6F * part, Canvas.FILL);
            c.mark(Canvas.Mark.UNDO, x - 2.2F * part, y - 2.2F * part, 4.4F * part, Canvas.INK);
        }
        bubbles.draw(c, top, Canvas.Y, Canvas.BOTTOM, aside);
        if (types()) bubbles.dots(c, top + bubbles.high() + 1);
        if (talk.everyone() && talk.lines.isEmpty() && phone.chats.everyone.phones().isEmpty()) c.lines(Canvas.say("no_phones"), 78, 0.5F, Canvas.SOFT);

        int clear = Canvas.BACK & 0xFFFFFF;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, HEAD - Canvas.Y + 2, 0, Canvas.BACK, Canvas.BACK, Canvas.BACK, Canvas.BACK, Canvas.BACK, Canvas.mix(clear, Canvas.BACK, 0.9F), clear);
        c.fade(Canvas.X, bottom - 6, Canvas.WIDTH, Canvas.BOTTOM - bottom + 6, 0, clear, Canvas.mix(clear, Canvas.BACK, 0.85F), Canvas.BACK, Canvas.BACK);
        head(c);
        if (shut() && talk.stranger()) unknown(c, bottom);
        else if (shut()) c.centered(Canvas.say("talks.not_in"), Canvas.MIDDLE, bottom + 1.5F, 0.42F, Canvas.SOFT);
        else {
            if (asks()) known(c, bottom);
            boolean green = phone.chats.green(talk);
            draft.draw(c, phone, Canvas.say(green ? "text_message" : "message"), green, this::more, this::send, this::faces, emoji.isOpen());
            emoji.draw(c, seconds);
        }
        if (held != null) held(c, seconds);
        else popup.draw(c, seconds, true);
        picker.draw(c, seconds);
    }

    private void light(Canvas c, float top) {
        long ago = Util.getMeasuringTimeMs() - soughtAt;
        Bubbles.Piece piece = ago > 1400 ? null : bubbles.find(sought);
        if (piece == null) {
            sought = null;
            return;
        }
        float strong = ago < 900 ? 1 : 1 - (ago - 900) / 500F;
        c.rect(Canvas.X, top + piece.y - 1.5F, Canvas.WIDTH, piece.high + 3, Math.round(0x30 * strong) << 24 | Canvas.BLUE & 0xFFFFFF);
    }

    private void head(Canvas c) {
        c.glassMark(Canvas.Mark.BACK, Canvas.X + 8, Canvas.TOP + 6, 10, phone::back);
        int unread = phone.chats.unread();
        if (unread > 0) c.badge(unread, Canvas.X + 16, Canvas.TOP - 0.4F, 0.36F);
        float size = 0.4F, avatar = 11.5F;
        String name = c.boldFit(MessagesPage.title(talk.name), size, 34);
        boolean opens = !talk.everyone() && !shut();
        float wide = c.boldWidth(name) * size + (opens ? 9 : 6), x = Canvas.MIDDLE - wide / 2, y = Canvas.TOP + 12;
        boolean lit = c.lit(c.spot(Math.min(x, Canvas.MIDDLE - avatar / 2), Canvas.TOP, Math.max(wide, avatar), 19, this::who));
        MessagesPage.avatar(c, talk.name, Canvas.MIDDLE - avatar / 2, Canvas.TOP + 1, avatar);
        c.glass(x, y, wide, 6, 3, Canvas.bar(lit));
        c.bold(name, x + 3, y + 1.55F, size, Canvas.INK);
        if (opens) c.mark(Canvas.Mark.NEXT, x + wide - 5, y + 1.55F, 3, Canvas.SOFT);
        if (talk.everyone()) c.glassMark(Canvas.Mark.PEOPLE, Canvas.RIGHT - 8, Canvas.TOP + 6, 10, page::people);
        else if (talk.group != null && !shut() && phone.calls.running(talk.name)) join(c);
        else if (!shut() && calls()) c.glassMark(Canvas.Mark.CALL, Canvas.RIGHT - 8, Canvas.TOP + 6, 10, () -> phone.call(talk.player()));
    }

    /** The others are talking right now. */
    private void join(Canvas c) {
        String say = Canvas.say("talks.join");
        float wide = c.boldWidth(say) * 0.42F + 6, x = Canvas.RIGHT - 3.5F - wide, y = Canvas.TOP + 2;
        boolean lit = c.lit(c.spot(x - 2, y - 2, wide + 5, 12, () -> phone.call(talk.name)));
        c.box(x, y, wide, 8, 4, lit ? 0xFF28A745 : 0xFF30D158);
        c.boldCentered(say, x + wide / 2, y + 2.4F, 0.42F, Canvas.WHITE);
    }

    private boolean calls() {
        return talk.group != null || phone.chats.line(talk.player()) != null || phone.chats.invites(talk);
    }

    private void who() {
        if (talk.everyone()) page.people();
        else if (talk.group != null) page.group(talk);
        else phone.chats.contacts.show(talk.player());
    }

    /** What can be done about somebody who isn't a contact, other than writing back. */
    private void known(Canvas c, float top) {
        float wide = (Canvas.WIDTH - 12) * 0.62F;
        c.centered(Canvas.say("not_contact"), Canvas.MIDDLE, top + 1.4F, 0.38F, Canvas.SOFT);
        c.button(Canvas.say("add_contact"), Canvas.X + 5, top + 6, wide, 9.5F, Canvas.GRAY, () -> page.renamed(phone.chats.accept(talk)));
        c.button(Canvas.say("block"), Canvas.X + 7 + wide, top + 6, Canvas.WIDTH - 12 - wide, 9.5F, Canvas.GRAY, () -> gone(true));
    }

    /** A group that somebody unknown has started can't be answered before they're a contact. */
    private void unknown(Canvas c, float top) {
        String who = talk.group == null || talk.group.by == null ? "" : Contacts.name(talk.group.by.name()) + ": ";
        c.centered(c.fit(who + Canvas.say("not_contact"), 0.4F, Canvas.WIDTH - 8), Canvas.MIDDLE, top + 2.5F, 0.4F, Canvas.SOFT);
        c.button(Canvas.say("add_contact"), Canvas.X + 5, top + 9, Canvas.WIDTH - 10, 11, Canvas.BLUE, () -> page.renamed(phone.chats.accept(talk)));
        float half = (Canvas.WIDTH - 12) / 2F;
        c.button(Canvas.say("block"), Canvas.X + 5, top + 21.5F, half, 10, Canvas.GRAY, () -> gone(true));
        c.button(Canvas.say("delete"), Canvas.X + 7 + half, top + 21.5F, half, 10, Canvas.GRAY, () -> gone(false));
    }

    private void gone(boolean block) {
        phone.back();
        if (block) phone.chats.block(talk);
        else phone.chats.delete(talk);
    }

    /** What else can go into a message. */
    private void more() {
        phone.photos.refresh();
        List<Popup.Choice> all = new ArrayList<>();
        if (phone.chats.shows(talk) || phone.chats.invites(talk)) {
            all.add(new Popup.Choice(Canvas.Mark.CAMERA, "app.camera", () -> page.camera(talk)));
            all.add(new Popup.Choice(Canvas.Mark.PICTURES, "app.photos", picker::open));
        }
        all.add(new Popup.Choice(Canvas.Mark.PIN, "location", this::place));
        popup.open(Canvas.X + 3, draft.top() - 2, true, all);
    }

    private void place() {
        draft.pin = Pin.here();
        draft.field.focused = true;
    }

    /** Something on the card of a place was pressed. */
    private void place(Bubbles.Piece piece, Vector2f at) {
        Pin pin = piece.pin;
        Places.Place saved = pin.saved(phone.places);
        if (saved != null || !Bubbles.button(piece, at.x, at.y - top())) {
            phone.place(saved == null ? pin.place(pin.title()) : saved);
            return;
        }
        draft.field.focused = false;
        boolean named = pin.name() != null && !pin.name().equals(Canvas.say("dropped_pin"));
        page.ask(Ask.name(Canvas.say("new_waypoint"), named ? pin.name() : Canvas.say("waypoint_number", phone.places.all().size() + 1), Canvas.say("save"), name -> phone.places.add(pin.place(name))));
    }

    private void held(Canvas c, float seconds) {
        holds.go(popup.isOpen(), seconds * 18);
        if (!popup.isOpen() && holds.part < 0.03F) {
            held = null;
            return;
        }
        Bubbles.Piece piece = held;
        Chats.Line line = piece.line;
        float part = holds.part;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round((Canvas.isDark() ? 0xB8 : 0xC8) * part) << 24 | (Canvas.isDark() ? 0 : 0xE4E4EA));
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, popup::close);
        float from = top() + piece.y, y = from + (heldY - from) * part;
        bubbles.one(c, piece, 0, y);
        if (answers(line)) {
            float wide = 60, high = 11, x = line.mine ? Canvas.RIGHT - 3 - wide : Canvas.X + 3, bar = y - high - 3 - (line.taps == null || line.taps.isEmpty() ? 0 : 3), each = (wide - 4) / Chats.Tap.values().length;
            float middleX = line.mine ? x + wide : x, size = 0.6F + 0.4F * part;
            Paint.Shift was = c.paint.shift();
            c.paint.shift(new Paint.Shift(was.x() + middleX * (1 - size) * was.size(), was.y() + (bar + high) * (1 - size) * was.size(), size * was.size()));
            c.glass(x, bar, wide, high, high / 2, Canvas.bar(false));
            Chats.Tap mine = line.taps == null ? null : line.taps.get("");
            for (Chats.Tap tap : Chats.Tap.values()) {
                float middle = x + 2 + (tap.ordinal() + 0.5F) * each, center = bar + high / 2;
                boolean lit = c.lit(c.spot(middle - each / 2, bar, each, high, () -> {
                    popup.close();
                    phone.chats.tap(talk, line, tap);
                }));
                if (tap == mine) c.disc(middle, center, 4.4F, Canvas.BLUE);
                Taps.draw(c, tap, middle, center, lit ? 6.4F : 5.4F, tap == mine ? Canvas.WHITE : Taps.color(tap));
            }
            c.paint.shift(was);
        }
        popup.draw(c, seconds, false);
    }
}
