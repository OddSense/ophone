package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The world like a model on a table, which goes all the way up behind the clock. Dragging moves it, the wheel zooms, and a tap picks a place. Everything
 * else is on the {@link MapSheet} over it, except for the weather and the two buttons for the map itself.
 */
final class MapsPage extends Page {
    private static final int ROUTE = Canvas.BLUE;
    private static final float CLOSEST = 4, FARTHEST = 0.125F;
    /** How fast somebody walks, in blocks a minute. */
    private static final double WALKS = 4.317 * 60;

    /** The place on the map in the middle of what's free of it, or wherever the player is. See {@link Tracer}. */
    private double x, v;
    /** How far it still has to go there, so it never jumps. */
    private double slipX, slipV;
    private boolean follows = true;
    /** How many of the phone's pixels a block is wide. */
    private float zoom = 1;
    private Places.@Nullable Place picked;
    private float balloon;
    private long drawn;
    final MapSheet sheet = new MapSheet(this);
    private final MapHome home = new MapHome(this);
    private final MapGoing going = new MapGoing(this);
    private final MapSearch search = new MapSearch(this);
    private final MapPlace card = new MapPlace(this);
    private final MapModes modes = new MapModes(this);
    final AroundView around = new AroundView(this);
    private final PlaceSheet share;
    private final Popup menu = new Popup();
    private @Nullable Ask ask;

    MapsPage(Phone phone) {
        super(phone, App.MAPS);
        share = new PlaceSheet(phone);
    }

    @Override
    void closed() {
        share.close();
        menu.close();
        sheet.close(search);
        around.close();
        if (ask != null) ask.close();
    }

    /** All of the glass is a picture then, so the clock is as white as on one. */
    @Override
    boolean pale() {
        return super.pale() && around.covers() < 0.5F;
    }

    @Override
    boolean back() {
        if (ask != null && ask.typing()) ask.close();
        else if (menu.close() || share.back() || around.back()) return true;
        else if (sheet.deep()) sheet.close(sheet.panel());
        else return false;
        return true;
    }

    static @Nullable String world() {
        var world = MinecraftClient.getInstance().world;
        return world == null ? null : Atlas.name(world);
    }

    // ---------------------------------------------------------------- what's on the sheet

    /** What's on it while nothing else was opened. */
    MapPanel base() {
        return phone.places.target() == null ? home : going;
    }

    Places.@Nullable Place picked() {
        return picked;
    }

    /** Its card is gone. */
    void dropped() {
        picked = null;
    }

    /** The place whose card can be seen right now. */
    Places.@Nullable Place shown() {
        return sheet.panel() == card ? picked : null;
    }

    // ---------------------------------------------------------------- for looking around

