package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.sound.SoundEvents;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Photos and videos to players who are near. The other phone is asked first, and nothing goes there before somebody has said yes.
 * <p>
 * A server that has oPhone too passes everything on. On any other one the question goes as a private message that both phones keep out of the chat, and
 * the photos go the way they do in messages: closed, so nobody else can look at them, and only when messages may go anywhere.
 */
final class AirDrop {
    /** How far away somebody can be, in blocks. Whoever was that near may take a few steps until the question is there. */
    static final int REACH = 20, STEPS = 12;
    static final int PATIENCE = 60_000;
    private static final int STUCK = 600_000, HERE = 7000, LOOK = 2500, MOST = 99, QUESTIONS = 4;
    private static final Pattern SIGNAL = Pattern.compile("^\\[oPhone] AirDrop (?:(\\d{1,2}) (photos?|videos?|items) \\(([0-9a-f]{32})\\)|(accepted|declined|canceled) \\(([0-9a-f]{32})\\)|(search|here))$");

    /** The way to other phones. */
    interface Air {
        /** Everybody with a phone who's no farther away than that, the nearest first. */
        List<String> near(double reach);

        /** Whether the server passes on what phones have for each other. */
        boolean straight(String player);

        void tell(String player, String text, byte[] look);

        /** The number of their account, or null if there's none that could be reached. */
        @Nullable UUID account(String player);
    }

    enum State {
        WAITING, GOING, SENT, DECLINED, FAILED;

        boolean over() {
            return ordinal() >= SENT.ordinal();
        }
    }

    enum Kind {
        PHOTO, VIDEO, ITEM;

