package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Friends and pets on the same map as in Maps, with a sheet over its lower half: the list of all of them, or everything about one. The map always has whoever
 * is looked at in the middle of what the sheet leaves of it.
 */
final class FindMyPage extends Page {
    private enum Tab {
        PEOPLE(Canvas.Mark.PEOPLE), PETS(Canvas.Mark.PAW), ME(Canvas.Mark.PERSON_CIRCLE);

        final Canvas.Mark mark;

        Tab(Canvas.Mark mark) {
            this.mark = mark;
        }

        String title() {
            return Canvas.say("find." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** Somebody on the map, on the way from where they were a moment ago to where they are. */
    private static final class Point {
        double x, v, down;
        int blockX, blockZ;
        long looked, drawn;
        /** Where it was drawn. */
        float atX, atY;
    }

    private static final float CLOSEST = 4, FARTHEST = 0.125F, LOW = 54, HIGH = 106, HEAD = 16.5F, ROW = 15.4F, PIN = 10.4F;
    /** How close the map is by itself, how far away at most, and how far away somebody can be to still be on it then. */
    private static final float CLOSE = 1.4F, WIDEST = 0.3F, REACH = 160;
    private Tab tab = Tab.PEOPLE;
    private float light;
    /** What the map has in its middle: the player without anything, somebody, or whatever it was moved to. */
    private double x, v;
    private float zoom = CLOSE;
    private boolean moved, placed, zoomed;
    private @Nullable UUID shown;
    private boolean up = true;
    private final Pull pull = new Pull();
    private final Map<UUID, Point> points = new HashMap<>();
    private final Nearby nearby = new Nearby();
    private final Invite invite;
    private @Nullable Ask question;
    private @Nullable Vector2f last;
    private float far;
    private long drawn;

    FindMyPage(Phone phone) {
        super(phone, App.FINDMY);
        invite = new Invite(phone, name -> {
            UUID uuid = phone.findmy.account(name);
            FindMy.Friend one = uuid == null ? null : phone.findmy.of(uuid);
            if (one != null && phone.findmy.friends().contains(one)) show(Tab.PEOPLE, uuid);
        });
    }

    /** "people", "pets" or "me", or who it's about, like pet:(number). */
    @Override
    void start(String how) {
        nearby.close();
        invite.close();
        int end = how.indexOf(':');
        try {
            if (end > 0) show(how.startsWith("pet") ? Tab.PETS : Tab.PEOPLE, UUID.fromString(how.substring(end + 1)));
            else {
                tab = how.equals("pets") ? Tab.PETS : how.equals("me") ? Tab.ME : Tab.PEOPLE;
                hide();
            }
        } catch (IllegalArgumentException e) {
            hide();
        }
        light = tab.ordinal();
    }

    @Override
    void closed() {
        nearby.close();
        invite.close();
        if (question != null) question.close();
    }

    @Override
    boolean back() {
        if (question != null && !question.gone()) question.close();
        else if (invite.close() || nearby.close()) return true;
        else if (shown != null) hide();
        else return false;
        return true;
    }

    private void to(Tab other) {
        if (tab == other && shown == null) up = !up;
        tab = other;
        hide();
    }

    private void show(Tab where, UUID who) {
        tab = where;
        shown = who;
        scroll.at = 0;
        moved = zoomed = false;
        up = true;
    }

    private void hide() {
        shown = null;
        scroll.at = 0;
        moved = zoomed = false;
    }

    private FindMy.@Nullable Friend friend() {
        return shown == null || tab != Tab.PEOPLE ? null : phone.findmy.of(shown);
    }

    private Pets.@Nullable Pet pet() {
        return shown == null || tab != Tab.PETS ? null : phone.findmy.pets.of(shown);
    }

    // ---------------------------------------------------------------- the finger

    private float top() {
        return Canvas.BOTTOM - LOW - (HIGH - LOW) * pull.part;
    }

    private float middle() {
        return (Canvas.TOP + top()) / 2;
    }

    @Override
    boolean touches(Vector2f at) {
        return !invite.isOpen() && !nearby.isOpen() && at.y < top();
    }

    @Override
    void down(Vector2f at) {
        last = new Vector2f(at);
        far = 0;
    }

    @Override
    void drag(Vector2f at) {
        if (last == null) return;
        far += at.distance(last);
        if (far > 2) {
            moved = true;
            x -= (at.x - last.x) / zoom;
            v -= (at.y - last.y) / zoom / MapsPage.LOW;
        }
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (last == null) return;
        last = null;
        if (far > 2) return;
        UUID best = null;
        float near = 7;
        for (Map.Entry<UUID, Point> one : points.entrySet()) {
            if (one.getValue().drawn != drawn) continue;
            float by = at.distance(one.getValue().atX, one.getValue().atY - PIN * 0.8F);
            if (by >= near) continue;
            near = by;
            best = one.getKey();
        }
        if (best != null) show(tab, best);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (nearby.isOpen()) return;
        if (invite.isOpen() || at.y >= top()) {
            super.wheel(at, down);
            return;
        }
        float to = Within.of(zoom * (float) Math.pow(1.25, -down), FARTHEST, CLOSEST);
        if (moved) {
            x += (at.x - Canvas.MIDDLE) * (1 / zoom - 1 / to);
            v += (at.y - middle()) * (1 / zoom - 1 / to) / MapsPage.LOW;
        }
        zoom = to;
        zoomed = true;
    }

    @Override
    void slide(float by) {
        if (invite.isOpen()) invite.slide(by);
        else super.slide(by);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (invite.isOpen()) return invite.sheet(down);
        if (nearby.isOpen() || from.y < top()) return null;
        boolean handle = from.y < top() + HEAD;
        return handle || down < 0 && !up || down > 0 && up && scroll.at == 0 ? sheet(pull, HIGH - LOW, open -> up = open) : null;
    }

    // ---------------------------------------------------------------- the map

    @Override
    boolean pale() {
        return false;
    }

    @Override
    boolean paleBelow() {
        return !nearby.isOpen() && super.pale();
    }

    private float showX(double block) {
        return (float) ((block - x) * zoom) + Canvas.MIDDLE;
    }

    private float showY(double down) {
        return (float) ((down - v) * zoom * MapsPage.LOW) + middle();
    }

    /** Where the map's own middle is, which is lower than the one of what can be seen of it. */
    private double mapped() {
        return v + (Canvas.Y + Canvas.HEIGHT / 2F - middle()) / zoom / MapsPage.LOW;
    }

    @Override
    boolean back(Canvas c) {
        MapsPage.map(c, phone.atlas, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, x + (Canvas.WIDTH - phone.pane(this).width()) / 2F / zoom, mapped(), zoom);
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Pose.STATUS + 24, 0, 0xA0000000, 0x78000000, 0x00000000);
        return true;
    }

    /** Everybody who isn't too far away is on it, and it's never closer than it has to be. */
    private void fit(double left, double right, double up, double down, float seconds) {
        float wide = Canvas.WIDTH - 22, high = top() - Canvas.TOP - 24;
        float to = Within.of((float) Math.min(wide / Math.max(1, right - left), high / Math.max(1, (down - up) * MapsPage.LOW)), WIDEST, CLOSE);
        if (!zoomed) zoom = placed ? zoom + (to - zoom) * (1 - (float) Math.exp(-seconds * 9)) : to;
        // The pins are above their places.
        aim((left + right) / 2, (up + down) / 2 - PIN * 0.7F / zoom / MapsPage.LOW, seconds);
    }

    /** Goes there smoothly, unless it's far away. */
    private void aim(double toX, double toV, float seconds) {
        double by = Math.hypot(toX - x, toV - v);
        float part = !placed || by * zoom > 400 ? 1 : 1 - (float) Math.exp(-seconds * 11);
        x += (toX - x) * part;
        v += (toV - v) * part;
        placed = true;
    }

    /** The map shows what's on top, so whoever's in a cave is on the ground above it. */
    private Point point(UUID who, double atX, double atZ, float seconds) {
        long now = Util.getMeasuringTimeMs();
        int blockX = (int) Math.floor(atX), blockZ = (int) Math.floor(atZ);
        Point one = points.get(who);
        boolean fresh = one == null || Math.hypot(one.x - atX, one.down - atZ) > 40;
        if (fresh) points.put(who, one = new Point());
        if (fresh || one.blockX != blockX || one.blockZ != blockZ || now - one.looked > 1000) {
            one.looked = now;
            one.blockX = blockX;
            one.blockZ = blockZ;
            one.down = atZ;
        }
        double to = phone.atlas.show(blockX, blockZ) + atZ - blockZ;
        float part = fresh ? 1 : 1 - (float) Math.exp(-seconds * 9);
        one.x += (atX - one.x) * part;
        one.v += (to - one.v) * part;
        one.down = atZ;
        one.drawn = drawn;
        return one;
    }

    private interface Face {
        void draw(float x, float y, float size);
    }

    /** A face in a white ring, with a tip that's on the place. */
    private void pin(Canvas c, UUID who, Point at, boolean live, Face face) {
        boolean big = who.equals(shown);
        float size = big ? PIN * 1.3F : PIN, px = at.atX = showX(at.x), py = at.atY = showY(at.v), half = size / 2 + 1.1F, middle = py - half - 1.6F;
        if (px < Canvas.X - 12 || px > Canvas.RIGHT + 12 || py < Canvas.Y - 4 || py > top() + 24) return;
        int ring = live ? Canvas.WHITE : 0xFFC4C4CA;
        for (int i = 2; i > 0; i--) c.disc(px, middle + 0.4F, half + i * 0.5F, 0x16000000);
        c.shape(new float[]{px - half * 0.42F, px + half * 0.42F, px}, new float[]{middle + half * 0.84F, middle + half * 0.84F, py}, ring);
        c.disc(px, middle, half, ring);
        face.draw(px - size / 2, middle - size / 2, size);
        if (!live) c.disc(px, middle, size / 2, 0x50E8E8EC);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long now = System.nanoTime();
        float seconds = Math.min((now - drawn) / 1e9F, 0.1F);
        drawn = now;
        FindMy find = phone.findmy;
        if (shown != null && friend() == null && pet() == null) hide();
        if (!phone.again && tab == Tab.PEOPLE) find.looks(friend());
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        String world = MapsPage.world();
        pull.go(up, seconds * 13);

        record One(UUID who, Point at, boolean live, Face face) {
        }
        List<One> all = new ArrayList<>();
        if (tab == Tab.PEOPLE) for (FindMy.Friend one : find.friends()) {
            if (!find.placed(one) || !one.world.equals(world)) continue;
            double[] at = find.at(one);
            all.add(new One(one.uuid, point(one.uuid, at[0], at[2], seconds), find.live(one), (fx, fy, size) -> Contacts.face(c, one.name, fx, fy, size)));
        }
        if (tab == Tab.PETS) for (Pets.Pet one : find.pets.all()) {
            if (one.world.equals(world) && (!one.dead || one.uuid.equals(shown))) all.add(new One(one.uuid, point(one.uuid, one.nowX(), one.nowZ(), seconds), one.here(), (fx, fy, size) -> PetFaces.draw(c, one, fx, fy, size)));
        }
        One looked = null;
        for (One one : all) if (one.who.equals(shown)) looked = one;
        double down = player == null ? 0 : MapsPage.down(player);
        if (!moved && looked != null) fit(looked.at.x, looked.at.x, looked.at.v, looked.at.v, seconds);
        else if (!moved && player != null && zoomed) aim(player.getX(), down, seconds);
        else if (!moved && player != null) {
            double left = player.getX(), right = left, first = down, last = down;
            for (One one : all) {
                if (Math.max(Math.abs(one.at.x - player.getX()), Math.abs(one.at.v - down)) > REACH) continue;
                left = Math.min(left, one.at.x);
                right = Math.max(right, one.at.x);
                first = Math.min(first, one.at.v);
                last = Math.max(last, one.at.v);
            }
            fit(left, right, first, last, seconds);
        }

        // Glass needs all of it behind itself, also where the map is already there.
        if (!backed || Canvas.bare) MapsPage.map(c, phone.atlas, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, x, mapped(), zoom);
        if (player != null) MapsPage.player(c, showX(player.getX()), showY(down), player.getYaw());
        all.sort(java.util.Comparator.comparing((One one) -> one.who.equals(shown)).thenComparing(one -> one.at.v));
        for (One one : all) pin(c, one.who, one.at, one.live, one.face);
        if (!backed) c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Pose.STATUS + 6, 0, 0xA0000000, 0x78000000, 0x00000000);

        if (moved) {
            float bx = Canvas.RIGHT - 9, by = Canvas.TOP + 9;
            c.glass(bx - 6, by - 6, 12, 12, 6, c.lit(c.spot(bx - 6, by - 6, 12, 12, () -> moved = false)) ? Canvas.GRAY : Canvas.sheet());
            c.mark(Canvas.Mark.ARROW, bx - 4, by - 4, 8, Canvas.BLUE);
        }
        sheet(c);
        if (shown == null) bar(c, seconds);
        invite.draw(c, seconds);
        nearby.draw(c, seconds);
        if (question != null) question.draw(c, seconds);
        if (question != null && question.gone()) question = null;
    }

