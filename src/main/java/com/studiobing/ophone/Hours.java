package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What Siri can do with timers, alarms, the stopwatch and the calendar. Everything it's asked is already in small letters and with digits. */
final class Hours {
    private static final int DAY = 24 * 60, HALF = 12 * 60;
    /** When the sun comes up and goes down in Minecraft, as minutes of the day. */
    private static final int SUNRISE = 5 * 60 + 12, SUNSET = 18 * 60 + 47;
    private static final Pattern PIECE = Pattern.compile("(\\d+(?:\\.\\d+)?|half an|half a|an|a|one|a couple of|a few) ?(?<half>and a half )?(?<unit>hours?|hrs?|h|minutes?|mins?|min|m|seconds?|secs?|sec|s)(?<more> and a half)?\\b");
    private static final Pattern TIME = Pattern.compile("(?:(?<way>half past|quarter past|quarter to|quarter after) )?(?<hour>\\d{1,2}|one)(?:[:. ]?(?<minute>\\d{2}))?(?: ?o'?clock)?(?: ?(?<half>am|pm|a ?m|p ?m|a\\.m|p\\.m))?(?: (?:in the |at |this |tomorrow )?(?<part>morning|afternoon|evening|night|tonight))?");
    private static final String[] DAYS = {"monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"};

    private final Phone phone;
    private String plain = "", said = "";
    private @Nullable Matcher found;

    Hours(Phone phone) {
        this.phone = phone;
    }

    private boolean is(String pattern) {
        Matcher m = Pattern.compile("^(?:" + pattern + ")$").matcher(plain);
        if (m.matches()) found = m;
        return m.matches();
    }

    private String part(String name) {
        String part = found == null ? null : found.group(name);
        return part == null ? "" : part.strip();
    }

    // ---------------------------------------------------------------- how long, and when

    /** In milliseconds, or 0 if it isn't a length. */
    static long length(String text) {
        Matcher m = PIECE.matcher(text);
        double all = 0;
        int end = 0;
        while (m.find()) {
            if (!text.substring(end, m.start()).matches("\\s*(?:and |, )?\\s*")) return 0;
            end = m.end();
            double much = switch (m.group(1)) {
                case "half an", "half a" -> 0.5;
                case "an", "a", "one" -> 1;
                case "a couple of" -> 2;
                case "a few" -> 3;
                default -> Double.parseDouble(m.group(1));
            };
            if (m.group("half") != null || m.group("more") != null) much += 0.5;
            char unit = m.group("unit").charAt(0);
            all += much * (unit == 'h' ? 60 * Clock.MINUTE : unit == 'm' ? Clock.MINUTE : Clock.SECOND);
        }
        return end == 0 || !text.substring(end).isBlank() || all < Clock.SECOND || all > DAY * Clock.MINUTE ? 0 : Math.round(all);
    }

    /** @param minute of the day, and sure once it's clear which half of the day it's in */
    record Time(int minute, boolean sure) {
        /** The next time it's that late, if nobody has said which half of the day. */
        int soon(LocalTime now) {
            if (sure) return minute;
            int from = now.getHour() * 60 + now.getMinute(), other = (minute + HALF) % DAY;
            return Math.floorMod(minute - from - 1, DAY) <= Math.floorMod(other - from - 1, DAY) ? minute : other;
        }

        /** For something in a calendar, which is seldom at night. */
        int awake() {
            return sure || minute >= 8 * 60 ? minute : minute + HALF;
        }
    }