        static Kind of(Collection<Path> all) {
            boolean videos = all.stream().anyMatch(VideoLink::is), photos = all.stream().anyMatch(one -> !VideoLink.is(one));
            return videos && photos ? ITEM : videos ? VIDEO : PHOTO;
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What somebody gets from here. */
    static final class Gift {
        final String to, id;
        final List<Path> what;
        State state = State.WAITING;
        long since = System.currentTimeMillis();
        /** How many of them are there, and the one that's on its way. */
        int done;
        @Nullable String on;
        private Media.@Nullable Shot shot;

        Gift(String to, List<Path> what) {
            this.to = to;
            this.what = what;
            // Its last two places count the photos in it.
            id = Letter.newId().substring(0, 30) + "00";
        }

        private void now(State state) {
            this.state = state;
            since = System.currentTimeMillis();
        }
    }

    /** What somebody wants to give this player. */
    static final class Offer {
        final String from, id;
        final int count;
        final Kind kind;
        /** What the first one looks like, very small. */
        final Media.Shot look = new Media.Shot();
        long since = System.currentTimeMillis();
        boolean taken;
        int got;
        @Nullable String on;

        private Offer(String from, String id, int count, Kind kind) {
            this.from = from;
            this.id = id;
            this.count = count;
            this.kind = kind;
        }

        private boolean has(String file) {
            return file.startsWith(id.substring(0, 30));
        }
    }

    private final Phone phone;
    private final Air air;
    private final Map<String, Gift> gifts = new LinkedHashMap<>();
    private final List<Offer> offers = new ArrayList<>();
    /** Who has answered that they're there, and when. */
    private final Map<String, Long> here = new HashMap<>();
    private long looked;

    AirDrop(Phone phone) {
        this.phone = phone;
        air = new Game(phone);
    }

    AirDrop(Phone phone, Air air) {
        this.phone = phone;
        this.air = air;
    }

    /** Whether others can find this phone. */
    boolean on() {
        return phone.look().airdrop && phone.online() && !phone.battery.dead();
    }

    // ---------------------------------------------------------------- giving something

    /** Asks every phone around whether it's there, as long as somebody looks. */
    void look() {
        long now = System.currentTimeMillis();
        if (now - looked < LOOK) return;
        looked = now;
        for (String player : air.near(REACH)) if (air.straight(player)) air.tell(player, "[oPhone] AirDrop search", new byte[0]);
    }

    /** Everybody who could get something now, the nearest first. */
    List<String> people() {
        long now = System.currentTimeMillis();
        List<String> all = new ArrayList<>();
        for (String player : air.near(REACH)) {
            if (phone.chats.contacts.blocks(player)) continue;
            if (air.straight(player) ? now - here.getOrDefault(player, 0L) < HERE : air.account(player) != null) all.add(player);
        }
        // Nobody disappears while something's on its way to them.
        for (Gift gift : gifts.values()) if (!gift.state.over() && !all.contains(gift.to)) all.add(gift.to);
        return all;
    }

    /** Whether it has to go over the internet, which nobody has allowed yet. */
    boolean needsConsent(String player) {
        return !air.straight(player) && !phone.look().anywhere;
    }

    @Nullable Gift gift(String player) {
        return gifts.get(player);
    }

    /** How much of it is there, from 0 to 1. */
    float part(Gift gift) {
        if (gift.state == State.SENT) return 1;
        float now = gift.on == null ? 0 : Math.max(0, air.straight(gift.to) ? phone.chats.handoff.part(gift.on) : phone.chats.far.part(gift.on));
        return Math.min(1, (gift.done + now) / gift.what.size());
    }

    /** What has been given is forgotten when somebody chooses something else. */
    void fresh() {
        gifts.values().removeIf(gift -> gift.state.over());
        here.clear();
        looked = 0;
    }

    /** Asks somebody whether they want it. Once more while they're still thinking takes it back. */
    void give(String player, List<Path> photos) {
        Gift before = gifts.get(player);
        if (before != null && !before.state.over()) {
            if (before.state == State.WAITING) {
                gifts.remove(player);
                tell(player, "canceled", before.id);
            }
            return;
        }
        if (photos.isEmpty() || photos.size() > MOST) return;
        Gift gift = new Gift(player, List.copyOf(photos));
        gifts.put(player, gift);
        phone.chats.media.look(photos.getFirst(), look -> {
            if (gifts.get(player) != gift) return;
            air.tell(player, "[oPhone] AirDrop " + photos.size() + " " + Kind.of(photos).id() + (photos.size() == 1 && Kind.of(photos) != Kind.ITEM ? "" : "s") + " (" + gift.id + ")", look);
        });
    }

    private void tell(String player, String what, String id) {
        air.tell(player, "[oPhone] AirDrop " + what + " (" + id + ")", new byte[0]);
    }

    private void next(Gift gift) {
        gift.on = null;
        gift.shot = null;
        if (gift.done == gift.what.size()) {
            gift.now(State.SENT);
            Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.8F, 0.5F);
            return;
        }
        gift.since = System.currentTimeMillis();
        phone.chats.media.prepare(gift.what.get(gift.done), ready -> {
            if (gifts.get(gift.to) != gift || gift.state != State.GOING) {
                if (ready != null) phone.chats.media.delete(ready.shot());
                return;
            }
            if (ready == null) {
                fail(gift);
                return;
            }
            gift.shot = ready.shot();
            send(gift, gift.id.substring(0, 30) + String.format("%02x", gift.done + 1), ready);
        });
    }

    private void send(Gift gift, String id, Media.Ready ready) {
        Media.Shot shot = ready.shot();
        gift.on = id;
        if (air.straight(gift.to)) {
            phone.chats.media.bytes(ready.send(), what -> {
                if (what == null) over(id, false);
                else phone.chats.handoff.send(gift.to, id, what, shot, ready.look());
            });
            return;
        }
        UUID to = air.account(gift.to);
        if (to == null) over(id, false);
        else gift.on = phone.chats.far.parcel(to, ready.send(), shot.video ? Letter.Parcel.Sort.VIDEO : Letter.Parcel.Sort.PHOTO, shot.wide, shot.high, shot.seconds, ready.look(), gift.id).id();
    }

    private void fail(Gift gift) {
        gift.now(State.FAILED);
        gift.on = null;
        tell(gift.to, "canceled", gift.id);
    }