    private void sheet(Canvas c) {
        float top = top(), under = shown == null ? Canvas.BOTTOM - ClockPage.BAR + 3 : 9;
        for (int i = 3; i > 0; i--) c.box(Canvas.X, top - i * 0.6F, Canvas.WIDTH, 14, 8, 0x0C000000);
        c.box(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top + 9, 8, ground());
        c.spot(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, () -> {
        });
        // Cards are one step lighter than what they're on, also in the dark, where a page itself would be black.
        int was = Canvas.CARD;
        if (Canvas.isDark()) Canvas.CARD = 0xFF2C2C2E;
        try {
            float from = top + HEAD;
            c.clip(from, Canvas.BOTTOM);
            FindMy.Friend friend = friend();
            Pets.Pet pet = pet();
            float y = from - scroll.at, end = friend != null ? friend(c, friend, y) : pet != null ? pet(c, pet, y) : switch (tab) {
                case PEOPLE -> people(c, y);
                case PETS -> pets(c, y);
                case ME -> me(c, y);
            };
            c.clip();
            scroll.fit(end - y + under, Canvas.BOTTOM - from);
        } finally {
            Canvas.CARD = was;
        }
        head(c, top);
    }

    private static int ground() {
        return Canvas.isDark() ? 0xFF1C1C1E : 0xFFF2F2F7;
    }