    static @Nullable Time time(String text) {
        String clear = text.replaceFirst("^(?:at|for|by) ", "").strip();
        if (clear.matches("noon|midday|12 noon")) return new Time(HALF, true);
        if (clear.matches("midnight|12 midnight")) return new Time(0, true);
        Matcher m = TIME.matcher(clear);
        String digits = clear.replaceFirst("^(\\d{1,2})(\\d{2})(?=$| )", "$1:$2");
        if (!m.matches() && !(m = TIME.matcher(digits)).matches()) return null;
        int hour = m.group("hour").equals("one") ? 1 : Integer.parseInt(m.group("hour")), minute = m.group("minute") == null ? 0 : Integer.parseInt(m.group("minute"));
        if (hour > 24 || minute > 59) return null;
        int all = hour * 60 + minute;
        String way = m.group("way") == null ? "" : m.group("way"), half = m.group("half") == null ? "" : m.group("half"), part = m.group("part") == null ? "" : m.group("part");
        all += way.startsWith("half") ? 30 : way.equals("quarter to") ? -15 : way.isEmpty() ? 0 : 15;
        if (hour > 12 || hour == 0) return new Time(Math.floorMod(all, DAY), true);
        boolean late = half.startsWith("p") || part.equals("afternoon") || part.equals("evening") || part.contains("night") && hour >= 5 && hour < 12, sure = !half.isEmpty() || !part.isEmpty();
        // Twelve comes before one in both halves.
        all = Math.floorMod(all, HALF) + (late ? HALF : 0);
        return new Time(all % DAY, sure);
    }

    /** "1 hour 30 minutes", with whole words, as it's read out. */
    static String spoken(long millis) {
        long seconds = Math.max(1, Math.round(millis / 1000.0));
        List<String> parts = new ArrayList<>();
        some(parts, seconds / 3600, "hour");
        some(parts, seconds / 60 % 60, "minute");
        some(parts, seconds % 60, "second");
        return String.join(" ", parts);
    }

    private static void some(List<String> parts, long many, String unit) {
        if (many > 0) parts.add(many == 1 ? Canvas.say("siri." + unit) : Canvas.say("siri." + unit + "s", many));
    }

    private static String clock(int minute) {
        return Canvas.HOUR.format(LocalTime.of(minute / 60, minute % 60));
    }

    // ---------------------------------------------------------------- what's asked

    Orders.@Nullable Reply answer(String said, String plain) {
        this.said = said;
        this.plain = plain;
        found = null;
        Orders.Reply reply = rings();
        if (reply == null) reply = timers();
        if (reply == null) reply = alarms();
        if (reply == null) reply = watch();
        return reply == null ? calendar() : reply;
    }

    /** Whatever's making noise right now comes first. */
    private Orders.@Nullable Reply rings() {
        if (!phone.clock.rings()) return null;
        if (is("snooze(?: .*)?|(?:five|\\d+) more minutes")) {
            phone.clock.snooze(System.currentTimeMillis());
            return Orders.Reply.DONE;
        }
        if (!is("(?:stop|turn off|shut off|cancel|end|dismiss|quiet|be quiet|shut up)(?: (?:it|that|the|my|this))?(?: (?:alarm|timer|ringing|noise))?")) return null;
        phone.clock.stop();
        return Orders.Reply.DONE;
    }

