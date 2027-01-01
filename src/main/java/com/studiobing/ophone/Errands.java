package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What Siri can do with reminders. Everything it's asked is already in small letters and with digits, as in {@link Hours}. */
final class Errands {
    private static final Pattern STARTS = Pattern.compile("\\b(?:in|at|on|by|today|tomorrow|tonight|this|next|every|each|daily|when|once|whenever|as soon as|the next time|the day after)\\b"),
        LINKS = Pattern.compile(" (?:to|about|that) ");
    private static final String DAYS = "(?:mon|tues|wednes|thurs|fri|satur|sun)day", GAME = "(?:in|by) (?:minecraft|the game|this world|the world|game time)|minecraft time";
    private static final int EVENING = 18 * 60, NIGHT = 20 * 60, MORNING = 9 * 60, AFTERNOON = 15 * 60;

    /** When or where something should come back. */
    private static final class Plan {
        long due, tick;
        boolean timed, next;
        Calendar.Repeat repeat = Calendar.Repeat.NEVER;
        Reminders.@Nullable Gate gate;
        /** Somewhere that nobody has saved, so there's nothing to wait for. */
        @Nullable String lost;
    }

    private final Phone phone;
    private String said = "";

    Errands(Phone phone) {
        this.phone = phone;
    }

    Orders.@Nullable Reply answer(String said, String plain) {
        this.said = said;
        String text = plain.replaceFirst("^(?:set|create|add|make|new|give me)(?: me)?(?: an?| another| the)?(?: new)? reminders?(?: (?:to|for|about|that))? ", "remind me to ")
            .replaceFirst("^don't let me forget (?:to |about )?", "remind me to ").replaceFirst("^(?:remind me|i need a reminder) (?=(?:to|about|that|of)\\b)", "remind me ");
        if (text.startsWith("remind me ")) return remind(text.substring(10));
        Matcher add = Pattern.compile("^(?:add|put) (.+) (?:to|on|in) (?:my |the )?(?:(.+?) )?(?:list|reminders)$").matcher(text);
        if (add.matches()) return add(add.group(1), add.group(2));
        if (text.matches("(?:what|which|show|read|tell|list|check|do i have|are there|how many)\\b.*\\b(?:reminders|to do list|to do)\\b.*") || text.matches("what (?:do i|should i|have i got to) (?:have to |need to )?do(?: today| next| now)?")) return list();
        Matcher gone = Pattern.compile("^(?:delete|remove|cancel) (?:the |my )?(?:reminder (?:to|about|for) (.+)|(.+?) (?:reminder|from (?:my|the) (?:.+ )?(?:list|reminders)))$").matcher(text);
        if (gone.matches()) {
            Reminders.Reminder one = one(gone.group(1) == null ? gone.group(2) : gone.group(1));
            if (one == null) return Orders.Reply.say("no_reminder");
            return new Orders.Reply(Canvas.say("siri.delete_reminder", one.title), () -> phone.reminders.remove(one));
        }
        Matcher done = Pattern.compile("^(?:(?:mark|set) (?:the |my )?(.+?)(?: reminder)? as (?:done|complete|completed|finished)|(?:check off|cross off|complete) (?:the |my )?(.+?)(?: reminder)?(?: (?:on|from|in) (?:my|the) (?:.+ )?(?:list|reminders))?)$").matcher(text);
        if (!done.matches()) return null;
        Reminders.Reminder one = one(done.group(1) == null ? done.group(2) : done.group(1));
        if (one == null) return Orders.Reply.say("no_reminder");
        phone.reminders.complete(one);
        return Orders.Reply.say("reminder_done", one.title);
    }

    // ---------------------------------------------------------------- a new one

