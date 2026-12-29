package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Everything the calculator can convert, with what the game counts in next to what everybody else does. A block is a meter, and a second has 20 ticks. */
final class Units {
    enum Group {
        ITEMS(Canvas.Mark.LAYERS), LENGTH(Canvas.Mark.EXPAND), TIME(Canvas.Mark.CLOCK), SPEED(Canvas.Mark.SPEED), TEMPERATURE(Canvas.Mark.THERMOMETER), WEIGHT(Canvas.Mark.DUMBBELL),
        AREA(Canvas.Mark.GRID), VOLUME(Canvas.Mark.DROP), DATA(Canvas.Mark.FOLDER);

        final Canvas.Mark mark;
        final List<Unit> units = new ArrayList<>();

        Group(Canvas.Mark mark) {
            this.mark = mark;
        }

        String title() {
            return Canvas.say("units." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** @param one how much one of it is of what the group is counted in, after adding what's before its zero */
    record Unit(String key, String symbol, Group group, BigDecimal one, BigDecimal zero) {
        String title() {
            return Canvas.say("unit." + key);
        }
    }

    private static final List<Unit> ALL = new ArrayList<>();

    static {
        add(Group.ITEMS, "items", "", "1", "stacks", "", "64", "small_stacks", "", "16", "chests", "", "1728", "double_chests", "", "3456", "shulker_boxes", "", "1728");
        add(Group.LENGTH, "blocks", "", "1", "chunks", "", "16", "nether_blocks", "", "8", "regions", "", "512", "millimeters", "mm", "0.001", "centimeters", "cm", "0.01", "meters", "m", "1", "kilometers", "km", "1000",
            "inches", "in", "0.0254", "feet", "ft", "0.3048", "yards", "yd", "0.9144", "miles", "mi", "1609.344", "nautical_miles", "nmi", "1852", "light_years", "ly", "9460730472580800");
        add(Group.TIME, "ticks", "", "0.05", "redstone_ticks", "", "0.1", "minecraft_days", "", "1200", "milliseconds", "ms", "0.001", "seconds", "s", "1", "minutes", "min", "60", "hours", "hr", "3600", "days", "", "86400",
            "weeks", "", "604800", "months", "", "2629746", "years", "", "31556952");
        add(Group.SPEED, "blocks_second", "", "1", "blocks_tick", "", "20", "meters_second", "m/s", "1", "kilometers_hour", "km/h", "1/3.6", "miles_hour", "mph", "0.44704", "feet_second", "ft/s", "0.3048", "knots", "kn", "1852/3600");
        add(Group.TEMPERATURE, "celsius", "°C", "1", "fahrenheit", "°F", "5/9", "kelvin", "K", "1");
        add(Group.WEIGHT, "milligrams", "mg", "0.000001", "grams", "g", "0.001", "kilograms", "kg", "1", "metric_tons", "t", "1000", "ounces", "oz", "0.028349523125", "pounds", "lb", "0.45359237", "stones", "st", "6.35029318", "us_tons", "tn", "907.18474");
        add(Group.AREA, "square_blocks", "", "1", "chunk_areas", "", "256", "square_centimeters", "cm²", "0.0001", "square_meters", "m²", "1", "hectares", "ha", "10000", "square_kilometers", "km²", "1000000", "square_inches", "in²", "0.00064516",
            "square_feet", "ft²", "0.09290304", "square_yards", "yd²", "0.83612736", "acres", "ac", "4046.8564224", "square_miles", "mi²", "2589988.110336");
        add(Group.VOLUME, "buckets", "", "1000", "bottles", "", "1000/3", "milliliters", "mL", "0.001", "liters", "L", "1", "cubic_meters", "m³", "1000", "teaspoons", "tsp", "0.00492892159375", "tablespoons", "tbsp", "0.01478676478125",
            "fluid_ounces", "fl oz", "0.0295735295625", "cups", "cup", "0.2365882365", "pints", "pt", "0.473176473", "quarts", "qt", "0.946352946", "gallons", "gal", "3.785411784");
        add(Group.DATA, "bits", "", "0.125", "bytes", "B", "1", "kilobytes", "KB", "1000", "megabytes", "MB", "1000000", "gigabytes", "GB", "1000000000", "terabytes", "TB", "1000000000000");
    }

    private Units() {
    }

    /** Three words for each: its key, its symbol, and how much it is, which can be a fraction. */
    private static void add(Group group, String... words) {
        for (int i = 0; i < words.length; i += 3) {
            String[] parts = words[i + 2].split("/");
            BigDecimal one = new BigDecimal(parts[0]);
            if (parts.length > 1) one = one.divide(new BigDecimal(parts[1]), Formula.EXACT);
            String zero = switch (words[i]) {
                case "celsius" -> "273.15";
                case "fahrenheit" -> "459.67";
                default -> "0";
            };
            Unit unit = new Unit(words[i], words[i + 1], group, one, new BigDecimal(zero));
            group.units.add(unit);
            ALL.add(unit);
        }
    }

    static Unit of(@Nullable String key, String otherwise) {
        for (Unit unit : ALL) if (unit.key.equals(key)) return unit;
        for (Unit unit : ALL) if (unit.key.equals(otherwise)) return unit;
        return ALL.getFirst();
    }

    static BigDecimal convert(BigDecimal value, Unit from, Unit to) {
        return value.add(from.zero).multiply(from.one, Formula.EXACT).divide(to.one, Formula.EXACT).subtract(to.zero, Formula.EXACT).round(new java.math.MathContext(30)).stripTrailingZeros();
    }

    /** What somebody most likely wants it in. */
    static Unit partner(Unit of) {
        String key = switch (of.key) {
            case "items" -> "stacks";
            case "ticks", "minutes" -> "seconds";
            case "seconds" -> "ticks";
            case "celsius" -> "fahrenheit";
            case "fahrenheit", "kelvin" -> "celsius";
            case "centimeters" -> "inches";
            case "kilometers" -> "miles";
            case "miles" -> "kilometers";
            case "kilograms" -> "pounds";
            case "kilometers_hour" -> "miles_hour";
            case "miles_hour" -> "kilometers_hour";
            default -> "";
        };
        Unit first = of.group.units.getFirst();
        return !key.isEmpty() ? of(key, key) : first != of ? first : of.group.units.get(1);
    }
}
