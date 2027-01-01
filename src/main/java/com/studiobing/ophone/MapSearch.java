package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The search: places by their names, and a pin for everything that looks like coordinates. It's also how a place is chosen for something, like for home. */
final class MapSearch extends MapPanel implements Siri.Writer {
    private static final float ROW = 12.2F;
    final Field field = new Field(60);
    /** What the place is for, or null to just go there. */
    private @Nullable Consumer<Places.Place> chosen;
    private String hint = "";
    private boolean listens;

    MapSearch(MapsPage page) {
        super(page);
    }

    void begin(String hint, @Nullable Consumer<Places.Place> chosen) {
        this.hint = hint;
        this.chosen = chosen;
        field.set("", false);
        field.focused = true;
        scroll.at = 0;
    }

    /** Writes down what's said instead of what's typed. */
    void listen() {
        if (listens) {
            hush();
            return;
        }
        phone.siri.write(this);
        // Somebody who's asked about the microphone first answers that, and presses again.
        listens = phone.look().meetsSiri;
    }

    private void hush() {
        listens = false;
        phone.siri.leave(this);
    }

    @Override
    public void follows(String words) {
        field.set(words, false);
        scroll.at = 0;
    }

    @Override
    public void done(String words) {
        listens = false;
        // A sentence ends with a dot, and a name doesn't.
        if (!words.isBlank()) follows(words.strip().replaceAll("[.!?]+$", ""));
    }

    @Override
    public void fails(String why) {
        listens = false;
        // Right where the words would have been.
        hint = why;
    }

    @Override
    void closed() {
        field.focused = false;
        hush();
    }

    @Override
    float[] stops() {
        return new float[]{MapSheet.FULL};
    }

    void type(String text) {
        if (listens) hush();
        field.type(text);
        scroll.at = 0;
    }

    void key(KeyInput input) {
        if (!input.isEnter()) {
            field.key(input);
            return;
        }
        // The first one is what was meant.
        Places.Place typed = typed();
        List<Places.Place> all = found();
        if (typed != null) choose(typed);
        else if (!field.text.isBlank() && !all.isEmpty()) choose(all.getFirst());
    }

    private void choose(Places.Place place) {
        Consumer<Places.Place> what = chosen;
        if (what == null) {
            page.look(place);
            return;
        }
        sheet.close(this);
        what.accept(place);
    }

    /** What the numbers lead to, which is a place that's there already if there's one. */
    private Places.@Nullable Place typed() {
        String world = MapsPage.world();
        Places.Place typed = world == null ? null : Places.typed(field.text, world);
        if (typed == null) return null;
        for (Places.Place one : phone.places.all()) if (one.x() == typed.x() && one.z() == typed.z() && one.world().equals(typed.world()) && (typed.y() == null || typed.y().equals(one.y()))) return one;
        return typed;
    }

    /** Everything that has a name, once, with what's in the search in it. */
    private List<Places.Place> found() {
        String text = field.text.strip().toLowerCase(Locale.ROOT);
        List<Places.Place> all = new ArrayList<>();
        if (chosen != null) add(all, here(), text);
        add(all, guides().home(), text);
        add(all, guides().work(), text);
        add(all, Places.death(), text);
        for (Places.Place one : page.closest(phone.places.all())) add(all, one, text);
        for (Guides.Guide guide : guides().all()) for (Places.Place one : guide.places) add(all, one, text);
        for (Places.Place one : guides().recents()) add(all, one, text);
        return all;
    }

    private static Places.@Nullable Place here() {
        var player = MinecraftClient.getInstance().player;
        String world = MapsPage.world();
        return player == null || world == null ? null : new Places.Place(Canvas.say("maps.here"), world, player.getBlockX(), player.getBlockZ(), player.getBlockY());
    }

    private static void add(List<Places.Place> to, Places.@Nullable Place one, String text) {
        if (one != null && one.name().toLowerCase(Locale.ROOT).contains(text) && to.stream().noneMatch(there -> Guides.same(there, one))) to.add(one);
    }