    private Orders.@Nullable Reply remind(String text) {
        Matcher first = Pattern.compile("^(?:to|about|that|of) ").matcher(text);
        LocalDateTime now = LocalDateTime.now();
        if (first.find()) {
            String rest = text.substring(first.end());
            // The first words that make sense as a time or a place up to the end are that, and what's before them is what it's about.
            Matcher at = STARTS.matcher(rest);
            while (at.find()) {
                Plan plan = at.start() == 0 ? null : plan(rest.substring(at.start()), now);
                if (plan != null) return keep(rest.substring(0, at.start()).strip(), plan, now);
            }
            return keep(rest, new Plan(), now);
        }
        Matcher link = LINKS.matcher(text);
        while (link.find()) {
            Plan plan = plan(text.substring(0, link.start()), now);
            if (plan != null) return keep(text.substring(link.end()), plan, now);
        }
        // Without a word in front of it, it still has to have a time, or it could be anything.
        Matcher at = STARTS.matcher(text);
        while (at.find()) {
            Plan plan = at.start() == 0 ? null : plan(text.substring(at.start()), now);
            if (plan != null) return keep(text.substring(0, at.start()).strip(), plan, now);
        }
        return null;
    }

    private Orders.Reply keep(String what, Plan plan, LocalDateTime now) {
        if (plan.lost != null) return plan.lost.isEmpty() ? Orders.Reply.say("no_home") : Orders.Reply.say("no_place", Hours.big(plan.lost, said));
        Reminders.Reminder one = new Reminders.Reminder();
        one.title = Hours.big(what, said);
        one.pile = phone.reminders.piles().getFirst().id;
        one.due = plan.due;
        one.timed = plan.timed;
        one.tick = plan.tick;
        one.repeat = plan.repeat;
        one.gate = plan.gate;
        one.next = plan.next;
        if (one.tick > 0 || one.gate != null || one.next) phone.reminders.bind(one);
        phone.reminders.set(one);
        if (one.gate != null) return Orders.Reply.say(one.gate.leaves ? "reminder_leave" : "reminder_arrive", one.title, one.gate.name());
        if (one.next) return Orders.Reply.say("reminder_next", one.title);
        String when = phone.reminders.when(one, Calendar.minutes(now)), often = one.repeat == Calendar.Repeat.NEVER ? "" : one.repeat.title();
        if (when.isEmpty()) return Orders.Reply.say("reminder", one.title);
        return often.isEmpty() ? Orders.Reply.say("reminder_time", one.title, when) : Orders.Reply.say("reminder_often", one.title, when, often);
    }

    private Orders.@Nullable Reply add(String what, @Nullable String name) {
        Reminders.Pile pile = phone.reminders.piles().getFirst();
        if (name != null && !name.matches("to do|reminders?")) {
            List<String> names = phone.reminders.piles().stream().map(one -> one.name).toList();
            // "My grocery list" is the one called Groceries.
            String close = Orders.closest(name, names, 0.7F);
            if (close == null) close = Orders.closest(name.endsWith("y") ? name.substring(0, name.length() - 1) + "ies" : name + "s", names, 0.7F);
            if (close == null) return null;
            for (Reminders.Pile one : phone.reminders.piles()) if (one.name.equals(close)) pile = one;
        }
        Reminders.Reminder one = new Reminders.Reminder();
        one.title = Hours.big(what, said);
        one.pile = pile.id;
        phone.reminders.set(one);
        return Orders.Reply.say("reminder_in", one.title, pile.name);
    }

    // ---------------------------------------------------------------- when and where

    private @Nullable Plan plan(String text, LocalDateTime now) {
        Plan plan = place(text);
        return plan == null ? time(text, now) : plan;
    }

