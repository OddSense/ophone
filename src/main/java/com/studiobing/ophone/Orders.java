package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What Siri can do and answer without the internet: everything about the phone and the world the player's in. */
final class Orders {
    /**
     * @param text what it says, or null if doing it says it all
     * @param sure what happens after a yes, or null if there's nothing to ask
     */
    record Reply(@Nullable String text, @Nullable Runnable sure) {
        static final Reply DONE = new Reply(null, null);

        static Reply say(String key, Object... with) {
            return new Reply(Canvas.say("siri." + key, with), null);
        }
    }

    private static final String[] SMALL = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
        "seventeen", "eighteen", "nineteen"}, TENS = {"twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};
    private static final int JOKES = 5;
    private static int joke;
    private final Phone phone;
    private final Hours hours;
    private final Errands errands;
    private String said = "", plain = "";
    private @Nullable Matcher found;

    Orders(Phone phone) {
        this.phone = phone;
        hours = new Hours(phone);
        errands = new Errands(phone);
    }

    // ---------------------------------------------------------------- words

    /** Small letters, no signs, and numbers as digits, so one pattern is enough for every way to write it. */
    static String plain(String said) {
        String text = said.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("\\b(what|how|where|who|when|it|that)'s\\b", "$1 is")
            .replace("%", " percent").replaceAll("(\\d),(\\d{3})", "$1$2").replaceAll("[^a-z0-9'.+*/:-]+", " ").replaceAll("[.:](?!\\d)", " ").replaceAll("(?<!\\d)-|-(?!\\d)", " ").replaceAll("\\s+", " ").strip();
        for (int i = 0; i < TENS.length; i++) {
            for (int j = 1; j < 10; j++) text = text.replaceAll("\\b" + TENS[i] + " " + SMALL[j] + "\\b", String.valueOf((i + 2) * 10 + j));
            text = text.replaceAll("\\b" + TENS[i] + "\\b", String.valueOf((i + 2) * 10));
        }
        for (int i = SMALL.length - 1; i >= 0; i--) if (i != 1) text = text.replaceAll("\\b" + SMALL[i] + "\\b", String.valueOf(i));
        return text.replaceAll("^(?:please|can you|could you|would you|will you|i want you to|i want to|i'd like to)(?: please)? ", "").replaceAll(" (?:please|for me|thanks|thank you)$", "");
    }

    private boolean is(String pattern) {
        Matcher m = Pattern.compile("^(?:" + pattern + ")$").matcher(plain);
        if (!m.matches()) return false;
        found = m;
        return true;
    }

    private String part(String name) {
        try {
            String part = found == null ? null : found.group(name);
            return part == null ? "" : part.strip();
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    /** How much two names sound like the same one, from 0 to 1, without looking at signs and spaces. */
    static float alike(String one, String other) {
        String a = one.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""), b = other.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 1;
        // Numbers at the end are seldom said.
        String bare = b.replaceAll("[0-9]+$", "");
        if (a.equals(bare)) return 0.98F;
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int before = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int above = row[j];
                row[j] = Math.min(Math.min(row[j], row[j - 1]) + 1, before + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                before = above;
            }
        }
        float same = 1 - (float) row[b.length()] / Math.max(a.length(), b.length());
        return bare.length() >= 4 && bare.startsWith(a) && a.length() >= 3 ? Math.max(same, 0.75F) : same;
    }

    /** The one that was meant, or null if it's none of them. */
    static @Nullable String closest(String said, List<String> names, float least) {
        String best = null;
        float most = least;
        for (String name : names) {
            float now = alike(said, name);
            if (now > most || now == most && best == null) {
                most = now;
                best = name;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- what it knows

    /** Null for anything it has to look up. */
    @Nullable Reply answer(String question) {
        said = question.strip();
        plain = plain(said);
        found = null;
        Reply reply = errands.answer(said, plain);
        if (reply == null) reply = hours.answer(said, plain);
        if (reply == null) reply = switches();
        if (reply == null) reply = facts();
        if (reply == null) reply = people();
        if (reply == null) reply = sounds();
        if (reply == null) reply = music();
        if (reply == null) reply = apps();
        if (reply == null) reply = sums(plain);
        return reply == null ? chat() : reply;
    }

    private Reply on(boolean on, String what, Runnable does) {
        does.run();
        return Reply.say(on ? "on" : "off", what);
    }

    private @Nullable Reply switches() {
        Look look = phone.look();
        String way = "(?:turn |switch |put |set |enable |disable |activate |go |use )?(?:(?<way>on|off|to) )?(?:the |my )?(?:phone(?:'s)? )?", end = "(?: (?:mode))?(?: (?<end>on|off))?";
        record Switch(String words, Control control, java.util.function.Consumer<Boolean> set) {
        }
        List<Switch> all = List.of(new Switch("flash ?light|torch|light", Control.FLASHLIGHT, phone::flashlight), new Switch("dark|night", Control.DARK_MODE, phone::dark), new Switch("light mode|bright", Control.DARK_MODE, on -> phone.dark(!on)),
            new Switch("air ?plane|flight", Control.AIRPLANE, on -> look.airplane = on), new Switch("wi ?fi|wireless", Control.WIFI, on -> look.wifi = on), new Switch("bluetooth", Control.BLUETOOTH, on -> look.bluetooth = on),
            new Switch("do not disturb|focus|don't disturb", Control.FOCUS, phone.settings::quiet),
            new Switch("silent|mute", Control.SILENT, phone.settings::muted), new Switch("rotation lock|orientation lock", Control.ROTATION, on -> look.upright = on));
        for (Switch one : all) {
            boolean light = one.words.startsWith("light mode");
            if (light && plain.contains("flash") || !is(way + "(?:" + one.words + ")" + end)) continue;
            // "Dark mode" alone is an order. "Light" alone isn't.
            boolean off = part("way").equals("off") || part("end").equals("off") || plain.startsWith("disable");
            boolean clear = off || !part("way").isEmpty() || !part("end").isEmpty() || plain.matches("(?:enable|activate|use|go|dark|light mode|airplane|do not disturb|silent|flashlight).*");
            if (!clear) continue;
            phone.settings.changed();
            return on(!off, light ? Canvas.say("light_mode") : one.control.title(), () -> one.set.accept(!off));
        }
        if (is("(?:unmute|turn the sound (?:back )?on)(?: .*)?")) return on(false, Control.SILENT.title(), () -> phone.settings.muted(false));
        if (is("(?:turn|set|make|put)?(?: the| my)? ?(?<what>volume|sound|brightness|screen)(?: (?:up|down))? ?(?:to|at) (?<much>\\d+|max|maximum|full|half|minimum|min)(?: percent)?")) {
            float much = switch (part("much")) {
                case "max", "maximum", "full" -> 1;
                case "half" -> 0.5F;
                case "min", "minimum" -> 0;
                default -> Math.clamp(Integer.parseInt(part("much").substring(0, Math.min(4, part("much").length()))) / 100F, 0, 1);
            };
            return level(part("what").startsWith("vol") || part("what").equals("sound"), much);
        }
        if (is("(?:turn|make|set|put)? ?(?:(?<first>up|down) )?(?:the |my |it )?(?<what>volume|sound|brightness|screen|louder|quieter|brighter|darker|dimmer|lower)?(?: (?<then>up|down|louder|quieter|brighter|darker|dimmer|higher|lower))?") && !part("what").isEmpty()) {
            String what = part("what"), more = (part("first") + " " + part("then") + " " + what).strip();
            boolean up = more.matches(".*(?:up|louder|brighter|higher).*"), down = more.matches(".*(?:down|quieter|darker|dimmer|lower).*"), sound = !more.matches(".*(?:bright|dark|dim|screen).*");
            if (up != down) return level(sound, Math.clamp((sound ? phone.settings.volume() : look.brightness) + (up ? 0.2F : -0.2F), 0, 1));
        }
        return null;
    }

    private Reply level(boolean sound, float much) {
        if (sound) phone.settings.volume(much);
        else phone.look().brightness = much;
        phone.settings.changed();
        return Reply.say(sound ? "volume" : "brightness", Math.round(much * 100));
    }

    private @Nullable Reply facts() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (is("(?:what time is it|what is the time|tell me the time|time)(?: (?:right )?now)?")) return Reply.say("time", LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.US)));
        if (is("what time is it (?:in |inside )(?:the |this )?(?:game|minecraft|world|here)|what is the (?:game|minecraft|in game|world) time|how late is it in (?:the game|minecraft)|is it (?:day|night)(?: time)?(?: or (?:day|night))?(?: in (?:minecraft|the game))?") && client.world != null) {
            long ticks = client.world.getTimeOfDay() % Weather.DAY;
            return Reply.say(ticks > 13_000 && ticks < 23_000 ? "night" : "day", LocalTime.MIDNIGHT.plusMinutes(((ticks + 6000) % Weather.DAY) * 60 / 1000).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US)));
        }
        if (is("what (?:day|date) is (?:it|today)(?: today)?|what is (?:the date|today's date|today)(?: today)?|what is the date today")) return Reply.say("date", LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)));
        if (is("(?:how much|what is(?: the| my)?|check(?: the| my)?)?(?: ?(?:battery|charge|power))(?: (?:do i have|is|percentage|percent|level|status|left|life|remaining|on my phone|do i have left|is left))*"))
            return Reply.say(phone.battery.charging() ? "battery_charging" : "battery", (int) Math.ceil(phone.look().charge));
        if (is("(?:how is |what is |check |show me )?(?:the )?(?:weather|temperature|forecast)(?: (?:like|today|tonight|now|right now|outside|here|in minecraft|in the game|going to be|be))*|(?:is it|will it|is it going to|when will it)(?: be)?(?: start| stop)? ?(?:rain|raining|rainy|snow|snowing|storm|sunny|thunder|thundering)(?: (?:today|tonight|now|soon|outside|here|tomorrow|again|right now|in minecraft))*|how (?:warm|cold|hot) is it(?: (?:outside|here|today|now|right now))*|do i need an umbrella(?: today)?"))
            return weather();
        if (is("where am i(?: right now)?|what are my (?:coordinates|coords)|what is my (?:location|position)|(?:my )?(?:coordinates|coords)|(?:what )?biome (?:am i in|is this)|what biome is this|what biome am i in") && client.player != null) {
            var at = client.player.getBlockPos();
            return Reply.say("where", at.getX() + ", " + at.getY() + ", " + at.getZ(), phone.weather.now().title);
        }
        if (is("(?:who is|how many (?:people|players) are)(?: playing| online| on| here| on the server| on this server| in the game)+(?: right now)?")) {
            List<String> names = Chats.others().stream().map(one -> one.getProfile().name()).toList();
            if (names.isEmpty()) return Reply.say("alone");
            return names.size() > 6 ? Reply.say("online_many", names.size()) : Reply.say("online", String.join(", ", names));
        }
        if (is("how much health do i have(?: left)?|what is my health|how (?:healthy|hurt) am i") && client.player != null) return Reply.say("health", (Math.round(client.player.getHealth()) / 2F + "").replaceFirst("\\.0$", ""), Math.round(client.player.getMaxHealth()) / 2 + "");
        if (is("(?:how much xp do i have|what is my (?:xp|level|experience)(?: level)?|what level am i(?: on)?)") && client.player != null) return Reply.say("level", client.player.experienceLevel);
        if (is("(?:do i have |any |read |are there |show )?(?:my |any |new )*(?:messages|notifications)(?: do i have)?|what did i miss")) {
            int new0 = phone.notices.all().size();
            if (new0 == 0) return Reply.say("no_news");
            Notices.Notice first = phone.notices.all().getFirst();
            return new Reply(Canvas.say(new0 == 1 ? "siri.news_one" : "siri.news", new0) + " " + Canvas.say("siri.from", first.title(), first.text()), null);
        }
        if (is("(?:how many steps|how far|how much)(?: have i| did i| do i have)*(?: taken?| take| walked?| walk| gone?| go| moved?| move)?(?: today| so far)*|my steps|(?:check|show)? ?(?:my )?step count") && plain.contains("step")) return Reply.say("steps", String.format(Locale.US, "%,d", phone.fitness.steps()));
        if (is("(?:how are|how is|what are|check|show me|did i close)(?: my)?(?: activity| fitness| move)?(?: rings?| activity| fitness)(?: today| doing| looking| at)*|how active (?:was|am|have) i(?: been)?(?: today)?")) {
            float[] parts = phone.fitness.rings();
            return Reply.say("rings", percent(parts[0]), percent(parts[1]), percent(parts[2]));
        }
        if (is("(?:flip|toss) (?:a|the) coin|heads or tails|coin (?:flip|toss)")) return Reply.say(Math.random() < 0.5 ? "heads" : "tails");
        if (is("roll (?:a|the) (?:die|dice)|roll dice|roll a (?<sides>\\d{1,4}) sided (?:die|dice)|(?:pick|choose|give me)(?: a)?(?: random)? number(?: (?:between|from) (?<low>\\d{1,6}) (?:and|to) (?<high>\\d{1,6}))?")) {
            boolean number = plain.contains("number");
            int low = part("low").isEmpty() ? 1 : Integer.parseInt(part("low")), high = !part("high").isEmpty() ? Integer.parseInt(part("high")) : !part("sides").isEmpty() ? Integer.parseInt(part("sides")) : number ? 100 : 6;
            return Reply.say("number", Math.min(low, high) + (int) (Math.random() * (Math.abs(high - low) + 1)));
        }
        return null;
    }

    private static int percent(float part) {
        return Math.round(part * 100);
    }

    private Reply weather() {
        Weather now = phone.weather.now();
        if (now.place != Weather.Place.SKY) return Reply.say("weather", now.how, phone.degrees(now.warm), now.title);
        String then = "";
        if (now.change >= 0 && now.change > now.time) {
            long hours = Math.max(1, Math.round((now.change - now.time) / (double) Weather.HOUR));
            then = " " + Canvas.say(now.raining ? "siri.rain_ends" : "siri.rain_starts", hours);
        } else if (!now.raining && now.hours.stream().noneMatch(hour -> hour.chance() >= 40)) then = " " + Canvas.say("siri.no_rain");
        return new Reply(Canvas.say("siri.weather", now.how, phone.degrees(now.warm), now.title) + then, null);
    }

    // ---------------------------------------------------------------- people

    /** Everybody it could be about. */
    private List<String> names() {
        java.util.Set<String> all = new java.util.LinkedHashSet<>(Chats.names());
        for (Contacts.Contact one : phone.contacts.all()) all.add(one.name);
        return List.copyOf(all);
    }

    /** By the name in the game, or by what they're called in the address book, also by its first word. */
    private static float called(String said, String name) {
        String title = Contacts.name(name);
        if (title.equals(name)) return alike(said, name);
        return Math.max(Math.max(alike(said, name), alike(said, title)), title.contains(" ") ? alike(said, title.substring(0, title.indexOf(' '))) * 0.99F : 0);
    }

    private @Nullable String person(String said) {
        String best = null;
        float most = 0.55F;
        for (String name : names()) {
            float now = called(said, name);
            if (now <= most) continue;
            most = now;
            best = name;
        }
        return best;
    }

    private @Nullable Reply people() {
        if (is("(?:hang up|end (?:the )?call)") && phone.calls.busy()) return done(phone.calls::hangUp);
        if (is("(?:play|check|listen to|open|show)(?: me)?(?: my| the)?(?: new| last| latest)? voice ?mails?(?: messages?)?|(?:do i have|are there|is there)(?: any| a)?(?: new)? voice ?mails?")) {
            if (phone.voicemail.all().isEmpty()) return Reply.say("no_voicemail");
            return done(() -> {
                phone.open(App.CALLS);
                if (phone.page() instanceof CallsPage in) in.listen();
            });
        }
        if (is("(?:send|record|leave|make)(?: an?)? (?:voice|audio) (?:message|note|text)s?(?: (?:to|for) (?<name>.+))?")) {
            if (part("name").isEmpty()) return done(() -> phone.open(App.MESSAGES));
            String name = person(part("name"));
            return name == null ? Reply.say("nobody", heard(part("name"))) : done(() -> {
                phone.talk(name);
                if (phone.page() instanceof MessagesPage in) in.speak();
            });
        }
        if (is("(?<how>where is|where are|find|locate)(?: (?<mine>my))?(?: the)? (?<name>.+?)(?: (?:right )?now| at)?")) {
            Reply where = where(part("name"), !part("mine").isEmpty(), part("how").startsWith("where"));
            if (where != null) return where;
        }
        if (is("(?:call|phone|ring|face ?time|video call)(?: up)? (?<name>.+)")) {
            String name = person(part("name"));
            return name == null ? Reply.say("nobody", heard(part("name"))) : done(() -> phone.call(name));
        }
        if (is("(?:start a trade|make a trade|trade)(?: (?:something|items))? with (?<name>.+)")) {
            String name = person(part("name"));
            return name == null ? Reply.say("nobody", heard(part("name"))) : done(() -> phone.open(App.WALLET, "with:" + name));
        }
        if (!is("(?:text|message|tell|send a (?:text|message) to|send|write(?: to)?|dm) (?<rest>.+)")) return null;
        String[] words = part("rest").replaceFirst("^(?:a |the )?(?:text|message) (?:to )?", "").split(" ");
        // The first few words are the name, however many make the best one.
        String name = null;
        float most = 0.6F;
        int used = 0;
        for (int many = 1; many <= Math.min(4, words.length); many++) {
            String part = String.join(" ", List.of(words).subList(0, many));
            for (String one : names()) {
                float now = called(part, one);
                if (now <= most) continue;
                most = now;
                name = one;
                used = many;
            }
        }
        if (name == null) return plain.startsWith("tell me") || plain.startsWith("send ") || plain.startsWith("tell ") || plain.startsWith("write ") ? null : Reply.say("nobody", heard(words[0]));
        // The words as they were said, with their capitals and signs.
        String text = said.replaceFirst("(?i)^.*?(?:text|message|tell|send|write|dm)\\b(?: a (?:text|message))?(?: to)?\\s+", "");
        for (int i = 0; i < used; i++) text = text.replaceFirst("^\\S+\\s*", "");
        text = text.replaceFirst("(?i)^(?:saying|that says|that|and say|to say)\\s+", "").replaceAll("^[\\s,:.\"“]+|[\\s\"”]+$", "");
        String to = name;
        if (text.isEmpty()) return done(() -> phone.talk(to));
        String words0 = Character.toUpperCase(text.charAt(0)) + text.substring(1);
        return new Reply(Canvas.say("siri.send", Contacts.name(to), words0), () -> {
            phone.chats.send(to, words0);
            phone.talk(to);
        });
    }

    /** Pets by their names or by what they are, and friends. Null for anything else that can be somewhere. */
    private @Nullable Reply where(String name, boolean mine, boolean asks) {
        FindMy find = phone.findmy;
        String kind = name.replaceFirst("^(.{3,}[^s])s$", "$1");
        Pets.Pet pet = null;
        for (Pets.Pet one : find.pets.all()) {
            boolean called = one.called != null && alike(name, one.called) > 0.78F;
            if (!called && !(mine && one.is(kind))) continue;
            // The one that's called that, one that's alive, or the one that was seen last.
            if (pet == null || called && (pet.called == null || alike(name, pet.called) < alike(name, one.called)) || pet.dead == one.dead && !called && one.seen > pet.seen) pet = one;
        }
        if (pet != null) {
            Pets.Pet it = pet;
            if (!asks) return done(() -> phone.open(App.FINDMY, "pet:" + it.uuid));
            return pet.dead ? Reply.say("find_died", pet.title()) : place(pet.title(), pet.place(), pet.nowY(), pet.here(), pet.seen);
        }
        String player = null;
        float most = 0.78F;
        for (String one : names()) {
            float same = called(name, one);
            if (same <= most) continue;
            most = same;
            player = one;
        }
        if (player == null) return mine && kind.matches("pet|animal|dog|puppy|cat|kitten|kitty|horse|parrot|bird") ? Reply.say("no_pet") : null;
        java.util.UUID account = find.account(player);
        FindMy.Friend friend = account == null ? null : find.of(account);
        String title = Contacts.name(player);
        if (friend == null || !friend.theirs || friend.where == FindMy.Where.HIDDEN) return asks ? Reply.say("find_none", title) : null;
        if (!asks) return done(() -> phone.open(App.FINDMY, "friend:" + account));
        Places.Place place = find.place(friend);
        if (place != null && (find.here(friend) || friend.seen >= friend.heard)) return place(title, place, find.at(friend)[1], find.live(friend), friend.seen);
        if (friend.heard == 0) return Reply.say("find_none", title);
        return switch (friend.where) {
            case SERVER -> Reply.say("find_server", title, friend.address);
            case OWN -> Reply.say("find_own", title);
            default -> Reply.say("find_online", title);
        };
    }

    private static Reply place(String title, Places.Place place, double y, boolean now, long seen) {
        Toward way = now && place.world().equals(MapsPage.world()) ? Toward.of(place.x() + 0.5, y, place.z() + 0.5) : null;
        if (way != null) return way.here() ? Reply.say("find_close", title) : Reply.say("find_way", title, way.blocks(), way.words().toLowerCase(Locale.ROOT));
        return Reply.say("find_at", title, place.at(), new Pin(0, null, 0, place.world()).where(), FindMyPage.when(seen).toLowerCase(Locale.ROOT));
    }

    private String heard(String name) {
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private Reply done(Runnable what) {
        what.run();
        return Reply.DONE;
    }

    // ---------------------------------------------------------------- songs, apps and numbers

    private @Nullable Reply sounds() {
        return is("what (?:was|is|made|makes) (?:that|this)(?: (?:weird|strange|loud|scary|creepy))? (?:sound|noise)(?: (?:just now|just|right now))?|what (?:did i just|did i|do i|am i) hear(?:ing)?(?: just now)?|what was that|(?:recognize|name|identify) (?:that|this|the) (?:sound|noise)")
            ? new Reply(phone.shazam.told(), null) : null;
    }

    private @Nullable Reply music() {
        Music music = phone.music;
        Player player = phone.player();
        if (is("(?:pause|stop)(?: the)?(?: (?:music|song|playback|playing))?(?: music)?") && player.playing()) return done(phone::still);
        if (is("(?:next|skip)(?: (?:this|the))?(?: (?:song|track))?|play the next (?:song|track)") && player.skips()) return done(player::skip);
        if (is("(?:previous|last)(?: (?:song|track))|(?:go back|play the (?:last|previous) (?:song|track))") && player.rewinds()) return done(player::rewind);
        // Songs are Shazam's too, also the ones that the game plays by itself.
        if (is("what (?:song|music)(?: is (?:this|that|playing|on))?(?: (?:right )?now)?|what is (?:this song|that song|the name of this song|playing|this)|(?:name|recognize) (?:this|that) song|shazam(?: this)?") && phone.shazam.sung() instanceof String sung)
            return new Reply(sung, null);
        if (is("(?:resume|continue|play|unpause)(?: (?:the|some|my))?(?: (?:music|song|songs|playback|minecraft music))?")) {
            if (player.title() == null) music.shuffle(music.songs());
            else if (!player.playing()) player.toggle();
            return Reply.DONE;
        }
        if (!is("(?:play|put on)(?: the)?(?: (?:song|disc|album|record))? (?<what>.+?)(?: (?:by|from) (?<who>.+))?")) return null;
        Music.Song best = null;
        float most = 0.62F;
        for (Music.Song song : music.songs()) {
            float now = alike(part("what"), song.title());
            if (now <= most) continue;
            most = now;
            best = song;
        }
        for (Music.Album album : music.albums()) {
            if (alike(part("what"), album.title()) <= most && alike(part("what"), album.artist()) <= most) continue;
            music.play(album.songs(), 0);
            return Reply.say("plays", album.title());
        }
        if (best == null) return null;
        Music.Song song = best;
        music.play(song.album().songs(), song.album().songs().indexOf(song));
        return Reply.say("plays", song.title());
    }

    private @Nullable Reply apps() {
        if (is("(?:take|snap)(?: a| another)? (?<what>photo|picture|pic|selfie|screenshot)(?: of (?:me|this|us))?")) return done(() -> phone.open(App.CAMERA, plain.contains("selfie") || plain.endsWith("of me") ? "selfie" : "camera"));
        if (is("(?:take|record|film|shoot|start|make)(?: a| an| in)? (?<how>portrait|panorama|pano|slow motion|slow mo|slo mo|slo-mo|slow-motion|time lapse|time-lapse|timelapse)(?: photo| picture| video)?")) {
            return done(() -> phone.open(App.CAMERA, plain.contains("portrait") ? "portrait" : plain.contains("pano") ? "pano" : plain.contains("slo") ? "slow" : "lapse"));
        }
        if (is("(?:record|take|film|shoot|start recording)(?: a)? ?(?:video)?") && plain.matches(".*(?:video|record|film).*")) return done(() -> phone.open(App.CAMERA, "video"));
        if (is("(?:stop )?(?:screen recording|recording(?: (?:my|the) screen)?|record (?:my|the) screen)") || is("(?:start|stop|begin)(?: a)? screen recording")) {
            boolean on = !plain.startsWith("stop");
            return done(on ? () -> phone.voice(true, () -> phone.films.record(true)) : () -> phone.films.record(false));
        }
        if (is("(?:make|take|create|write|start|new)(?: a)?(?: new)? note")) return done(() -> phone.open(App.NOTES, "new"));
        if (is("(?:record|make|take|start|new)(?: a)?(?: new)? (?:voice memo|memo|recording)")) return done(() -> phone.open(App.MEMOS, "new"));
        if (is("(?:go )?(?:to the |to my )?home(?: ?screen)?|close (?:the |this )?app|go home")) return done(phone::home);
        if (is("(?:lock|put away|close|turn off)(?: (?:the|my|your))? ?(?:phone|screen|yourself)")) return done(phone::lock);
        if (is("(?:change|edit|choose|new)(?: my| the)? wallpaper")) return done(phone::wallpapers);
        if (is("(?:open|launch|start|go to|show me|show|bring up|pull up)(?: up)?(?: the| my)? (?<app>.+?)(?: app)?")) {
            String name = part("app");
            App best = null;
            float most = 0.66F;
            for (App app : App.values()) {
                float now = Math.max(alike(name, app.title()), name.equals("safari") || name.equals("browser") || name.equals("internet") ? app == App.GOOGLE ? 1 : 0 : name.matches("map|diorama") && app == App.MAPS ? 1 : name.matches("photo library|gallery|pictures") && app == App.PHOTOS ? 1 : 0);
                if (now <= most) continue;
                most = now;
                best = app;
            }
            if (best == null) return plain.startsWith("open") || plain.startsWith("launch") ? Reply.say("no_app", heard(name)) : null;
            App app = best;
            return done(() -> phone.open(app));
        }
        return null;
    }

    private static final Pattern SUM = Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*(plus|minus|times|multiplied by|divided by|over|x|\\+|-|\\*|/)\\s*");

    /** Two or more numbers with something between them, the way it's said: times comes before plus. */
    static @Nullable Reply sums(String plain) {
        String text = plain.replaceFirst("^(?:what is|how much is|calculate|what does|what)\\s+", "").replaceFirst("\\s+(?:equal|equals|make)$", "");
        Matcher part = Pattern.compile("(\\d+(?:\\.\\d+)?) percent of (\\d+(?:\\.\\d+)?)").matcher(text);
        if (part.matches()) return result(new BigDecimal(part.group(1)).multiply(new BigDecimal(part.group(2))).divide(BigDecimal.valueOf(100)));
        Matcher root = Pattern.compile("(?:the )?square root of (\\d+(?:\\.\\d+)?)").matcher(text);
        if (root.matches()) return result(new BigDecimal(root.group(1)).sqrt(MathContext.DECIMAL64));
        if (text.length() > 60 || !text.matches("-?\\d+(?:\\.\\d+)?(?:\\s*(?:plus|minus|times|multiplied by|divided by|over|x|\\+|-|\\*|/)\\s*-?\\d+(?:\\.\\d+)?)+")) return null;
        BigDecimal sum = BigDecimal.ZERO, now = null;
        String before = "+";
        Matcher m = SUM.matcher(text + " + ");
        int sign = 1;
        while (m.find()) {
            BigDecimal number = new BigDecimal(m.group(1));
            switch (before) {
                case "times", "multiplied by", "x", "*" -> now = now.multiply(number);
                case "divided by", "over", "/" -> {
                    if (number.signum() == 0) return Reply.say("no_result");
                    now = now.divide(number, MathContext.DECIMAL64);
                }
                default -> {
                    if (now != null) sum = sum.add(sign > 0 ? now : now.negate());
                    sign = before.equals("minus") || before.equals("-") ? -1 : 1;
                    now = number;
                }
            }
            before = m.group(2);
        }
        return result(sum.add(sign > 0 ? now : now.negate()));
    }

    private static Reply result(BigDecimal number) {
        BigDecimal short0 = number.setScale(Math.min(4, Math.max(0, number.scale())), RoundingMode.HALF_EVEN).stripTrailingZeros();
        return Reply.say("result", java.text.NumberFormat.getNumberInstance(Locale.US).format(short0));
    }

    private @Nullable Reply chat() {
        if (is("(?:hi|hello|hey|good morning|good evening|good night|what is up|sup|yo)(?: siri| there)?")) return Reply.say("hello");
        if (is("(?:thanks|thank you|thank you so much|thanks a lot)(?: siri)?")) return Reply.say("thanks");
        if (is("(?:who|what) are you|what is your name")) return Reply.say("who");
        if (is("how are you(?: doing)?(?: today)?")) return Reply.say("fine");
        if (is("(?:tell me|say)(?: a| another)? (?:joke|something funny)|make me laugh|joke")) return Reply.say("joke." + (joke = joke % JOKES + 1));
        if (is("(?:what can you do|help|what can i (?:say|ask)(?: you)?)")) return Reply.say("help");
        if (is("(?:never ?mind|cancel|stop|nothing|forget it|go away|be quiet|shut up|no|close)")) return Reply.DONE;
        return null;
    }

    static boolean yes(String said) {
        return plain(said).matches("(?:yes|yeah|yep|yup|sure|ok|okay|send|send it|do it|go ahead|correct|right|of course|yes send it|yes please|yeah send it)");
    }
}