    @Override
    void draw(Canvas c) {
        MapSheet s = sheet;
        float from = s.top + MapSheet.LIST, y = from - scroll.at, x = s.left + 0.6F, wide = s.wide - 1.2F;
        Places.Place typed = typed();
        List<Places.Place> all = found();
        all.remove(typed);
        s.below(c, from);
        if (typed != null) {
            boolean there = MapSign.saved(phone, typed) != null;
            String far = page.far(typed);
            // Numbers are never cut, or they'd be other ones.
            s.row(c, MapSign.of(phone, typed), there ? typed.name() : typed.at(), there ? page.about(typed) : far.isEmpty() ? typed.name() : far, x, y, wide, ROW, all.isEmpty(), () -> choose(typed), null);
            y += ROW;
        }
        String here = Canvas.say("maps.here");
        for (Places.Place place : all) {
            boolean own = chosen != null && place.name().equals(here);
            s.row(c, own ? MapSign.HERE : MapSign.of(phone, place), place.name(), own ? place.at() : page.about(place), x, y, wide, ROW, place == all.getLast(), () -> choose(place), null);
            y += ROW;
        }
        scroll.fit(y - from + scroll.at + Pose.HOME, s.bottom - from);
        if (all.isEmpty() && typed == null && !Places.typing(field.text)) c.firmCentered(Canvas.say(field.text.isBlank() ? "no_places" : "no_results"), s.left + s.wide / 2, from + 24, 0.4F, s.soft());
        s.clip(c);
        int ground = MapSheet.ground();
        if (scroll.at > 0) c.fade(s.left, from, s.wide, 3, 0, ground, ground & 0xFFFFFF);
        bar(c);
    }

    private void bar(Canvas c) {
        MapSheet s = sheet;
        float y = s.top + MapSheet.IN, x = s.left + MapSheet.IN, wide = s.wide - 2 * MapSheet.IN - 1.34F - 8, line = y + MapSheet.BAR / 2;
        s.tap(c, x, y, wide, MapSheet.BAR, () -> field.focused = true);
        MapHome.field(c, s, x, y, wide, false, 1);
        if (listens && field.text.isEmpty()) c.firm(Canvas.say(phone.siri.ready() ? "maps.listening" : "siri.starting"), x + 7.1F, line - 3.5F * 0.32F, 0.32F, s.soft());
        else write(c, x + 7.1F, line, wide - 7.1F - 8.4F);
        float end = x + wide - 4.5F;
        if (listens || field.text.isEmpty()) {
            if (listens) c.disc(end, line, 2.6F + phone.siri.loud() * 1.2F, 0x383F8FF7);
            boolean on = s.tap(c, end - 4.5F, y, 9, MapSheet.BAR, this::listen);
            MapSheet.mic(c, end, line, on || listens ? s.link() : s.ink());
        } else {
            boolean on = s.tap(c, end - 4.5F, y, 9, MapSheet.BAR, () -> {
                field.set("", false);
                field.focused = true;
            });
            c.disc(end, line, 1.9F, on ? Canvas.SOFT : Canvas.FAINT);
            c.mark(Canvas.Mark.CROSS, end - 1.25F, line - 1.25F, 2.5F, Canvas.isDark() ? 0xFF3A3A3D : Canvas.WHITE);
        }
        s.round(c, Canvas.Mark.CROSS, s.left + s.wide - MapSheet.IN - 4, line, 4, () -> sheet.close(this));
    }

    /** What's in it. {@link Field} has larger letters than there's room for here. */
    private void write(Canvas c, float x, float line, float room) {
        float size = 0.32F, y = line - 3.5F * size;
        if (field.text.isEmpty()) c.firm(c.fit(hint, size, room), x + 0.5F, y, size, Canvas.SOFT);
        int from = 0;
        while (from < field.caret() && c.width(field.text.substring(from, field.caret())) * size > room - 1) from++;
        String shown = c.fit(field.text.substring(from), size, room, "");
        if (field.all()) c.box(x - 0.4F, line - 2, c.width(shown) * size + 0.8F, 4, 0.5F, 0x663F8FF7);
        c.firm(shown, x, y, size, Canvas.INK);
        if (!field.all() && Util.getMeasuringTimeMs() / 500 % 2 == 0) c.rect(x + c.width(field.text.substring(from, field.caret())) * size, line - 1.8F, 0.4F, 3.6F, sheet.link());
    }
}