    private void head(Canvas c, float top) {
        if (scroll.at > 0.5F) c.fade(Canvas.X, top + HEAD, Canvas.WIDTH, 4, 0, ground(), ground() & 0xFFFFFF);
        c.box(Canvas.MIDDLE - 5, top + 1.6F, 10, 1, 0.5F, Canvas.FAINT);
        FindMy.Friend friend = friend();
        Pets.Pet pet = pet();
        String title = friend != null ? friend.title() : pet != null ? pet.title() : tab.title();
        c.bold(c.boldFit(title, 0.64F, Canvas.WIDTH - 24), Canvas.X + 5, top + 6.4F, 0.64F, Canvas.INK);
        if (shown != null) small(c, Canvas.Mark.CROSS, top, this::hide);
        else if (tab == Tab.PEOPLE) small(c, Canvas.Mark.PLUS, top, () -> invite.open(null));
    }

    private void small(Canvas c, Canvas.Mark mark, float top, Runnable action) {
        float middle = Canvas.RIGHT - 9.5F, y = top + 9;
        boolean lit = c.lit(c.spot(middle - 6, y - 6, 12, 12, action));
        c.disc(middle, y, 4.6F, lit ? Canvas.GRAY : Canvas.isDark() ? 0xFF3A3A3C : 0xFFE3E3E8);
        c.mark(mark, middle - 2.4F, y - 2.4F, 4.8F, mark == Canvas.Mark.PLUS ? Canvas.INK : Canvas.SOFT);
    }