    private Orders.@Nullable Reply timers() {
        Clock clock = phone.clock;
        long now = System.currentTimeMillis();
        String start = "(?:set|start|make|create|begin|put on|give me|run)?(?: ?(?:me )?(?:up )?(?:a|an|the|my|another))?(?: new)? ?";
        if (is(start + "(?:timer|countdown)")) return open("timer");
        if (is(start + "(?:timer|countdown)(?: (?:for|of|to|with))? (?<long>.+?)(?: (?:called|named|labeled|for(?: the| my)?) (?<label>\\D+))?") || is(start + "(?<long>\\d.*?|half an hour|an hour|a minute|one .*?) (?:timer|countdown)(?: (?:called|named|labeled|for(?: the| my)?) (?<label>\\D+))?")) {
            long length = length(part("long"));
            if (length > 0) return start(length, part("label"));
        }
        if (is("(?:wake me(?: up)?|remind me|ping me|tell me) in (?<long>.+)") && length(part("long")) > 0) return start(length(part("long")), "");
        if (is("remind me (?:to |about )?(?<label>.+?) in (?<long>.+)") && length(part("long")) > 0 || is("remind me in (?<long>.+?) (?:to |about )(?<label>.+)") && length(part("long")) > 0) return start(length(part("long")), part("label"));
        if (is("how (?:much time|long|much longer) (?:is |do i have |have i got )?(?:left|remaining|to go)?(?: (?:on|for|until|in) .*)?|(?:check|what is|how is|show)(?: on)?(?: the| my)? timers?(?: at| status)?") && (plain.contains("timer") || plain.endsWith("left") || plain.endsWith("to go"))) {
            if (clock.timers().isEmpty()) return Orders.Reply.say("no_timer");
            Clock.Timer first = clock.timers().getFirst();
            return Orders.Reply.say(first.paused() ? "timer_paused" : "timer_left", spoken(first.left(now)));
        }
        if (!is("(?<what>cancel|stop|delete|end|remove|turn off|clear|pause|hold|resume|continue|unpause)(?: (?<which>the|my|all|all my|all the|all of my|both|that))? timers?")) return null;
        if (clock.timers().isEmpty()) return Orders.Reply.say("no_timer");
        boolean all = part("which").startsWith("all") || part("which").equals("both"), pause = part("what").matches("pause|hold"), on = part("what").matches("resume|continue|unpause");
        List<Clock.Timer> which = all ? List.copyOf(clock.timers()) : List.of(clock.timers().getFirst());
        for (Clock.Timer timer : which) {
            if (!pause && !on) clock.remove(timer);
            else if (timer.paused() == on) clock.pause(timer, now);
        }
        return Orders.Reply.say(pause ? "timer_paused" : on ? "timer_left" : "timer_gone", spoken(which.getFirst().left(now)));
    }

    private Orders.Reply start(long length, String label) {
        phone.clock.start(length, big(label), phone.clock.chime(), System.currentTimeMillis());
        return label.isEmpty() ? Orders.Reply.say("timer", spoken(length)) : Orders.Reply.say("timer_for", big(label), spoken(length));
    }

    private Orders.@Nullable Reply alarms() {
        Clock clock = phone.clock;
        if (is("(?:set|start|make|create|add)?(?: ?(?:a|an|the|my|another))?(?: new)? ?alarm|(?:show|open|what are)(?: me)?(?: my| the)? alarms")) return open("alarm");
        if (is("(?:set|start|make|create|add|put)?(?: ?(?:me )?(?:a|an|the|my|another))?(?: new)? ?alarm(?: (?:for|at|to))? (?<when>.+)") || is("(?:set|make|create|add)?(?: ?(?:a|an|the|my))? ?(?<when>\\d.*?) alarm") || is("wake me(?: up)?(?: (?:at|by|for))? (?<when>.+)")) {
            Orders.Reply reply = alarm(part("when"));
            if (reply != null) return reply;
        }
        if (is("(?:what|when)(?: time)? is my(?: next| first)? alarm(?: set)?(?: for)?|(?:what alarms do i have|do i have (?:an|any) alarms?)(?: set| on)?")) {
            Clock.Alarm next = clock.alarms().stream().filter(alarm -> alarm.on && !alarm.world).min(java.util.Comparator.comparing(alarm -> alarm.next)).orElse(clock.alarms().stream().filter(alarm -> alarm.on).findFirst().orElse(null));
            return next == null ? Orders.Reply.say("no_alarm") : Orders.Reply.say("alarm_next", clock(next.minute));
        }
        if (!is("(?:cancel|stop|delete|remove|turn off|clear|disable)(?: (?<which>the|my|all|all my|all the|all of my))? alarms?")) return null;
        List<Clock.Alarm> on = clock.alarms().stream().filter(alarm -> alarm.on).toList();
        if (on.isEmpty()) return Orders.Reply.say("no_alarm");
        if (on.size() > 1 && !part("which").startsWith("all")) return open("alarm");
        on.forEach(clock::turn);
        return Orders.Reply.say("alarm_off");
    }

