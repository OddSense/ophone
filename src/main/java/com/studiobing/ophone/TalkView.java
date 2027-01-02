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
    private final VoiceBar voice;
    private final StickerPanel stickers;
    private final LaterSheet later = new LaterSheet();
    private final EffectPicker effects;
    private final Popup popup = new Popup();
    /** The message that's being changed, and what it's going to say. */
    private Chats.@Nullable Line changes;
    private final Draft change = new Draft(Chats.LONGEST, true);
    private final Pull changing = new Pull();
    /** Whether the finger is on the button to send. */
    private boolean sends;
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
        voice = new VoiceBar(phone, draft);
        stickers = new StickerPanel(phone, this::take, this::stick);
        effects = new EffectPicker(phone, talk);
        change.edits = true;
        draft.holds = true;
        draft.times = this::when;
        draft.field.focused = !shut() && !talk.stranger() && !voice.on();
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
        stickers.close();
        later.close();
        effects.close();
        changes = null;
        sends = false;
        voice.rest();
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
        if (effects.close() || stickers.close() || later.close()) return true;
        if (picker.close() || popup.close()) {
            held = null;
            return true;
        }
        if (changes != null) {
            changes = null;
            return true;
        }
        if (held != null) {
            held = null;
            return true;
        }
        if (emoji.back()) return true;
        if (draft.records) {
            voice.stop();
            return true;
        }
        if (draft.about == null) return false;
        draft.about = null;
        return true;
    }

    @Override
    @Nullable Field field() {
        return changes != null ? change.field : shut() ? null : emoji.search.focused ? emoji.search : draft.field;
    }

    @Override
    boolean key(KeyInput input) {
        if (effects.isOpen()) return true;
        if (changes != null) {
            if (!input.isEnter()) return change.key(input);
            changed();
            return true;
        }
        if (!shut() && emoji.search.focused) return emoji.search.key(input);
        if (voice.on() && input.isEnter()) {
            if (draft.records) voice.stop();
            else send();
            return true;
        }
        if (shut() || !draft.field.focused) return false;
        if (!input.isEnter()) return draft.key(input);
        send();
        return true;
    }

    void typed() {
        if (changes == null && !draft.field.text.isBlank()) phone.chats.types(talk);
    }

    private void send() {
        send(null);
    }

    private void send(@Nullable Effect effect) {
        if (draft.empty() && draft.voice == null || shut()) return;
        // The first message to somebody who's somewhere else is the moment to ask.
        if (phone.chats.invites(talk) && !phone.chats.asked) {
            phone.chats.asked = true;
            draft.field.focused = false;
            page.consent.ask(() -> deliver(effect));
            return;
        }
        deliver(effect);
    }

    /** Whether a message can do more than be there, which the other phone has to know about. */
    private boolean rich() {
        return !shut() && !asks() && phone.chats.rich(talk);
    }

    /** Whether something that's said could get there. */
    private boolean talks() {
        return !shut() && !phone.calls.busy() && !phone.beep.on() && (phone.chats.shows(talk) || phone.chats.invites(talk));
    }

    /** Instead of writing. */
    void speak() {
        if (!talks() || voice.on()) return;
        emoji.close();
        draft.field.focused = false;
        up = 0;
        voice.begin();
    }

    /** What somebody has said goes on its own. */
    private void say() {
        Voices.Take take = draft.voice;
        draft.voice = null;
        phone.voices.unload();
        Chats.Talk to = phone.chats.answer(talk);
        phone.chats.speak(to, take.file(), Math.max(1, (int) Math.round(take.seconds())), take.waves());
        if (to != talk) page.renamed(to);
        up = 0;
    }

    private void deliver(@Nullable Effect effect) {
        if (draft.voice != null) {
            say();
            return;
        }
        String text = draft.field.real();
        Chats.Line about = draft.about;
        Chats.Talk to = phone.chats.answer(talk);
        if (draft.due != 0) {
            if (draft.pin != null) phone.chats.later(to, draft.pin.text(), List.of(), null, null, draft.due);
            phone.chats.later(to, text, List.copyOf(draft.photos), about, effect, draft.due);
        } else {
            if (draft.pin != null) phone.chats.send(to, draft.pin);
            phone.chats.send(to, List.copyOf(draft.photos), text, about, effect);
        }
        draft.clear();
        if (to != talk) {
            // There was already something from before with them.
            page.renamed(to);
            return;
        }
        draft.field.focused = !emoji.search.focused;
        up = 0;
    }

    // ---------------------------------------------------------------- what's done to one that's there

    /** A sticker was pressed. */
    private void take(Path sticker) {
        draft.add(sticker);
        draft.field.focused = true;
    }

    /** A sticker was let go. Next to all of them it's like any other. */
    private void stick(Path sticker, Vector2f at) {
        Bubbles.Piece piece = at.y < bottom() && at.y > HEAD - 4 ? bubbles.at(at.x, at.y - top()) : null;
        if (piece == null || piece.later != null || piece.line.failed() || piece.line.shot != null && piece.line.shot.sticker) {
            take(sticker);
            return;
        }
        phone.chats.stick(talk, sticker, piece.line, new Extra.Spot(at.x - piece.x - piece.wide / 2, at.y - top() - piece.y - piece.high / 2, 15, 0));
    }

    private void change(Chats.Line line) {
        changes = line;
        change.field.set(line.text, false);
        change.field.put(line.text.length());
        change.field.focused = true;
        draft.field.focused = false;
        emoji.close();
        changing.part = 0;
        bubbles.find(line);
        // So there's room for more of it than there was.
        Bubbles.Piece piece = bubbles.piece(line);
        if (piece != null && top() + piece.y + piece.high > bottom() - 10) up = 0;
    }

    private void changed() {
        if (changes == null) return;
        phone.chats.edit(talk, changes, change.field.real());
        changes = null;
    }

    private void changing(Canvas c, float seconds) {
        changing.go(true, seconds * 18);
        Bubbles.Piece piece = bubbles.piece(changes);
        if (piece == null || !phone.chats.edits(talk, changes)) {
            changes = null;
            return;
        }
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round((Canvas.isDark() ? 0xB8 : 0xC8) * changing.part) << 24 | (Canvas.isDark() ? 0 : 0xE4E4EA));
        float bottom = Within.of(top() + piece.y + piece.high + 3, Canvas.TOP + 44, Canvas.END - 1.5F);
        change.lift = 0;
        change.lift = change.bottom() - bottom;
        change.draw(c, phone, "", phone.chats.green(talk), () -> changes = null, this::changed, () -> {
        }, false);
    }

    /** Asks when what's being written should be sent. */
    private void when() {
        emoji.close();
        later.open(draft.due, at -> {
            draft.due = at;
            draft.field.focused = true;
        });
    }

    /** What can still be done about one that isn't sent yet. */
    private void waits(Chats.Later one, Vector2f at) {
        boolean above = at.y > 90;
        popup.open(Canvas.RIGHT - Bubbles.SIDE, above ? at.y - 5 : at.y + 5, above, List.of(new Popup.Choice(Canvas.Mark.SEND, "send_now", () -> phone.chats.now(talk, one)),
            new Popup.Choice(Canvas.Mark.CLOCK, "edit_time", () -> later.open(one.due, to -> {
                one.due = to;
                phone.chats.order(talk);
            })), new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> phone.chats.drop(talk, one))));
    }

    /** Begins with the effect of whatever has come in, as soon as it can be seen. */
    private void plays() {
        if (!phone.used() || held != null || changes != null || effects.isOpen() || bubbles.show.plays() || talk.stranger() || talk.lines.isEmpty()) return;
        Chats.Line newest = null;
        List<Chats.Line> lines = talk.lines;
        for (int i = lines.size() - 1; i >= Math.max(0, lines.size() - 30); i--) {
            Chats.Line line = lines.get(i);
            if (line.effect == null || line.effect == Effect.INK || line.played) continue;
            line.played = true;
            talk.unsaved = true;
            if (newest == null) newest = line;
        }
        if (newest != null && phone.look().effects && bubbles.find(newest) != null) bubbles.show.start(newest, newest.effect);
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
        return talk.group == null && System.currentTimeMillis() - talk.types < 6000;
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
        if (effects.isOpen()) return effects.touches();
        if (stickers.isOpen() || stickers.carries()) return stickers.touches(at);
        if (later.isOpen()) return later.touches(at);
        if (picker.isOpen() || popup.isOpen() || held != null) return false;
        return at.y >= Canvas.TOP;
    }

    @Override
    void down(Vector2f at) {
        over = effects.isOpen() ? 1 : stickers.isOpen() ? 2 : later.isOpen() ? 3 : changes != null ? 4 : 0;
        if (over == 1) effects.down(at);
        else if (over == 2) stickers.down(at);
        else if (over == 3) later.down(at);
        if (over != 0) return;
        since = Util.getMeasuringTimeMs();
        sends = !shut() && !voice.on() && draft.sends(at);
        if (sends) return;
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
        if (over == 1) effects.drag(at);
        else if (over == 2) stickers.drag(at);
        else if (over == 3) later.drag(at);
        if (over != 0 || sends) return;
        if (faces) emoji.drag(at);
        if (!down || held != null) return;
        if (!along && !across && at.distance(start) > 2.5F) {
            across = Math.abs(at.x - start.x) > Math.abs(at.y - start.y);
            along = !across;
        }
        if (along) slide(last.y - at.y);
        else if (across) {
            float by = at.x - start.x;
            if (wipes(at)) {
                last.set(at);
                return;
            }
            if (strip) draft.push(last.x - at.x);
            else if (by < 0) aside = Math.min(ASIDE, -by * 0.8F);
            else if (touched != null && answers(touched.line)) answer = Math.min(13, by * 0.7F);
        }
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (over == 1) effects.up();
        else if (over == 2) stickers.up(at);
        else if (over == 3) later.up(at);
        else if (over == 4 && changes != null && change.has(at)) change.touch(at);
        if (over != 0) {
            over = 0;
            return;
        }
        if (sends) {
            sends = false;
            if (!effects.isOpen() && draft.sends(at)) send();
            return;
        }
        if (faces) emoji.up(at);
        faces = false;
        if (!down) return;
        down = false;
        if (across && answer > 9 && touched != null) reply(touched.line);
        if (along || across) return;
        if (held != null) return;
        if (!shut() && draft.has(at)) {
            if (!voice.on()) draft.touch(at);
            return;
        }
        if (touched != null) press(touched.line, at);
        else draft.field.focused = false;
    }

    /** What's above everything else and has the finger. */
    private int over;

    /** Whether there's ink below the finger, which goes away under it. */
    private boolean wipes(Vector2f at) {
        if (touched == null || touched.line.effect != Effect.INK || touched.later != null) return false;
        touched.line.clear = Util.getMeasuringTimeMs() - (Show.covered(touched.line.clear) < 0.5F ? 350 : 0);
        return true;
    }

    private void press(Chats.Line line, Vector2f at) {
        Media.Shot shot = line.shot;
        float top = top();
        if (touched.later != null) {
            waits(touched.later, at);
            return;
        }
        if (line.failed()) failed(line, at);
        else if (line.effect == Effect.INK && Show.covered(line.clear) > 0.5F) line.clear = Util.getMeasuringTimeMs();
        else if (line.poll != null) {
            Poll.Choice choice = bubbles.pick(touched, at.x, at.y - top);
            if (choice != null) phone.chats.vote(talk, line, choice);
            else if (bubbles.adds(touched, at.x, at.y - top)) {
                draft.field.focused = false;
                page.ask(Ask.name(Canvas.say("add_choice"), "", Canvas.say("add"), text -> phone.chats.suggest(talk, line, text)));
            }
        } else if (line.match != null) page.play(talk, line.match.kind, line);
        else if (shot != null && shot.sticker && !shot.hidden && !shot.gone) draft.field.focused = false;
        else if (touched.pin != null) place(touched, at);
        else if (touched.post != null) phone.open(App.CUBIT, touched.post[2] + ":" + touched.post[1]);
        else if (shot == null) draft.field.focused = false;
        else if (shot.hidden || shot.gone && shot.letter != null) {
            shot.hidden = shot.gone = false;
            phone.chats.fetch(talk, line);
        } else if (shot.file != null && shot.speech != null) {
            Path file = phone.chats.media.file(shot.file);
            float part = bubbles.along(touched, at.x);
            if (part >= 0 && phone.voices.has(file) && phone.voices.player.tape() != null) phone.voices.seek(file, part * phone.voices.player.tape().seconds());
            else phone.chats.listen(talk, line);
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
        if (line.shot == null && line.match == null && talk.group == null && Chats.player(talk.player()) != null) all.add(new Popup.Choice(Canvas.Mark.CHAT, "as_text", () -> phone.chats.plainly(talk, line)));
        all.add(new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> phone.chats.remove(talk, line)));
        boolean above = at.y > 100;
        popup.open(Canvas.RIGHT - Bubbles.SIDE, above ? at.y - 5 : at.y + 5, above, all);
    }

    private void hold(Bubbles.Piece piece) {
        Chats.Line line = piece.line;
        List<Popup.Choice> all = new ArrayList<>();
        if (piece.later != null) {
            waits(piece.later, start);
            down = false;
            return;
        }
        if (answers(line)) all.add(new Popup.Choice(Canvas.Mark.UNDO, "reply", () -> reply(line)));
        if (phone.chats.takesBack(talk, line)) all.add(new Popup.Choice(Canvas.Mark.HISTORY, "undo_send", () -> phone.chats.takeBack(talk, line)));
        if (phone.chats.edits(talk, line)) all.add(new Popup.Choice(Canvas.Mark.PENCIL, "edit", () -> change(line)));
        if (piece.stuck != null) {
            Chats.Line last = piece.stuck.getLast();
            all.add(new Popup.Choice(Canvas.Mark.STICKER, "remove_sticker", () -> {
                if (phone.chats.takesBack(talk, last)) phone.chats.takeBack(talk, last);
                phone.chats.remove(talk, last);
            }));
        }
        if (!line.text.isEmpty() && line.poll == null && line.match == null) all.add(new Popup.Choice(Canvas.Mark.COPY, "copy", () -> MinecraftClient.getInstance().keyboard.setClipboard(line.text)));
        if (line.shot != null && line.shot.speech != null) {
            Media.Shot shot = line.shot;
            if (shot.said != null && !shot.said.isEmpty()) all.add(new Popup.Choice(Canvas.Mark.COPY, "copy", () -> MinecraftClient.getInstance().keyboard.setClipboard(shot.said)));
            if (shot.file != null && !shot.hidden) all.add(new Popup.Choice(Canvas.Mark.WAVEFORM, "save_memo", () -> phone.memos.bring(phone.chats.media.file(shot.file), line.mine ? Canvas.say("voice_message") : Contacts.name(line.from))));
        } else if (line.shot != null && line.shot.file != null && !line.shot.hidden) {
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
        return effects.isOpen() ? null : stickers.isOpen() ? stickers.sheet(from, by) : later.isOpen() ? later.sheet(from) : picker.isOpen() ? picker.sheet(from, by) : null;
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (later.isOpen()) later.wheel(at, down);
        else if (emoji.has(at) && held == null && !popup.isOpen() && !picker.isOpen()) emoji.slide((float) down * 14);
        else super.wheel(at, down);
    }

    @Override
    void across(Vector2f at, double right) {
        if (emoji.has(at) && held == null && !popup.isOpen() && !picker.isOpen()) emoji.slide((float) right * 14);
    }

    @Override
    void slide(float by) {
        if (effects.isOpen() || later.isOpen() || changes != null) return;
        if (stickers.isOpen()) stickers.slide(by);
        else if (picker.isOpen()) picker.slide(by);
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
        // Holding the button to send shows what else it can do.
        if (sends && !effects.isOpen() && rich() && draft.pin == null && Util.getMeasuringTimeMs() - since > HOLD) {
            draft.field.focused = false;
            popup.close();
            String words = draft.field.real();
            effects.open(words.isBlank() && draft.photos.size() > 1 ? Canvas.say("photos_number", draft.photos.size()) : words, phone.chats.green(talk), this::send);
        }
        plays();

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

        int clear = Canvas.BACK & 0xFFFFFF;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, HEAD - Canvas.Y + 2, 0, Canvas.BACK, Canvas.BACK, Canvas.BACK, Canvas.BACK, Canvas.BACK, Canvas.mix(clear, Canvas.BACK, 0.9F), clear);
        c.fade(Canvas.X, bottom - 6, Canvas.WIDTH, Canvas.BOTTOM - bottom + 6, 0, clear, Canvas.mix(clear, Canvas.BACK, 0.85F), Canvas.BACK, Canvas.BACK);
        head(c);
        if (shut() && talk.stranger()) unknown(c, bottom);
        else if (shut()) c.centered(Canvas.say("talks.not_in"), Canvas.MIDDLE, bottom + 1.5F, 0.42F, Canvas.SOFT);
        else {
            if (asks()) known(c, bottom);
            boolean green = phone.chats.green(talk);
            draft.speaks = talks() ? this::speak : null;
            if (phone.voices.deaf()) c.centered(Canvas.say("no_microphone"), Canvas.MIDDLE, draft.bottom() - 15.4F, 0.36F, Canvas.ORANGE);
            if (voice.on()) voice.draw(c, draft.bottom(), seconds, green, this::send);
            else draft.draw(c, phone, Canvas.say(green ? "text_message" : "message"), green, this::more, this::send, this::faces, emoji.isOpen());
            emoji.draw(c, seconds);
        }
        if (held != null) held(c, seconds);
        else popup.draw(c, seconds, true);
        picker.draw(c, seconds);
        later.draw(c, seconds);
        stickers.draw(c, seconds);
        if (changes != null) changing(c, seconds);
        Chats.Line shows = bubbles.show.line();
        Bubbles.Piece piece = shows == null ? null : bubbles.piece(shows);
        if (piece != null) bubbles.show.glass(c, piece.x, top + piece.y, piece.wide, piece.high, () -> bubbles.one(c, piece, 0, top + piece.y));
        effects.draw(c, seconds, phone.chats.green(talk) ? Canvas.GREEN : Canvas.BLUE);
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
        boolean opens = !shut();
        float wide = c.boldWidth(name) * size + (opens ? 9 : 6), x = Canvas.MIDDLE - wide / 2, y = Canvas.TOP + 12;
        boolean lit = c.lit(c.spot(Math.min(x, Canvas.MIDDLE - avatar / 2), Canvas.TOP, Math.max(wide, avatar), 19, this::who));
        MessagesPage.avatar(c, talk.name, Canvas.MIDDLE - avatar / 2, Canvas.TOP + 1, avatar);
        c.glass(x, y, wide, 6, 3, Canvas.bar(lit));
        c.bold(name, x + 3, y + 1.55F, size, Canvas.INK);
        if (opens) c.mark(Canvas.Mark.NEXT, x + wide - 5, y + 1.55F, 3, Canvas.SOFT);
        if (talk.group != null && !shut() && phone.calls.running(talk.name)) join(c);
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
        if (talk.group != null) page.group(talk);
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
        boolean rich = rich();
        if (rich) all.add(new Popup.Choice(Canvas.Mark.STICKER, "stickers", () -> {
            emoji.close();
            stickers.open();
        }));
        all.add(new Popup.Choice(Canvas.Mark.PIN, "location", this::place));
        all.add(new Popup.Choice(Canvas.Mark.CLOCK, "send_later", this::when));
        if (rich) all.add(new Popup.Choice(Canvas.Mark.CHART, "poll", () -> page.poll(talk)));
        if (rich && talk.group == null) all.add(new Popup.Choice(Canvas.Mark.GAME, "games", this::games));
        popup.open(Canvas.X + 3, draft.top() - 2, true, all);
    }

    private void games() {
        List<Popup.Choice> all = new ArrayList<>();
        for (Match.Kind kind : Match.Kind.values())
            all.add(new Popup.Choice(switch (kind) {
                case POOL -> Canvas.Mark.EIGHT;
                case SEA -> Canvas.Mark.BOAT;
                case CHESS -> Canvas.Mark.PAWN;
                case FOUR -> Canvas.Mark.FOUR;
            }, "game." + kind.id(), () -> page.play(talk, kind, null)));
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