    private void bar(Canvas c, float seconds) {
        float wide = Math.min(Canvas.WIDTH - 14, 66), left = Canvas.MIDDLE - wide / 2, y = ClockPage.BAR, high = ClockPage.HIGH;
        c.fade(Canvas.X, y - 7, Canvas.WIDTH, Canvas.BOTTOM - y + 7, 0, ground() & 0xFFFFFF, Canvas.mix(ground(), ground() & 0xFFFFFF, 0.2F), ground());
        c.spot(Canvas.X, y, Canvas.WIDTH, Canvas.BOTTOM - y, () -> {
        });
        light = Phone.toward(light, tab.ordinal(), seconds * 16);
        Tab[] all = Tab.values();
        float each = (wide - 1.6F) / all.length;
        c.glass(left, y, wide, high, high / 2, Canvas.bar(false));
        c.box(left + 0.8F + light * each, y + 0.8F, each, high - 1.6F, high / 2 - 0.8F, (Canvas.isDark() ? 0x1C000000 : 0x17000000) | Canvas.INK & 0xFFFFFF);
        for (Tab one : all) {
            float middle = left + 0.8F + (one.ordinal() + 0.5F) * each;
            int color = one == tab ? Canvas.BLUE : Canvas.INK;
            if (c.lit(c.spot(middle - each / 2, y, each, high, () -> to(one))) && one != tab) c.box(middle - each / 2, y + 0.8F, each, high - 1.6F, high / 2 - 0.8F, 0x12000000 | Canvas.INK & 0xFFFFFF);
            c.mark(one.mark, middle - 2.8F, y + 1.7F, 5.6F, color);
            c.boldCentered(one.title(), middle, y + 8.5F, 0.26F, color);
            if (one == Tab.PEOPLE) c.badge((int) phone.findmy.friends().stream().filter(who -> who.asks && !who.follows()).count(), middle + 6.4F, y + 0.7F, 0.28F);
        }
    }