    private @Nullable Plan place(String text) {
        String when = "(?:when(?:ever)?|once|as soon as|the next time|next time) ", i = "i(?:'m| am| have|'ve)? ?";
        Plan plan = new Plan();
        if (text.matches("(?:the )?next time (?:i(?:'m| am)? )?(?:here|on|online|(?:in|on|play|join|playing|open|enter|visit|log in(?: to)?|come back(?: to)?|get on)(?: (?:here|(?:in |on )?(?:this|the) (?:world|server|game)|again|minecraft))?)")) {
            if (phone.reminders.world() == null) return null;
            plan.next = true;
            return plan;
        }
        Matcher leave = Pattern.compile("^" + when + i + "(?:leave|leaving|left|go away from|get out of|out of) (.+)$").matcher(text),
            come = Pattern.compile("^" + when + i + "(?:get|got|getting|come|coming|arrive|arrived|arriving|return|returned|back|go|reach|reached|at|near|in|home$|there$)(?: (?:back|to|at|in|near)\\b)* ?(.*)$").matcher(text);
        boolean leaves = leave.matches();
        if (!leaves && !come.matches()) return null;
        if (phone.reminders.world() == null) return null;
        String name = (leaves ? leave.group(1) : come.group(1)).replaceFirst("^(?:the|my|our) ", "");
        plan.gate = new Reminders.Gate();
        plan.gate.leaves = leaves;
        String known = Orders.closest(name.isEmpty() ? "home" : name, phone.places.all().stream().map(Places.Place::name).toList(), 0.7F);
        if (known != null) for (Places.Place one : phone.places.all()) if (one.name().equals(known)) plan.gate.place = one;
        if (plan.gate.place != null) return plan;
        if (name.matches("here|this place|this area|this spot")) plan.gate.place = here();
        else if (name.matches("(?:|home|bed|house|base)(?: again)?")) {
            plan.gate.home = true;
            if (phone.reminders.bed() == null) plan.lost = "";
        } else plan.lost = name;
        return plan.gate.place == null && plan.lost == null && !plan.gate.home ? null : plan;
    }

    private static Places.@Nullable Place here() {
        Places.Place here = ReminderTray.current();
        return here == null ? null : new Places.Place(here.at(), here.world(), here.x(), here.z(), here.y());
    }