    /** The ground in the middle of the map, or null if there's no world. */
    double @Nullable [] center() {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null) return null;
        if (follows) return new double[]{player.getX(), player.getZ()};
        int[] ground = phone.atlas.under((int) Math.floor(x), (int) Math.floor(v));
        return new double[]{ground[0] + 0.5, ground[1] + 0.5};
    }

    /** The map goes to where somebody has walked to. */
    void center(double toX, double toZ) {
        follows = false;
        slip(toX, phone.atlas.show((int) Math.floor(toX), (int) Math.floor(toZ)) + 0.5);
    }

    /** Whether the map doesn't move right now. */
    boolean rests() {
        return !(down && moved) && !follows && Math.hypot(slipX, slipV) < 0.5;
    }

    /** The name of the closest place, or null if none is that near. */
    @Nullable String named(String world, double x, double z, double most) {
        return here(world).stream().filter(one -> one.far(x, z) < most).min(Comparator.comparingDouble(one -> one.far(x, z))).map(this::title).orElse(null);
    }

    /** Nothing that was drawn before can be pressed anymore. */
    void cover() {
        taps.clear();
    }

    /** Whether there's something to press there. */
    boolean over(Vector2f at) {
        return taps.stream().anyMatch(one -> one.has(at));
    }

    /** Goes there. */
    void look(Places.Place place) {
        share.close();
        sheet.close(search);
        pick(place);
        phone.places.guides.seen(place);
        follows = false;
        String world = world();
        if (place.world().equals(world)) slip(place.x() + 0.5, phone.atlas.show(place.x(), place.z()) + 0.5);
    }

    private void pick(Places.Place place) {
        if (!place.equals(picked)) balloon = 0;
        picked = place;
        home.lower();
        card.stop = 1;
        sheet.show(card);
    }

    /** @param sign what a place is wanted for, or null to just look for one */
    void search(@Nullable MapSign sign) {
        if (sign == null) search.begin(Canvas.say("search_maps"), null);
        else switch (sign) {
            case HOME -> search.begin(Canvas.say("maps.add_home"), phone.places.guides::home);
            case WORK -> search.begin(Canvas.say("maps.add_work"), phone.places.guides::work);
            default -> search.begin(Canvas.say("maps.add_place"), this::save);
        }
        sheet.show(search);
    }

    void choose(String hint, Consumer<Places.Place> then) {
        search.begin(hint, then);
        sheet.show(search);
    }

    void dictate() {
        search(null);
        search.listen();
    }

    void list(MapList.Kind kind, Guides.@Nullable Guide guide) {
        sheet.show(new MapList(this, kind, guide));
    }

    void share(Places.Place place) {
        share.open(Pin.of(place, phone.atlas));
    }

    void go(Places.Place place) {
        phone.places.guides.seen(place);
        phone.places.go(place);
        sheet.clear();
        home.lower();
        follow();
    }

    // ---------------------------------------------------------------- what can be done with a place

    /** The next thing is to give it a name. */
    void save(Places.Place place) {
        boolean named = !place.name().equals(Canvas.say("dropped_pin")) && !place.name().equals(Canvas.say("maps.here"));
        ask = Ask.name(Canvas.say("maps.save_place"), named ? place.name() : Canvas.say("place", phone.places.all().size() + 1), Canvas.say("save"), name -> {
            Places.Place saved = place.named(name);
            phone.places.add(saved);
            phone.places.guides.renamed(place, name);
            if (picked != null && Guides.same(picked, place)) picked = saved;
        });
    }

    void rename(Places.Place place) {
        Places.Place saved = MapSign.saved(phone, place);
        if (saved == null) return;
        ask = Ask.name(Canvas.say("rename"), saved.name(), Canvas.say("save"), name -> {
            phone.places.rename(saved, name);
            if (picked != null && Guides.same(picked, saved)) picked = saved.named(name);
        });
    }

    private void delete(Places.Place place) {
        Places.Place saved = MapSign.saved(phone, place);
        if (saved == null) return;
        phone.places.remove(saved);
        if (picked != null && Guides.same(picked, saved)) sheet.close(card);
    }

    void favorite(Places.Place place) {
        toggle(phone.places.guides.favorites(), place);
    }

    void toggle(Guides.Guide guide, Places.Place place) {
        if (guide.has(place)) phone.places.guides.remove(guide, place);
        else phone.places.guides.add(guide, place);
    }

    void create() {
        ask = Ask.name(Canvas.say("maps.new_guide"), "", Canvas.say("maps.create"), phone.places.guides::create);
    }

    void clear() {
        ask = Ask.sure(Canvas.say("maps.clear") + "?", "", Canvas.say("clear"), phone.places.guides::clear);
    }

    /**
     * The menu behind the three dots.
     *
     * @param in    the list it's in, or null on its own card
     * @param guide the one that's open
     */
    void options(Places.Place place, MapList.@Nullable Kind in, Guides.@Nullable Guide guide, float x, float y) {
        Guides guides = phone.places.guides;
        boolean saved = MapSign.saved(phone, place) != null, favorite = guides.favorites().has(place);
        Places.Place bed = guides.home(), work = guides.work();
        List<Popup.Choice> all = new ArrayList<>();
        if (in != null) {
            all.add(new Popup.Choice(Canvas.Mark.WALK, "directions", () -> go(place)));
            all.add(new Popup.Choice(Canvas.Mark.SHARE, "share", () -> share(place)));
            all.add(new Popup.Choice(favorite ? Canvas.Mark.STAR : Canvas.Mark.STAR_OUT, favorite ? "remove_favorite" : "add_favorite", () -> favorite(place)));
        } else all.add(new Popup.Choice(Canvas.Mark.ALBUMS, "maps.add_to_guide", () -> list(MapList.Kind.CHOOSE, null)));
        boolean isWork = MapHome.at(work, place);
        if (guides.choseHome() && MapHome.at(bed, place)) all.add(new Popup.Choice(Canvas.Mark.HOUSE, "maps.remove_home", () -> guides.home(null)));
        else if (!MapHome.at(bed, place)) all.add(new Popup.Choice(Canvas.Mark.HOUSE, "maps.set_home", () -> guides.home(place)));
        all.add(new Popup.Choice(Canvas.Mark.BRIEFCASE, isWork ? "maps.remove_work" : "maps.set_work", () -> guides.work(isWork ? null : place)));
        if (in == MapList.Kind.RECENTS) all.add(new Popup.Choice(Canvas.Mark.MINUS, "maps.remove_recent", true, () -> guides.forget(place)));
        if (in == MapList.Kind.GUIDE && guide != null) all.add(new Popup.Choice(Canvas.Mark.MINUS, "maps.remove_guide", true, () -> guides.remove(guide, place)));
        if (saved && (in == null || in == MapList.Kind.PLACES)) {
            if (in != null) all.add(new Popup.Choice(Canvas.Mark.PENCIL, "rename", () -> rename(place)));
            all.add(new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> delete(place)));
        }
        menu(x, y, all);
    }

    void options(Guides.Guide guide, float x, float y) {
        Guides guides = phone.places.guides;
        menu(x, y, List.of(
            new Popup.Choice(Canvas.Mark.PENCIL, "rename", () -> ask = Ask.name(Canvas.say("rename"), guide.name, Canvas.say("save"), name -> guides.rename(guide, name))),
            new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> ask = Ask.sure(Canvas.say("maps.delete_guide"), guide.name, Canvas.say("delete"), () -> {
                guides.delete(guide);
                if (sheet.panel() instanceof MapList list && list.guide == guide) sheet.close(list);
            }))));
    }

    /** Downwards from the button if there's room for it. */
    private void menu(float x, float y, List<Popup.Choice> all) {
        menu.open(x, y, y + Popup.high(all.size()) > Canvas.END, all);
    }

    // ---------------------------------------------------------------- what's said about a place

    /** What it's called now, as it could have got a name since. */
    String title(Places.Place place) {
        Places.Place saved = MapSign.saved(phone, place);
        return saved == null ? place.name() : saved.name();
    }

    String far(Places.Place place) {
        var player = MinecraftClient.getInstance().player;
        if (player == null) return "";
        if (!place.world().equals(world())) return FindMyPage.dimension(place.world());
        double far = place.far(player.getX(), player.getZ());
        return far < 10_000 ? Toward.blocks(far) : Canvas.say("blocks", String.format(java.util.Locale.ROOT, far < 999_500 ? "%.0fk" : "%.1fm", far < 999_500 ? far / 1000 : far / 1e6));
    }

    /** Where it is and how far away, for a second line. */
    String about(Places.Place place) {
        return place.x() + ", " + place.z() + "  " + far(place);
    }

    /** How long it takes to walk there, or nothing if nobody can. */
    String time(Places.Place place) {
        var player = MinecraftClient.getInstance().player;
        if (player == null || !place.world().equals(world())) return "";
        int minutes = (int) Math.max(1, Math.ceil(place.far(player.getX(), player.getZ()) / WALKS - 0.2));
        return minutes < 60 ? Canvas.say("just_minutes", minutes) : minutes < 600 ? Canvas.say("hours_minutes", minutes / 60, minutes % 60) : Canvas.say("hours", String.format(java.util.Locale.ROOT, "%,d", minutes / 60));
    }

    String count(int places) {
        return places == 1 ? Canvas.say("maps.one_place") : Canvas.say("maps.count", places);
    }

    /** The ones in this world, the closest first. */
    List<Places.Place> closest(List<Places.Place> places) {
        var player = MinecraftClient.getInstance().player;
        String world = world();
        if (player == null) return List.of();
        return places.stream().filter(place -> place.world().equals(world)).sorted(Comparator.comparingDouble(place -> place.far(player.getX(), player.getZ()))).toList();
    }

    /** What's on the map right now, each only once. The ones that come first have their names on top. */
    private List<Places.Place> here() {
        return here(world());
    }

    private List<Places.Place> here(@Nullable String world) {
        Guides guides = phone.places.guides;
        List<Places.Place> all = new ArrayList<>(), some = new ArrayList<>();
        some.add(guides.home());
        some.add(guides.work());
        some.add(Places.death());
        some.addAll(phone.places.all());
        for (Guides.Guide guide : guides.all()) some.addAll(guide.places);
        for (Places.Place one : some) if (one != null && one.world().equals(world) && all.stream().noneMatch(there -> Guides.same(there, one))) all.add(one);
        return all;
    }

    // ---------------------------------------------------------------- the finger

    /** Everything that can be pressed on the map and its sheet. They take the finger themselves, as most of it also moves something. */
    private final List<Canvas.Spot> taps = new ArrayList<>();
    private Canvas.@Nullable Spot pressed;
    private boolean down, sheeted, moved, looks;
    private final Vector2f start = new Vector2f(), last = new Vector2f(), speed = new Vector2f();
    private long before, stirred;

    /** @return whether the mouse is on it */
    boolean tap(Canvas c, Canvas.Spot spot) {
        if (!Canvas.bare && !phone.again && spot.width() > 0 && spot.height() > 0) taps.add(spot);
        return c.mouse != null && spot.has(c.mouse) && !(down && moved) && !covered();
    }

    /** Something's in front of all of it. */
    private boolean covered() {
        return share.isOpen() || menu.isOpen() || ask != null;
    }

    @Override
    boolean touches(Vector2f at) {
        return !covered() && at.y >= Canvas.Y && at.y < Canvas.BOTTOM;
    }

    @Override
    void down(Vector2f at) {
        down = true;
        moved = false;
        start.set(at);
        last.set(at);
        speed.set(0, 0);
        before = stirred = Util.getMeasuringTimeMs();
        pressed = null;
        for (Canvas.Spot one : taps) if (one.has(at)) pressed = one;
        looks = around.down(at);
        sheeted = !looks && sheet.has(at);
        if (sheeted) sheet.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (!down) return;
        long now = Util.getMeasuringTimeMs();
        if (now > before) {
            speed.lerp(new Vector2f(at).sub(last).div(now - before), 0.5F);
            before = now;
        }
        if (at.distance(last) > 0.3F) stirred = now;
        if (at.distance(start) > 2.5F) moved = true;
        if (sheeted) sheet.drag(at);
        else if (looks) {
            if (moved) around.drag(at.x - last.x, at.y - last.y);
        } else if (moved) {
            follows = false;
            slipX = slipV = 0;
            x -= (at.x - last.x) / zoom;
            v -= (at.y - last.y) / zoom / LOW;
        }
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (!down) return;
        down = false;
        // Without having moved for a moment it isn't a flick anymore.
        if (Util.getMeasuringTimeMs() - stirred > 90) speed.set(0, 0);
        if (sheeted) sheet.up(speed);
        boolean press = !moved && pressed != null;
        if (looks) around.up(at, moved ? speed : press ? new Vector2f() : null);
        if (press) {
            if (pressed.has(at)) pressed.action().run();
        } else if (!moved && !sheeted && !looks) ground(at);
    }

    @Override
    void lost() {
        if (!down) return;
        down = false;
        if (sheeted) sheet.up(new Vector2f());
        if (looks) around.up(last, new Vector2f());
    }

    /** A tap on the map itself. */
    private void ground(Vector2f at) {
        Places.Place near = null;
        float least = 4.5F;
        for (Places.Place place : here()) {
            float far = (float) Math.hypot(showX(place.x() + 0.5) - at.x, showY(place) - at.y);
            if (far < least) {
                least = far;
                near = place;
            }
        }
        for (Label one : labels) if (near == null && one.has(at)) near = one.place;
        String world = world();
        if (near != null) look(near);
        else if (sheet.deep()) sheet.clear();
        else if (world != null) {
            int[] ground = phone.atlas.under((int) Math.floor(x + (at.x - across()) / zoom), (int) Math.floor(v + (at.y - middle()) / zoom / LOW));
            pick(new Places.Place(Canvas.say("dropped_pin"), world, ground[0], ground[1]));
        }
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (covered()) return;
        if (around.has(at)) {
            around.wheel(down);
            return;
        }
        if (sheet.has(at)) {
            sheet.wheel(at, (float) down);
            return;
        }
        float to = Within.of(zoom * (float) Math.pow(1.25, -down), FARTHEST, CLOSEST);
        if (!follows) {
            // What's under the mouse stays there.
            x += (at.x - across()) * (1 / zoom - 1 / to);
            v += (at.y - middle()) * (1 / zoom - 1 / to) / LOW;
        }
        zoom = to;
    }

    @Override
    void across(Vector2f at, double right) {
        if (!covered() && !around.large() && sheet.has(at)) sheet.across(at, (float) right);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        return share.isOpen() ? share.sheet(down) : null;
    }

    private boolean searches() {
        return sheet.panel() == search;
    }

    @Override
    boolean typing() {
        return ask != null ? ask.typing() : searches() && search.field.focused;
    }

    @Override
    void type(String text) {
        if (ask != null) ask.type(text);
        else if (searches()) search.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (ask != null) ask.key(input);
        else if (searches()) search.key(input);
        else return false;
        return true;
    }

    // ---------------------------------------------------------------- where things are

    /** The middle of the part of the map that's free, which goes up and down with the sheet. */
    private float middle() {
        return (Canvas.TOP + Canvas.BOTTOM - sheet.takes()) / 2;
    }

    private float across() {
        return (MapSheet.right() + Canvas.RIGHT) / 2;
    }

    private float showX(double block) {
        return (float) ((block - x) * zoom) + across();
    }

    private float showY(double down) {
        return (float) ((down - v) * zoom * LOW) + middle();
    }

    /** Where places are on the map, which takes some looking, so not in every frame. */
    private final Map<Places.Place, Integer> downs = new HashMap<>();
    private long found;

    private float showY(Places.Place place) {
        long now = Util.getMeasuringTimeMs();
        if (now - found > 1000) {
            found = now;
            downs.clear();
        }
        return showY(downs.computeIfAbsent(place, one -> phone.atlas.show(one.x(), one.z())) + 0.5);
    }

    private void follow() {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        follows = true;
        if (player != null) slip(player.getX(), down(player));
    }

    /** Moves the map there. What's too far away to be seen on the way is there at once. */
    private void slip(double toX, double toV) {
        slipX = x - toX;
        slipV = v - toV;
        if (Math.hypot(slipX, slipV) * zoom > 300) slipX = slipV = 0;
        x = toX + slipX;
        v = toV + slipV;
    }

    /** How far down the map the player is. They're always on the ground there, so neither jumping, flying nor digging moves them away from their place. */
    static double down(ClientPlayerEntity player) {
        wants = ground(player);
        long now = Util.getMeasuringTimeMs();
        if (player != feet || Math.abs(wants - stood) > 24) stood = wants;
        else stood += (wants - stood) * (1 - Math.exp(-(now - looked) / 90.0));
        feet = player;
        looked = now;
        return player.getZ() - stood;
    }

    /** Someone this far below the top of the world is in a cave, and not just in a house. */
    private static final int DEEP = 16;

    /** The top of what's below somebody, however far that is. The map has no caves, so whoever's in one is on the ground above it. */
    private static double ground(ClientPlayerEntity player) {
        World world = player.getEntityWorld();
        int x = player.getBlockX(), z = player.getBlockZ();
        double y = player.getY();
        if (world.getChunkManager().getWorldChunk(x >> 4, z >> 4) == null) return player == feet ? wants : y;
        if (player.isTouchingWater()) {
            int up = player.getBlockY();
            while (up < world.getTopYInclusive() && !world.getFluidState(new BlockPos(x, up, z)).isEmpty()) up++;
            y = Math.max(y, up);
        } else if (!player.isOnGround()) y = top(world, x, y, z, player == feet ? wants : y);
        if (world.getDimension().hasCeiling()) return y;
        int sky = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
        return sky - y > DEEP ? top(world, x, sky, z, sky) : y;
    }

    /** @param none what it is over nothing at all */
    private static double top(World world, int x, double y, int z, double none) {
        BlockPos.Mutable at = new BlockPos.Mutable();
        for (int below = Math.min((int) Math.floor(y), world.getTopYInclusive()); below >= world.getBottomY(); below--) {
            BlockState state = world.getBlockState(at.set(x, below, z));
            if (state.isAir()) continue;
            double top = below + (state.getFluidState().isEmpty() ? Math.min(1, state.getCollisionShape(world, at).getMax(Direction.Axis.Y)) : 1);
            if (top > below && top <= y + 0.01) return top;
        }
        return none;
    }

    private static @Nullable ClientPlayerEntity feet;
    private static double stood, wants;
    private static long looked;

    /** How dark it is outside, from 0 to 1. */
    static float darkness() {
        // At night the lamps are what's left to see.
        ClientWorld world = MinecraftClient.getInstance().world;
        boolean sky = world != null && world.getDimension().hasSkyLight() && !world.getDimension().hasCeiling();
        return sky ? 1 - Math.clamp((float) (Weather.height(world.getTimeOfDay()) + 0.12) / 0.4F, 0, 1) : 0;
    }

    float dark() {
        Float always = phone.look().mapLight.dark;
        return always == null ? darkness() : always;
    }

    // ---------------------------------------------------------------- how it looks

    @Override
    boolean back(Canvas c) {
        // Its middle is where the page has it.
        ground(c, across() + (phone.pane(this).width() - Canvas.WIDTH) / 2F);
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Pose.STATUS + 24, 0, shade(0.5F), shade(0.35F), shade(0));
        return true;
    }

    private void ground(Canvas c, float across) {
        map(c, phone.atlas, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, x + (Canvas.MIDDLE - across) / zoom, v + (Canvas.Y + Canvas.HEIGHT / 2F - middle()) / zoom / LOW, zoom, dark());
    }

    /** What makes the top of the map dark enough for a white clock, or light enough for a black one. */
    private static int shade(float strong) {
        return Math.round(255 * strong) << 24 | (Canvas.isDark() ? 0x0E1620 : 0xFFFFFF);
    }

    @Override
    void draw(Canvas c) {
        if (!Canvas.bare && !phone.again) taps.clear();
        long now = System.nanoTime();
        float seconds = Math.min((now - drawn) / 1e9F, 0.1F);
        drawn = now;
        sheet.go(seconds);
        if (!Canvas.bare) around.go(seconds);
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        float stays = (float) Math.exp(-9 * seconds);
        if (player != null && follows) {
            x = player.getX() + (slipX *= stays);
            v = down(player) + (slipV *= stays);
        } else {
            x -= slipX * (1 - stays);
            v -= slipV * (1 - stays);
            slipX *= stays;
            slipV *= stays;
        }
        // Glass needs all of it behind itself, also where the map is already there.
        if (!backed || Canvas.bare) ground(c, across());

        Places.Place target = phone.places.target();
        String world = world();
        if (target != null && player != null && target.world().equals(world)) route(c, showX(player.getX()), showY(down(player)), showX(target.x() + 0.5), showY(target));
        names(c, target);
        if (player != null) player(c, showX(player.getX()), showY(down(player)), player.getYaw());
        balloon = Phone.toward(balloon, 1, seconds * 16);
        if (picked != null && picked.world().equals(world)) chosen(c, picked);
        around.marker(c, across(), middle());

        // The clock can be read on everything then, also on snow.
        if (!backed) {
            c.haze(Pose.STATUS - 0.5F);
            c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Pose.STATUS + 1, 0, shade(0.5F), shade(0.34F), shade(0));
        }
        weather(c);
        buttons(c);
        around.map(c, seconds, dark());
        if (sheet.solid > 0 && !MapSheet.beside()) c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * sheet.solid) << 24 | (Canvas.isDark() ? 0 : 0x8A8A8E));
        sheet.draw(c);
        around.whole(c, seconds, dark());
        over(c, seconds);
    }

    /** What has to be answered or closed first. */
    private void over(Canvas c, float seconds) {
        share.draw(c, seconds);
        menu.draw(c, seconds, true);
        if (ask != null) ask.draw(c, seconds);
        if (ask != null && ask.gone()) ask = null;
    }

    private record Label(Places.Place place, float x, float y, float wide, float high) {
        boolean has(Vector2f at) {
            return at.x >= x && at.x < x + wide && at.y >= y && at.y < y + high;
        }

        boolean over(Label other) {
            return x < other.x + other.wide && other.x < x + wide && y < other.y + other.high && other.y < y + high;
        }
    }

    private final List<Label> labels = new ArrayList<>();

    /** All places with their names, as far as there's room for those. */
    private void names(Canvas c, Places.@Nullable Place target) {
        labels.clear();
        boolean names = phone.look().mapNames;
        List<Places.Place> all = here();
        if (target != null && target.world().equals(world()) && all.stream().noneMatch(one -> Guides.same(one, target))) all.addFirst(target);
        float radius = 1.6F, size = 0.215F;
        for (Places.Place place : all) {
            if (picked != null && Guides.same(place, picked)) continue;
            float px = showX(place.x() + 0.5), py = showY(place);
            if (px < Canvas.X - 40 || px > Canvas.RIGHT + 4 || py < Canvas.Y - 4 || py > Canvas.BOTTOM + 4) continue;
            MapSign sign = MapSign.of(phone, place);
            List<String> lines = lines(c, title(place), size);
            float wide = 0, step = 1.86F, high = lines.size() * step;
            for (String line : lines) wide = Math.max(wide, c.boldWidth(line) * size);
            Label label = new Label(place, px - radius, py - Math.max(radius, high / 2), 2 * radius + 0.5F + wide, Math.max(2 * radius, high));
            if (names && labels.stream().noneMatch(label::over)) {
                for (int i = 0; i < lines.size(); i++) sign.name(c, lines.get(i), px + radius + 0.5F, py - high / 2 + i * step + (step - 7 * size) / 2, size);
                labels.add(label);
            }
            sign.dot(c, px, py, radius);
        }
    }

    /** On one line, or on two if it's long. */
    private static List<String> lines(Canvas c, String name, float size) {
        float most = 17;
        if (c.boldWidth(name) * size <= most || !name.contains(" ")) return List.of(c.boldFit(name, size, most * 1.5F));
        int cut = -1;
        for (int i = name.indexOf(' '); i > 0; i = name.indexOf(' ', i + 1)) if (cut < 0 || Math.abs(i - name.length() / 2) < Math.abs(cut - name.length() / 2)) cut = i;
        return List.of(c.boldFit(name.substring(0, cut), size, most * 1.3F), c.boldFit(name.substring(cut + 1), size, most * 1.3F));
    }

    private void chosen(Canvas c, Places.Place place) {
        float px = showX(place.x() + 0.5), py = showY(place), size = 0.235F;
        MapSign sign = MapSign.of(phone, place);
        sign.balloon(c, px, py, balloon);
        String name = c.boldFit(title(place), size, 34);
        if (phone.look().mapNames) sign.name(c, name, px - c.boldWidth(name) * size / 2, py + 1.6F, size);
    }

    /** What it's like outside, and how light it is where the player stands, which is what decides whether monsters can appear there. */
    private void weather(Canvas c) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null) return;
        Weather now = phone.weather.now();
        World world = player.getEntityWorld();
        BlockPos at = player.getBlockPos();
        int lamps = world.getLightLevel(LightType.BLOCK, at), light = Math.max(lamps, world.getDimension().hasSkyLight() ? world.getLightLevel(LightType.SKY, at) - world.getAmbientDarkness() : 0);
        var rules = world.getDimension();
        boolean safe = light > rules.monsterSpawnLightTest().getMax() || lamps > rules.monsterSpawnBlockLightLimit() && rules.monsterSpawnBlockLightLimit() < 15;
        String warm = phone.degrees(now.warm), under = Canvas.say("maps.light", Math.max(0, light));
        float size = 0.34F, small = 0.205F, wide = Math.max(Math.max(10.8F, c.width(under) * small + 4), c.width(warm) * size + 6), high = 8, left = MapSheet.right() + 3.9F, top = Canvas.Y + 11.1F;
        boolean lit = tap(c, new Canvas.Spot(left, top, wide, high, () -> phone.open(App.WEATHER)));
        c.glass(left, top, wide, high, 2.2F, glass(lit));
        c.sky(now.sky, left + 0.75F, top + 0.7F, 4.3F, Canvas.isDark() ? Canvas.WHITE : 0xFF5A6470);
        c.firm(warm, left + 4.9F, top + 2.95F - 3.5F * size, size, Canvas.INK);
        c.firm(under, left + 1.25F, top + 6.05F - 3.5F * small, small, Canvas.INK);
        c.disc(left + wide - 1.9F, top + 6.05F, 0.62F, safe ? 0xFF5FE07F : 0xFFFF6B5E);
    }

    static int glass(boolean lit) {
        return Canvas.isDark() ? lit ? 0xA84E6078 : 0x963A4C62 : lit ? 0xB8FFFFFF : 0x8CF6FAFD;
    }

    /** How the map looks, and the way back to the player. They go along with the sheet, and stay behind it once it's higher than half of the glass. */
    private void buttons(Canvas c) {
        float wide = 8.7F, high = 17.1F, left = Canvas.RIGHT - 3.9F - wide, top = MapSheet.beside() ? Canvas.TOP + 1 : Canvas.BOTTOM - sheet.takes() - 3 - high;
        if (sheet.solid > 0.9F && !MapSheet.beside()) return;
        boolean first = tap(c, new Canvas.Spot(left - 1, top - 1, wide + 2, high / 2 + 1, () -> {
            if (sheet.panel() == modes) sheet.close(modes);
            else {
                home.lower();
                sheet.show(modes);
            }
        })), second = tap(c, new Canvas.Spot(left - 1, top + high / 2, wide + 2, high / 2 + 1, this::follow));
        c.glass(left, top, wide, high, wide / 2, glass(false));
        float middle = left + wide / 2;
        if (first || second) c.disc(middle, top + (first ? 4.35F : 12.75F), 3.7F, 0x24FFFFFF);
        c.mark(phone.look().mapLight.mark, middle - 2.15F, top + 4.35F - 2.15F, 4.3F, Canvas.INK);
        arrow(c, middle - 0.1F, top + 12.9F, Canvas.isDark() ? Canvas.WHITE : 0xFF0A7AFF);
    }

    /** Only its outline, unless the map goes along with the player. */
    private void arrow(Canvas c, float x, float y, int color) {
        float[] at = {x + 1.72F, y - 1.72F, x + 0.2F, y + 1.95F, x - 0.1F, y + 0.1F, x - 1.95F, y - 0.2F};
        if (follows) c.mesh(at, new int[]{0, 1, 2, 0, 2, 3}, color);
        c.path(at, 0.42F, true, color);
    }

    /** It's looked at a little more from above than the map is made, which makes room for the walls without making everything flat. */
    static final float LOW = 0.76F;

    /** Draws a part of the world, also for the little one on the home screen. */
    static void map(Canvas c, Atlas atlas, float left, float top, float width, float height, float round, double x, double v, float zoom) {
        map(c, atlas, left, top, width, height, round, x, v, zoom, darkness());
    }

    /** @param night how dark it is, from 0 to 1 */
    static void map(Canvas c, Atlas atlas, float left, float top, float width, float height, float round, double x, double v, float zoom, float night) {
        float down = zoom * LOW;
        double fromX = x - width / 2 / zoom, fromV = v - height / 2 / down, toX = x + width / 2 / zoom, toV = v + height / 2 / down;
        int dark = Canvas.mix(Canvas.WHITE, 0xFF46558A, night) & 0xFFFFFF;
        paper(c, left, top, width, height, round, fromX, fromV, zoom);
        for (Tiles.Part part : atlas.tiles.parts(fromX, fromV, toX, toV, zoom * c.paint.scale())) {
            double startX = Math.max(fromX, part.x()), startV = Math.max(fromV, part.v()), endX = Math.min(toX, part.x() + part.size()), endV = Math.min(toV, part.v() + part.size());
            if (endX <= startX || endV <= startV) continue;
            double by = part.uSize() / part.size();
            float u1 = (float) (part.u() + (startX - part.x()) * by), v1 = (float) (part.uv() + (startV - part.v()) * by), u2 = (float) (part.u() + (endX - part.x()) * by), v2 = (float) (part.uv() + (endV - part.v()) * by);
            float x1 = left + (float) ((startX - fromX) * zoom), y1 = top + (float) ((startV - fromV) * down), x2 = left + (float) ((endX - fromX) * zoom), y2 = top + (float) ((endV - fromV) * down);
            c.crisp(part.day(), Math.round(255 * part.in()) << 24 | dark, left, top, width, height, round, x1, y1, x2, y2, u1, v1, u2, v2);
            if (night > 0 && part.glow() != null) c.crisp(part.glow(), Math.round(255 * night * part.in()) << 24 | 0xFFFFFF, left, top, width, height, round, x1, y1, x2, y2, u1, v1, u2, v2);
        }
    }

    /** What's below the map: white with a grid, for where nobody has been yet. It moves along with the map. */
    static void paper(Canvas c, float left, float top, float width, float height, float round, double fromX, double fromV, float zoom) {
        c.box(left, top, width, height, round, 0xFFFBFBFA);
        // Always about the same size on the screen.
        double step = 1;
        while (step * zoom < 6.5) step *= 2;
        double steps = step / LOW;
        for (double x = Math.ceil(fromX / step) * step; (x - fromX) * zoom < width; x += step) {
            float at = left + (float) ((x - fromX) * zoom);
            c.part(left, top, width, height, round, at - 0.13F, top, at + 0.13F, top + height, 0xFFDEDEDC);
        }
        for (double v = Math.ceil(fromV / steps) * steps; (v - fromV) * zoom * LOW < height; v += steps) {
            float at = top + (float) ((v - fromV) * zoom * LOW);
            c.part(left, top, width, height, round, left, at - 0.13F, left + width, at + 0.13F, 0xFFDEDEDC);
        }
    }

    /** A blue dot in a ring, with a beam toward where the player looks. */
    static void player(Canvas c, float x, float y, float yaw) {
        c.turned(Art.BEAM, x, y, 7.8F, (yaw + 180) / 360);
        for (float soft = 0.75F; soft > 0.1F; soft -= 0.25F) c.disc(x, y + 0.1F, 2 + soft, 0x12000000);
        c.disc(x, y, 2, Canvas.isDark() ? 0xFFC8C8CD : Canvas.WHITE);
        c.disc(x, y, 1.45F, Canvas.isDark() ? 0xFF3F8FF7 : 0xFF0A7BFF);
    }

    /** @param y where its point is */
    static void pin(Canvas c, float x, float y, float size, int color) {
        c.mark(Canvas.Mark.PIN, x - 4.4F * size, y - 8.3F * size, 8.8F * size, Canvas.WHITE);
        c.mark(Canvas.Mark.PIN, x - 4 * size, y - 8 * size, 8 * size, color);
    }

    private static void route(Canvas c, float x1, float y1, float x2, float y2) {
        float far = (float) Math.hypot(x2 - x1, y2 - y1);
        // Only the dots that can be on the screen.
        int most = Math.min(400, (int) (far / 3));
        for (int i = 2; i < most; i++) c.disc(x1 + (x2 - x1) * i * 3 / far, y1 + (y2 - y1) * i * 3 / far, 0.85F, ROUTE);
    }
}