    // ---------------------------------------------------------------- the lists

    static String when(long time) {
        long minutes = Math.max(0, System.currentTimeMillis() - time) / 60_000, hours = minutes / 60, days = hours / 24;
        return minutes < 1 ? Canvas.say("now_title") : hours < 1 ? Canvas.say("find.minutes", minutes) : days < 1 ? Canvas.say("find.hours", hours) : Canvas.say(days == 1 ? "find.day_ago" : "find.days", days);
    }

    private static String since(String where, long time) {
        return Canvas.say("find.since", where, when(time));
    }

    static String dimension(String world) {
        return new Pin(0, null, 0, world).where();
    }

    /** Where a friend is, in as many words as there's room for below a name. */
    private String under(FindMy.Friend one) {
        FindMy find = phone.findmy;
        if (!one.theirs) return Canvas.say(one.asks && !one.follows() ? "find.asks" : "find.follower");
        if (one.where == FindMy.Where.HIDDEN) return Canvas.say("find.nowhere");
        if (find.live(one)) return since(dimension(one.world), one.seen);
        boolean here = find.here(one), later = one.heard > one.seen;
        if (!here && later) {
            String where = switch (one.where) {
                case SERVER -> one.address;
                case OWN -> Canvas.say("find.own");
                default -> Canvas.say("find.online");
            };
            return FindMy.fresh(one) || one.where != FindMy.Where.ONLINE ? since(where, one.heard) : Canvas.say("find.last", when(one.heard));
        }
        if (find.placed(one)) return since(dimension(one.world), one.seen);
        return Canvas.say(here ? "find.this_server" : "find.nowhere");
    }

    private @Nullable Toward toward(FindMy.Friend one) {
        if (!phone.findmy.placed(one) || !one.world.equals(MapsPage.world())) return null;
        double[] at = phone.findmy.at(one);
        return Toward.of(at[0], at[1], at[2]);
    }

    private static @Nullable Toward toward(Pets.Pet one) {
        return one.world.equals(MapsPage.world()) ? Toward.of(one.nowX(), one.nowY(), one.nowZ()) : null;
    }