    private Orders.@Nullable Reply alarm(String when) {
        Clock.Alarm alarm = new Clock.Alarm();
        alarm.chime = phone.clock.chime();
        boolean world = when.matches(".*\\b(?:in|by) (?:minecraft|the game|this world|the world|game time)\\b.*|.*minecraft time.*");
        String text = when.replaceAll("\\b(?:in|by) (?:minecraft|the game|this world|the world|game time)\\b|\\bminecraft time\\b", "").strip();
        boolean tomorrow = text.contains("tomorrow");
        if (text.matches(".*\\b(?:every ?day|daily|each day)\\b.*")) alarm.days = Clock.EVERY;
        else if (text.matches(".*\\b(?:weekdays|every weekday|on weekdays)\\b.*")) alarm.days = Clock.WEEKDAYS;
        else if (text.matches(".*\\b(?:weekends|every weekend)\\b.*")) alarm.days = Clock.WEEKENDS;
        else for (int i = 0; i < 7; i++) if (text.contains(DAYS[i])) alarm.days |= 1 << i;
        text = text.replaceAll("\\b(?:every ?day|daily|each day|(?:on |every )?(?:weekdays?|weekends?)|(?:on |every )?(?:mon|tues|wednes|thurs|fri|satur|sun)days?|today|tomorrow|and)\\b", " ").replaceAll("\\s+", " ").strip().replaceFirst("^(?:at|for) ", "");
        long length = length(text.replaceFirst("^in ", ""));
        if (length > 0 && !world && !tomorrow) return start(length, "");
        if (text.matches("(?:the )?(?:sunrise|dawn|sun ?up)|sunset|dusk|sundown")) {
            alarm.world = true;
            alarm.minute = text.matches(".*(?:rise|dawn|up)") ? SUNRISE : SUNSET;
        } else {
            Time time = time(text);
            if (time == null) return null;
            alarm.world = world;
            alarm.minute = tomorrow || alarm.days != 0 || world ? time.minute : time.soon(LocalTime.now());
        }
        if (alarm.world && alarm.days != 0) alarm.days = Clock.EVERY;
        phone.clock.set(alarm, System.currentTimeMillis());
        String repeats = alarm.repeats();
        return alarm.world ? Orders.Reply.say("alarm_world", clock(alarm.minute)) : repeats.isEmpty() ? Orders.Reply.say("alarm", clock(alarm.minute)) : Orders.Reply.say("alarm_repeats", clock(alarm.minute), repeats);
    }

    private Orders.@Nullable Reply watch() {
        if (!is("(?<what>start|begin|run|stop|pause|end|reset|clear|open|show|resume)(?: (?:the|my|a))? stop ?watch")) return null;
        String what = part("what");
        boolean run = what.matches("start|begin|run|resume"), stop = what.matches("stop|pause|end");
        if (run && !phone.clock.runs() || stop && phone.clock.runs()) phone.clock.watch();
        if (what.matches("reset|clear")) phone.clock.reset();
        if (stop) return Orders.Reply.say("watch", spoken(phone.clock.watch(System.currentTimeMillis())));
        return open("stopwatch");
    }

    private Orders.Reply open(String tab) {
        phone.open(App.CLOCK, tab);
        return Orders.Reply.DONE;
    }

    // ---------------------------------------------------------------- the calendar

    /** The day somebody means and what's left of the words, or today's. */
    private record On(@Nullable LocalDate day, String rest) {
        static On of(String text, LocalDate today) {
            LocalDate day = null;
            if (text.matches(".*\\btomorrow\\b.*")) day = today.plusDays(1);
            else if (text.matches(".*\\b(?:today|tonight|this (?:morning|afternoon|evening))\\b.*")) day = today;
            else for (int i = 0; i < 7; i++) {
                if (!text.matches(".*\\b" + DAYS[i] + "\\b.*")) continue;
                int far = Math.floorMod(i - today.getDayOfWeek().ordinal(), 7);
                day = today.plusDays(far == 0 ? 7 : far);
            }
            return new On(day, text.replaceAll("\\b(?:(?:on|for|this|next) )?(?:today|tomorrow|(?:mon|tues|wednes|thurs|fri|satur|sun)day)\\b", " ").replaceAll("\\s+", " ").strip());
        }
    }