    private @Nullable Plan time(String text, LocalDateTime now) {
        Plan plan = new Plan();
        LocalDate today = now.toLocalDate();
        if (text.startsWith("in ")) {
            long length = Hours.length(text.substring(3));
            if (length > 0) {
                // Up to the next full minute, so it's never less than what somebody has asked for.
                plan.due = Calendar.minutes(now.plusNanos(length * 1_000_000 + 59_999_000_000L));
                plan.timed = true;
                return plan;
            }
            Matcher far = Pattern.compile("^in (\\d{1,3}|a|an|a couple of) (day|week|month|year)s?$").matcher(text);
            if (far.matches()) {
                int many = far.group(1).startsWith("a couple") ? 2 : far.group(1).startsWith("a") ? 1 : Integer.parseInt(far.group(1));
                LocalDate day = switch (far.group(2)) {
                    case "day" -> today.plusDays(many);
                    case "week" -> today.plusWeeks(many);
                    case "month" -> today.plusMonths(many);
                    default -> today.plusYears(many);
                };
                plan.due = Calendar.minutes(day.atStartOfDay());
                return plan;
            }
        }
        boolean world = text.matches(".*\\b(?:" + GAME + "|sunrise|sun ?up|dawn|sunset|sundown|dusk)\\b.*");
        String rest = text.replaceAll("\\b(?:" + GAME + ")\\b", " ");
        LocalDate day = null;
        Matcher often = Pattern.compile("\\b(?:every|each) (other week|2 weeks|day|morning|afternoon|evening|night|weekday|week|month|year|" + DAYS + ")\\b|\\bdaily\\b").matcher(rest);
        String part = "";
        if (often.find()) {
            String each = often.group(1) == null ? "day" : often.group(1);
            plan.repeat = switch (each) {
                case "weekday" -> Calendar.Repeat.WEEKDAYS;
                case "week" -> Calendar.Repeat.WEEKLY;
                case "other week", "2 weeks" -> Calendar.Repeat.BIWEEKLY;
                case "month" -> Calendar.Repeat.MONTHLY;
                case "year" -> Calendar.Repeat.YEARLY;
                case "day", "morning", "afternoon", "evening", "night" -> Calendar.Repeat.DAILY;
                default -> Calendar.Repeat.WEEKLY;
            };
            if (each.matches("morning|afternoon|evening|night")) part = each;
            rest = (rest.substring(0, often.start()) + " " + (each.matches(DAYS) ? each : "") + " " + rest.substring(often.end())).strip();
        }
        if (rest.matches(".*\\bthe day after tomorrow\\b.*")) {
            day = today.plusDays(2);
            rest = rest.replace("the day after tomorrow", " ");
        }
        Matcher ahead = Pattern.compile("\\b(?:this weekend|next week(?:end)?|next month)\\b").matcher(rest);
        if (ahead.find()) {
            day = switch (ahead.group()) {
                case "this weekend" -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
                case "next week" -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
                case "next weekend" -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.next(DayOfWeek.SATURDAY));
                default -> today.plusMonths(1).withDayOfMonth(1);
            };
            rest = rest.replace(ahead.group(), " ");
        }
        Matcher when = Pattern.compile("\\b(?:in the |this |at )?(morning|afternoon|evening|tonight|night)\\b").matcher(rest);
        // "At 8 in the morning" is one time, which is read as a whole below.
        if (part.isEmpty() && when.find() && Hours.time(clean(Hours.On.of(rest, today).rest())) == null) {
            part = when.group(1);
            if (day == null && !rest.matches(".*\\b(?:tomorrow|" + DAYS + ")\\b.*")) day = today;
            rest = rest.substring(0, when.start()) + " " + rest.substring(when.end());
        }
        Hours.On on = Hours.On.of(rest, today);
        if (on.day() != null) day = on.day();
        rest = clean(on.rest());
        if (world) {
            if (phone.reminders.world() == null || day != null && !day.equals(today)) return null;
            Hours.Time time = rest.matches("(?:the )?(?:sunrise|sun ?up|dawn)") ? new Hours.Time(AlarmTray.TIMES[0], true) : rest.matches("(?:the )?(?:sunset|sundown|dusk)") ? new Hours.Time(AlarmTray.TIMES[2], true) : Hours.time(rest);
            if (time == null) return null;
            if (plan.repeat != Calendar.Repeat.NEVER) plan.repeat = Calendar.Repeat.DAILY;
            plan.tick = phone.reminders.next(time.minute());
            return plan;
        }
        Hours.Time time = rest.isEmpty() ? null : Hours.time(rest);
        if (time == null && !rest.isEmpty()) return null;
        if (time == null && !part.isEmpty()) time = new Hours.Time(switch (part) {
            case "morning" -> MORNING;
            case "afternoon" -> AFTERNOON;
            case "evening" -> EVENING;
            default -> NIGHT;
        }, true);
        else if (time != null && !time.sure() && !part.isEmpty()) time = new Hours.Time(time.minute() % (12 * 60) + (part.equals("morning") ? 0 : 12 * 60), true);
        if (time == null && day == null && plan.repeat == Calendar.Repeat.NEVER) return null;
        if (day == null) day = today;
        if (time == null) {
            plan.due = Calendar.minutes(day.atStartOfDay());
            return plan;
        }
        int minute = day.equals(today) ? time.soon(now.toLocalTime()) : time.awake();
        LocalDateTime at = day.atTime(minute / 60, minute % 60);
        if (!at.isAfter(now) && on.day() == null) at = at.plusDays(1);
        plan.due = Calendar.minutes(at);
        plan.timed = true;
        return plan;
    }

    private static String clean(String text) {
        return text.replaceAll("\\s+", " ").strip().replaceFirst("^(?:at|on|by|for|around) ", "").replaceFirst("^(?:at|on|by)$", "").strip();
    }

    // ---------------------------------------------------------------- the ones that are there

    private Orders.Reply list() {
        List<Reminders.Reminder> today = phone.reminders.in(Reminders.Smart.TODAY), all = today.isEmpty() ? phone.reminders.in(Reminders.Smart.ALL) : today;
        if (all.isEmpty()) return Orders.Reply.say("no_reminders");
        String names = String.join(", ", all.stream().limit(4).map(one -> one.title).toList());
        return all.size() == 1 ? Orders.Reply.say("one_reminder", names) : Orders.Reply.say("reminders", all.size(), names);
    }

    private Reminders.@Nullable Reminder one(String what) {
        List<Reminders.Reminder> all = phone.reminders.in(Reminders.Smart.ALL);
        String name = Orders.closest(what, all.stream().map(one -> one.title).toList(), 0.7F);
        for (Reminders.Reminder one : all) if (one.title.equals(name)) return one;
        return null;
    }
}