    private void row(Canvas c, float y, String title, String under, String right, boolean last, Face face, Runnable action) {
        if (y > Canvas.BOTTOM || y + ROW < top()) return;
        float x = Canvas.X + 19, size = 0.47F, small = 0.37F;
        c.row(Canvas.X, y, Canvas.WIDTH, ROW, action);
        face.draw(Canvas.X + 5, y + 2.2F, 11);
        float room = Canvas.RIGHT - 4 - x;
        c.bold(c.boldFit(title, size, room), x, y + 3.2F, size, Canvas.INK);
        float wide = right.isEmpty() ? 0 : c.width(right) * small + 2;
        c.text(c.fit(under, small, room - wide), x, y + 8.8F, small, Canvas.SOFT);
        c.right(right, Canvas.RIGHT - 4, y + 8.8F, small, Canvas.SOFT);
        if (!last) c.rect(x, y + ROW - 0.12F, Canvas.RIGHT - x, 0.24F, Canvas.LINE);
    }

    private float people(Canvas c, float y) {
        List<FindMy.Friend> all = phone.findmy.friends();
        if (all.isEmpty()) return empty(c, y, "find.no_friends", "find.share_mine", () -> invite.open(null));
        for (int i = 0; i < all.size(); i++, y += ROW) {
            FindMy.Friend one = all.get(i);
            Toward way = toward(one);
            row(c, y, one.title(), way == null ? under(one) : when(one.seen), way == null ? "" : way.blocks(), i == all.size() - 1, (fx, fy, size) -> Contacts.face(c, one.name, fx, fy, size), () -> show(Tab.PEOPLE, one.uuid));
        }
        return y;
    }

    private float pets(Canvas c, float y) {
        List<Pets.Pet> all = phone.findmy.pets.all();
        if (all.isEmpty()) return empty(c, y, "find.no_pets", null, null);
        for (int i = 0; i < all.size(); i++, y += ROW) {
            Pets.Pet one = all.get(i);
            Toward way = one.dead ? null : toward(one);
            row(c, y, one.title(), way == null || one.carried() ? under(one) : when(one.seen), way == null ? "" : way.blocks(), i == all.size() - 1, (fx, fy, size) -> PetFaces.draw(c, one, fx, fy, size), () -> show(Tab.PETS, one.uuid));
        }
        return y;
    }

    private static String under(Pets.Pet one) {
        if (one.dead) return since(Canvas.say("find.died"), one.seen);
        if (one.carried()) return Canvas.say("find.shoulder");
        return since(dimension(one.world), one.seen);
    }

    private static float empty(Canvas c, float y, String key, @Nullable String button, @Nullable Runnable action) {
        c.centered(Canvas.say(key), Canvas.MIDDLE, y + 4, 0.46F, Canvas.SOFT);
        if (button == null) return y + 12;
        String text = Canvas.say(button);
        float wide = c.boldWidth(text) * 0.42F + 11, x = Canvas.MIDDLE - wide / 2;
        boolean lit = c.lit(c.spot(x, y + 10.4F, wide, 10.4F, action));
        c.box(x, y + 10.4F, wide, 10.4F, 5.2F, lit ? Canvas.GRAY : Canvas.isDark() ? 0xFF3A3A3C : 0xFFE3E3E8);
        c.boldCentered(text, Canvas.MIDDLE, y + 15.6F - 3.5F * 0.42F, 0.42F, Canvas.BLUE);
        return y + 23;
    }

    private float me(Canvas c, float y) {
        Look look = phone.look();
        Pin here = Pin.here();
        Rows r = new Rows(c, y);
        if (here != null) r.card(1).fact(here.where(), here.x() + ", " + here.y() + ", " + here.z()).end();
        r.card(3).toggle(Canvas.Mark.LOCATE, 0xFF34C759, Canvas.say("find.share_mine"), look.findMe, set(() -> look.findMe = !look.findMe))
            .toggle(Canvas.Mark.GLOBE, 0xFF0A84FF, Canvas.say("find.share_server"), look.findServer, set(() -> look.findServer = !look.findServer))
            .toggle(Canvas.Mark.ADD_PERSON, 0xFF8E8E93, Canvas.say("find.allow"), look.findAsks, set(() -> look.findAsks = !look.findAsks)).end();
        r.y -= 3.4F;
        r.foot(Canvas.say("find.share_server_info"));
        return r.y;
    }

    private Runnable set(Runnable what) {
        return () -> {
            what.run();
            phone.settings.changed();
        };
    }

    // ---------------------------------------------------------------- everything about one of them