    /** One of them is there, or never will be. @return whether it was one of these */
    boolean over(String id, boolean fine) {
        for (Gift gift : gifts.values()) {
            if (!id.equals(gift.on)) continue;
            if (gift.shot != null) phone.chats.media.delete(gift.shot);
            if (fine) {
                gift.done++;
                next(gift);
            } else fail(gift);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- getting something

    /** What waits for an answer, or null. */
    @Nullable Offer asks() {
        for (Offer offer : offers) if (!offer.taken) return offer;
        return null;
    }

    /** What's on its way here, or null. */
    @Nullable Offer comes() {
        for (Offer offer : offers) if (offer.taken) return offer;
        return null;
    }

    float part(Offer offer) {
        float now = offer.on == null ? 0 : Math.max(0, air.straight(offer.from) ? phone.chats.handoff.coming(offer.from) : phone.chats.far.part(offer.on));
        return Math.min(1, (offer.got + now) / offer.count);
    }

    /** @return whether it still has to be asked first if something may go over the internet */
    boolean answer(Offer offer, boolean yes) {
        if (yes && needsConsent(offer.from)) return true;
        phone.notices.remove(App.PHOTOS, offer.id);
        offer.since = System.currentTimeMillis();
        if (yes) offer.taken = true;
        else offers.remove(offer);
        tell(offer.from, yes ? "accepted" : "declined", offer.id);
        return false;
    }

    /** The words for it, like "Alex would like to share 3 photos". */
    static String words(Offer offer) {
        String who = Contacts.name(offer.from), key = "airdrop_" + offer.kind.id();
        return offer.count == 1 ? Canvas.say(key, who) : Canvas.say(key + "s", who, offer.count);
    }

    /** @param look what the first one looks like, if there was room for that
     *  @return whether it's something between two phones, and no message */
    boolean signal(boolean mine, String from, String text, byte[] look) {
        Matcher all = SIGNAL.matcher(text.strip());
        if (!all.matches()) return false;
        if (mine) return true;
        if (all.group(6) != null) {
            if (all.group(6).equals("here")) here.put(from, System.currentTimeMillis());
            else if (on() && !phone.chats.contacts.blocks(from)) air.tell(from, "[oPhone] AirDrop here", new byte[0]);
        } else if (all.group(4) != null) answered(from, all.group(5), all.group(4));
        else offered(from, all.group(3), Integer.parseInt(all.group(1)), all.group(2), look);
        return true;
    }

    private void answered(String from, String id, String what) {
        if (what.equals("canceled")) {
            for (Offer offer : List.copyOf(offers)) if (offer.from.equals(from) && offer.id.equals(id)) end(offer);
            return;
        }
        Gift gift = gifts.get(from);
        if (gift == null || !gift.id.equals(id) || gift.state != State.WAITING) return;
        gift.now(what.equals("accepted") ? State.GOING : State.DECLINED);
        if (gift.state == State.GOING) next(gift);
    }

    private void offered(String from, String id, int count, String kind, byte[] look) {
        if (phone.chats.contacts.blocks(from)) return;
        // Somebody far away can't be standing here with a phone.
        if (!on() || count < 1 || !id.endsWith("00") || !air.near(REACH + STEPS).contains(from)) {
            tell(from, "declined", id);
            return;
        }
        // Only the last question of each player counts.
        offers.removeIf(offer -> {
            boolean old = offer.from.equals(from) && !offer.taken;
            if (old) phone.notices.remove(App.PHOTOS, offer.id);
            return old;
        });
        if (offers.stream().filter(offer -> !offer.taken).count() >= QUESTIONS || offers.stream().anyMatch(offer -> offer.from.equals(from))) {
            tell(from, "declined", id);
            return;
        }
        Offer offer = new Offer(from, id, count, kind.startsWith("photo") ? Kind.PHOTO : kind.startsWith("video") ? Kind.VIDEO : Kind.ITEM);
        if (look.length > 0) offer.look.look = java.util.Base64.getEncoder().encodeToString(look);
        offers.add(offer);
        if (phone.used() && !phone.sideways()) Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.4F, 0.5F);
        else phone.notices.post(App.PHOTOS, offer.id, "AirDrop", words(offer), () -> {
        });
    }

    /** A photo that came over the server. @return whether somebody had said yes to it here */
    boolean takes(String from, String id, Media.Shot shot, byte[] what) {
        for (Offer offer : offers) if (offer.taken && offer.from.equals(from) && offer.has(id)) {
            phone.chats.media.write(phone.chats.media.arriving(id), what, fine -> got(offer, id, shot, fine));
            return true;
        }
        return false;
    }

    /** A photo that came over the internet. @return whether somebody had said yes to it here */
    boolean takes(Letter letter) {
        Letter.Parcel parcel = letter.parcel();
        if (parcel == null || letter.about() == null) return false;
        for (Offer offer : offers) if (offer.taken && offer.id.equals(letter.about()) && letter.from().equals(air.account(offer.from))) {
            Media.Shot shot = new Media.Shot();
            shot.video = parcel.sort() == Letter.Parcel.Sort.VIDEO;
            offer.on = letter.id();
            offer.since = System.currentTimeMillis();
            phone.chats.far.fetch(letter, phone.chats.media.arriving(letter.id()), fine -> got(offer, letter.id(), shot, fine));
            return true;
        }
        return false;
    }

    /** It's here, and goes into Photos once it surely is a photo or a video. */
    private void got(Offer offer, String id, Media.Shot shot, boolean fine) {
        if (!fine) {
            end(offer);
            return;
        }
        Media media = phone.chats.media;
        media.arrived(id, shot, there -> {
            if (there) {
                media.save(shot);
                media.delete(shot);
                offer.got++;
            }
            offer.on = null;
            offer.since = System.currentTimeMillis();
            if (!there || offer.got >= offer.count) end(offer);
        });
    }

    /** All of them are here, or there won't be more. */
    private void end(Offer offer) {
        if (!offers.remove(offer)) return;
        phone.notices.remove(App.PHOTOS, offer.id);
        if (!offer.taken) return;
        if (offer.got == 0) {
            phone.island.tell(Canvas.Mark.AIRDROP, Canvas.RED, Canvas.say("airdrop_failed"));
            return;
        }
        // Whoever looks at the home screen sees them right away, as on an iPhone. Nobody's taken away from anything else.
        phone.chats.media.after(() -> {
            if (phone.used() && !phone.locked() && phone.page() == null) phone.open(App.PHOTOS);
            else phone.notices.post(App.PHOTOS, "airdrop", "AirDrop", offer.got == 1 ? Canvas.say("airdrop_got_" + offer.kind.id(), Contacts.name(offer.from))
                : Canvas.say("airdrop_got_" + offer.kind.id() + "s", offer.got, Contacts.name(offer.from)), () -> phone.open(App.PHOTOS));
        });
    }

    // ---------------------------------------------------------------- time

    void tick() {
        long now = System.currentTimeMillis();
        for (Gift gift : List.copyOf(gifts.values())) if (!gift.state.over() && part(gift) == 0 && now - gift.since > (gift.state == State.WAITING ? PATIENCE : STUCK)) fail(gift);
        for (Offer offer : List.copyOf(offers)) if (now - offer.since > (offer.taken ? STUCK : PATIENCE)) end(offer);
    }

    /** Nobody from the world before is here anymore. */
    void clear() {
        for (Offer offer : offers) phone.notices.remove(App.PHOTOS, offer.id);
        offers.clear();
        gifts.clear();
        here.clear();
    }

    // ---------------------------------------------------------------- the real one

    private record Game(Phone phone) implements Air {
        @Override
        public List<String> near(double reach) {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.world == null || client.player == null) return List.of();
            List<String> phones = phone.chats.everyone.phones();
            // Nobody is found this way who's hiding from everybody else.
            return client.world.getPlayers().stream()
                .filter(one -> one != client.player && !one.isSpectator() && !one.isInvisible() && one.distanceTo(client.player) <= reach && phones.contains(one.getGameProfile().name()))
                .sorted(Comparator.comparingDouble(one -> one.squaredDistanceTo(client.player)))
                .map((AbstractClientPlayerEntity one) -> one.getGameProfile().name()).toList();
        }

        @Override
        public boolean straight(String player) {
            return phone.chats.handoff.reaches(player);
        }

        @Override
        public void tell(String player, String text, byte[] look) {
            if (straight(player)) phone.chats.handoff.tell(player, text, look);
            else Chats.signal(player, text);
        }

        @Override
        public @Nullable UUID account(String player) {
            var entry = Chats.player(player);
            UUID id = entry == null ? null : entry.getProfile().id();
            return phone.chats.far.able() && Chats.real(id) ? id : null;
        }
    }

    /** What the far side says about one that went over the internet. */
    boolean state(String id, Far.State state) {
        if (state == Far.State.WAITING || state == Far.State.SENDING) return gifts.values().stream().anyMatch(gift -> id.equals(gift.on));
        return over(id, state != Far.State.LOST);
    }
}