    private Orders.@Nullable Reply calendar() {
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        String days = "(?: (?<when>(?:on |for |this )?(?:today|tomorrow|tonight|" + String.join("|", DAYS) + ")))?";
        if (is("(?:what is|what do i have|what have i got|is there anything|show me what is|do i have anything)(?: (?:on|in|planned|going on|coming up))*(?: (?:my|the))?(?: (?:calendar|schedule|agenda))?(?: for)?" + days) && (plain.matches(".*(?:calendar|schedule|agenda|planned|coming up).*") || !part("when").isEmpty() && plain.contains(" i have"))) {
            LocalDate day = On.of(part("when"), today).day;
            if (day == null) day = today;
            LocalDate on = day;
            List<Calendar.One> all = phone.calendar.on(day).stream().filter(one -> one.event().all || !on.equals(today) || one.end().isAfter(now)).toList();
            if (all.isEmpty()) return Orders.Reply.say("no_events");
            Calendar.One first = all.getFirst();
            String what = first.event().name() + ", " + Calendar.when(first, now);
            return all.size() == 1 ? new Orders.Reply(what + ".", null) : Orders.Reply.say("events", all.size(), what);
        }
        if (!is("remind me (?:to |about |that )?(?<what>.+?) (?<when>(?:today|tomorrow|tonight|at|on|this|next|" + String.join("|", DAYS) + ")\\b.*)") && !is("remind me (?<when>(?:today|tomorrow|tonight|at|on|this|" + String.join("|", DAYS) + ")\\b.*?) (?:to|about|that) (?<what>.+)")
            && !is("(?:add|put|schedule|create)(?: an event)?(?: called| for)? (?<what>.+?)(?: (?:to|on|in) (?:my |the )?(?:calendar|schedule))? (?<when>(?:today|tomorrow|tonight|at|on|this|next|" + String.join("|", DAYS) + ")\\b.*)")) {
            return is("(?:make|create|add|new)(?: an?| my)?(?: new)? (?:calendar )?event") ? event() : null;
        }
        String what = part("what").replaceFirst(" (?:to|on|in) (?:my |the )?(?:calendar|schedule)$", "");
        On on = On.of(part("when").replace("tonight", "today night"), today);
        String rest = on.rest.replaceFirst("(?:to|on|in) (?:my |the )?(?:calendar|schedule)$", "").replaceFirst("^night at (.+)$", "$1 at night").replaceFirst("^(?:on|at) ", "").strip();
        Time time = time(rest);
        if (time == null && (!rest.isEmpty() || on.day == null)) return null;
        Calendar.Event event = new Calendar.Event();
        event.title = big(what);
        event.color = phone.calendar.color();
        LocalDate day = on.day == null ? today : on.day;
        if (time == null) {
            event.all = true;
            event.from = event.to = Calendar.minutes(day.atStartOfDay());
        } else {
            int minute = day.equals(today) ? time.soon(now.toLocalTime()) : time.awake();
            LocalDateTime start = day.atTime(minute / 60, minute % 60);
            if (on.day == null && !start.isAfter(now)) start = start.plusDays(1);
            event.from = Calendar.minutes(start);
            event.to = event.from + 60;
        }
        event.alert = 0;
        phone.calendar.set(event);
        return Orders.Reply.say("event", event.name(), Calendar.when(new Calendar.One(event, event.start().toLocalDate()), now));
    }

    private Orders.Reply event() {
        phone.open(App.CALENDAR, "new");
        return Orders.Reply.DONE;
    }

    /** As it was said, with its capitals, and a large one in front. */
    private String big(String what) {
        if (what.isEmpty()) return "";
        int at = said.toLowerCase(java.util.Locale.ROOT).indexOf(what);
        String text = at < 0 ? what : said.substring(at, at + what.length());
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
