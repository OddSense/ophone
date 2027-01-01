package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Everything about one player: how many follow them, a few words, and all their posts. */
final class ProfileView extends CubitPage.View {
    private static final float FACE = 18;
    final UUID player;
    /** Whether it's the place in the bar for the player's own, without a way back. */
    private final boolean root;
    private final HomeView.Older older = new HomeView.Older();
    private boolean asked;

    ProfileView(CubitPage page, UUID player, boolean root) {
        super(page);
        this.player = player;
        this.root = root;
    }

    private void ask() {
        if (asked || !feed.cubit.connected()) return;
        asked = true;
        Runnable nothing = () -> {
        };
        feed.cubit.who(player, nothing);
        feed.cubit.follows(player, nothing);
    }

    @Override
    void draw(Canvas c) {
        c.back();
        ask();
        feed.watch(List.of());
        boolean mine = player.equals(feed.me()), blocked = feed.blocks(player), banned = feed.banned(player);
        List<Bit> posts = feed.by(player);
        float top = root ? Canvas.LARGE : Canvas.LIST, from = top + 1 - scroll.at, y = from;
        c.clip(top, Canvas.BOTTOM);
        Bit live = feed.live(player);
        if (live == null) page.face(c, player, Canvas.X + 4, y + 1, FACE);
        else {
            c.spot(Canvas.X, y, FACE + 5, FACE + 3, () -> page.live(live));
            LiveScreen.ring(c, page, player, Canvas.X + 6.4F, y + 2.6F, FACE - 4.8F);
        }
        float room = (Canvas.WIDTH - FACE - 6.5F) / 3, x = Canvas.X + FACE + 4.5F;
        number(c, posts.size(), "cubit.posts", x, y, room, this::posts);
        number(c, feed.followers(player).size(), "cubit.followers", x + room, y, room, () -> people("cubit.followers", () -> feed.followers(player)));
        number(c, feed.followed(player).size(), "cubit.following", x + 2 * room, y, room, () -> people("cubit.following", () -> feed.followed(player)));
        y += FACE + 4;
        String bio = feed.person(player).bio();
        for (var line : bio.isEmpty() ? List.<net.minecraft.text.OrderedText>of() : c.wrap(bio, 0.4F, Canvas.WIDTH - 9)) {
            c.text(line, Canvas.X + 4.5F, y, 0.4F, Canvas.INK);
            y += 4.1F;
        }
        if (!bio.isEmpty()) y += 2;
        y = buttons(c, y, mine, blocked, banned) + 4;
        if (banned || blocked) c.lines(Canvas.say(banned ? "cubit.banned" : "cubit.blocked"), y + 16, 0.5F, Canvas.SOFT);
        else if (posts.isEmpty()) {
            if (!page.waits(c, y + 10)) page.none(c, Canvas.Mark.IMAGE, "cubit.no_posts", y + 10);
        } else {
            y = PostGrid.draw(c, feed, posts, y, top, Canvas.BOTTOM, this::open);
        }
        older.go(this, posts, (before, done) -> feed.cubit.of(List.of(player), before, done));
        scroll.fit(y - from + Canvas.BOTTOM - CubitPage.BAR + 2, Canvas.BOTTOM - top);
        c.clip();
        String name = feed.person(player).name();
        if (root) {
            c.rect(Canvas.X, Canvas.TOP, Canvas.WIDTH, Canvas.LARGE - Canvas.TOP, Canvas.BACK);
            c.bold(c.boldFit(name, 0.66F, Canvas.WIDTH - 22), Canvas.X + 4, Canvas.TOP + 4.6F, 0.66F, Canvas.INK);
            c.titleButton(Canvas.Mark.GEAR, true, () -> page.go(new CubitOptions(page)));
        } else {
            c.title(name, phone::back);
            if (!mine) c.titleButton(Canvas.Mark.MORE, true, this::more);
        }
    }

    private void number(Canvas c, int count, String key, float x, float y, float room, Runnable action) {
        boolean lit = c.lit(c.spot(x, y + 2, room, 15, action));
        c.boldCentered(Feed.count(count), x + room / 2, y + 4.6F, 0.52F, lit ? Canvas.SOFT : Canvas.INK);
        // All three as large as the longest one can be.
        float size = Math.min(0.34F, (room - 2) / Math.max(c.width(Canvas.say("cubit.followers")), c.width(Canvas.say("cubit.following"))));
        c.centered(Canvas.say(key), x + room / 2, y + 10.4F, size, Canvas.SOFT);
    }

    private void posts() {
        List<Bit> posts = feed.by(player);
        if (!posts.isEmpty()) open(posts.getFirst());
    }

    private void open(Bit post) {
        page.go(new PostsView(page, feed.person(player).name(), () -> feed.by(player), post, (before, done) -> feed.cubit.of(List.of(player), before, done)));
    }

    private void people(String title, java.util.function.Supplier<List<UUID>> who) {
        page.go(new PeopleView(page, Canvas.say(title), who, "", null));
    }

    private float buttons(Canvas c, float y, boolean mine, boolean blocked, boolean banned) {
        float left = Canvas.X + 4, wide = Canvas.WIDTH - 8, half = (wide - 2.4F) / 2;
        if (mine) {
            if (feed.able()) c.button(Canvas.say("cubit.edit_profile"), left, y, wide, 9.4F, Canvas.FILL, () -> page.go(new BioView(page)));
            return feed.able() ? y + 9.4F : y - 3;
        }
        if (blocked) {
            c.button(Canvas.say("cubit.unblock"), left, y, wide, 9.4F, Canvas.FILL, () -> feed.block(player, false));
            return y + 9.4F;
        }
        if (banned) {
            if (!feed.cubit.decides()) return y - 3;
            c.button(Canvas.say("cubit.unban"), left, y, wide, 9.4F, Canvas.FILL, () -> feed.rule(player.toString(), Bit.KEPT));
            return y + 9.4F;
        }
        boolean on = feed.follows(player);
        if (feed.able()) c.button(Canvas.say(on ? "cubit.following" : "cubit.follow"), left, y, half, 9.4F, on ? Canvas.FILL : CubitPage.COLOR, () -> feed.follow(player, !on));
        c.button(Canvas.say("message"), feed.able() ? left + half + 2.4F : left, y, feed.able() ? half : wide, 9.4F, Canvas.FILL, () -> phone.talk(feed.person(player).name()));
        return y + 9.4F;
    }

    private void more() {
        List<Popup.Choice> all = new ArrayList<>();
        boolean blocked = feed.blocks(player), banned = feed.banned(player);
        Bit photo = feed.photo(player);
        if (photo != null) all.add(new Popup.Choice(Canvas.Mark.FLAG, "report_photo", true, () -> page.report(photo)));
        all.add(new Popup.Choice(blocked ? Canvas.Mark.EYE : Canvas.Mark.EYE_OFF, blocked ? "cubit.unblock" : "cubit.block", !blocked, () -> {
            if (blocked) feed.block(player, false);
            else page.block(player);
        }));
        if (feed.cubit.decides()) all.add(new Popup.Choice(Canvas.Mark.SHIELD, banned ? "cubit.unban" : "cubit.ban", !banned, () -> {
            if (banned) feed.rule(player.toString(), Bit.KEPT);
            else page.ban(player);
        }));
        page.popup.open(Canvas.RIGHT - 4, Canvas.LIST, false, all);
    }
}