    /** A large button with what it does in it, two of which are next to each other. */
    private static void tile(Canvas c, float x, float y, float wide, Canvas.Mark mark, int color, String title, String under, @Nullable Runnable action) {
        boolean lit = action != null && c.lit(c.spot(x, y, wide, 20, action));
        c.box(x, y, wide, 20, 5.6F, lit ? Canvas.mix(Canvas.CARD, Canvas.INK, 0.1F) : Canvas.CARD);
        c.disc(x + 6.2F, y + 6, 3.8F, action == null ? Canvas.FAINT : color);
        c.mark(mark, x + 6.2F - 2.4F, y + 6 - 2.4F, 4.8F, Canvas.WHITE);
        c.bold(c.boldFit(title, 0.4F, wide - 5), x + 2.8F, y + 11.4F, 0.4F, action == null ? Canvas.SOFT : Canvas.INK);
        c.text(c.fit(under, 0.33F, wide - 5), x + 2.8F, y + 15.4F, 0.33F, Canvas.SOFT);
    }

    /** The line below a name, and the numbers of the place. */
    private static float about(Canvas c, float y, String first, String second) {
        c.text(c.fit(first, 0.41F, Canvas.WIDTH - 10), Canvas.X + 5, y + 0.4F, 0.41F, Canvas.SOFT);
        if (second.isEmpty()) return y + 6.6F;
        c.text(c.fit(second, 0.41F, Canvas.WIDTH - 10), Canvas.X + 5, y + 5, 0.41F, Canvas.SOFT);
        return y + 11.2F;
    }

    private static String numbers(Places.@Nullable Place place) {
        return place == null ? "" : place.at();
    }

    private float find(Canvas c, float y, @Nullable Toward way, Runnable action) {
        float x = Rows.LEFT, wide = Rows.WIDE;
        boolean lit = way != null && c.lit(c.spot(x, y, wide, 12.4F, action));
        c.box(x, y, wide, 12.4F, 5.6F, lit ? Canvas.mix(Canvas.CARD, Canvas.INK, 0.1F) : Canvas.CARD);
        c.disc(x + 6.2F, y + 6.2F, 3.8F, way == null ? Canvas.FAINT : 0xFF34C759);
        if (way == null) c.mark(Canvas.Mark.ARROW, x + 3.8F, y + 3.8F, 4.8F, Canvas.WHITE);
        else if (way.here()) c.mark(Canvas.Mark.CHECK, x + 3.8F, y + 3.8F, 4.8F, Canvas.WHITE);
        else Toward.arrow(c, x + 6.2F, y + 6.2F, 4.6F, way.turn(), Canvas.WHITE);
        c.bold(Canvas.say("find.nearby"), x + 12.4F, y + 6.2F - 1.5F, 0.42F, way == null ? Canvas.SOFT : Canvas.INK);
        if (way != null) c.right(way.words(), x + wide - 4, y + 6.2F - 1.3F, 0.37F, Canvas.SOFT);
        return y + 12.4F + 5;
    }

    private float friend(Canvas c, FindMy.Friend one, float y) {
        FindMy find = phone.findmy;
        Places.Place place = one.where == FindMy.Where.HIDDEN ? null : find.place(one);
        Toward way = toward(one);
        boolean elsewhere = !find.here(one) && one.heard > one.seen;
        y = about(c, y, under(one), elsewhere ? "" : numbers(place));
        float half = (Rows.WIDE - 2.6F) / 2;
        tile(c, Rows.LEFT, y, half, Canvas.Mark.CHAT, 0xFF34C759, Canvas.say("contact"), Canvas.say("message"), () -> phone.talk(one.name));
        tile(c, Rows.LEFT + half + 2.6F, y, half, Canvas.Mark.ARROW, 0xFF0A84FF, Canvas.say("directions"), way == null ? place == null ? Canvas.say("find.nowhere_short") : dimension(place.world()) : way.blocks(),
            place == null ? null : () -> find.guide(() -> find.place(one)));
        y += 22.6F;
        if (way != null) y = find(c, y, way, () -> nearby.open(new Nearby.Goal(one.title(), () -> find.live(one) ? toward(one) : null, null, () -> false)));
        if (elsewhere && one.address != null) y = Sharing.card(c, List.of(new Sharing.Row(Canvas.Mark.COPY, one.address, () -> find.copy(one))), y);
        Rows r = new Rows(c, y);
        if (one.theirs) r.head(Canvas.say("find.notices")).card(1).toggle(null, 0, Canvas.say("find.tell_near"), one.tells, () -> find.tells(one, !one.tells)).end();
        r.card(one.theirs ? 2 : 3);
        if (one.follows()) r.act(Canvas.say("find.stop"), Canvas.RED, () -> find.stop(one));
        else r.act(Canvas.say("find.share_mine"), Canvas.BLUE, () -> invite.open(one.name));
        if (!one.theirs) r.act(Canvas.say("find.ask"), Canvas.BLUE, () -> {
            boolean on = find.ask(one.name);
            phone.island.tell(on ? Canvas.Mark.CHECK : Canvas.Mark.CROSS, on ? 0xFF30D158 : 0xFFFF453A, Canvas.say(on ? "find.asked" : "find.cannot"));
        });
        r.act(Canvas.say("find.remove"), Canvas.RED, () -> question = Ask.sure(Canvas.say("find.remove_sure", one.title()), Canvas.say("find.remove_info"), Canvas.say("remove"), () -> {
            find.remove(one);
            hide();
        })).end();
        if (one.follows() && one.mine != FindMy.FOREVER) {
            r.y -= 3.4F;
            r.foot(Canvas.say("find.ends", Canvas.HOUR.format(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(one.mine), java.time.ZoneId.systemDefault()))));
        }
        return r.y;
    }

    private static String hearts(float health) {
        return (Math.round(health) / 2F + "").replaceFirst("\\.0$", "");
    }

    private float pet(Canvas c, Pets.Pet one, float y) {
        FindMy find = phone.findmy;
        Toward way = toward(one);
        y = about(c, y, one.dead && one.end != null ? one.end : under(one), numbers(one.place()));
        float half = (Rows.WIDE - 2.6F) / 2;
        boolean plays = find.pets.plays(one), heard = one.here() && !one.carried() && !one.dead;
        tile(c, Rows.LEFT, y, half, plays ? Canvas.Mark.STOP : Canvas.Mark.SOUND, 0xFF0A84FF, Canvas.say(plays ? "find.stop_sound" : "find.play"), Canvas.say(plays ? "find.playing" : heard ? "find.in_range" : "find.not_near"),
            heard ? () -> find.pets.play(one) : null);
        tile(c, Rows.LEFT + half + 2.6F, y, half, Canvas.Mark.ARROW, 0xFF0A84FF, Canvas.say("directions"), way == null ? dimension(one.world) : way.blocks(), one.carried() ? null : () -> find.guide(one::place));
        y += 22.6F;
        if (!one.dead) y = find(c, y, way, () -> nearby.open(new Nearby.Goal(one.title(), () -> toward(one), one.dead ? null : () -> find.pets.play(one), () -> find.pets.plays(one))));
        Rows r = new Rows(c, y);
        boolean sits = one.kind.matches("minecraft:(?:wolf|cat|parrot)"), well = one.here() && one.most > 0 && !one.dead;
        r.card(1 + (sits && one.here() && !one.dead ? 1 : 0) + (well ? 1 : 0)).fact(Canvas.say("find.kind"), one.what());
        if (well) r.fact(Canvas.say("sees.health_title"), Canvas.say("find.hearts", hearts(one.health), hearts(one.most)));
        if (sits && one.here() && !one.dead) r.fact(Canvas.say("find.status"), Canvas.say(one.carried() ? "find.shoulder" : one.sits ? "find.sits" : "find.follows"));
        r.end();
        if (!one.dead) r.head(Canvas.say("find.notices")).card(1).toggle(null, 0, Canvas.say("find.tell_found"), one.tells, () -> find.pets.tells(one, !one.tells)).end();
        r.card(1).act(Canvas.say("find.remove_pet"), Canvas.RED, () -> question = Ask.sure(Canvas.say("find.remove_sure", one.title()), "", Canvas.say("remove"), () -> {
            find.pets.remove(one);
            hide();
        })).end();
        return r.y;
    }
}
