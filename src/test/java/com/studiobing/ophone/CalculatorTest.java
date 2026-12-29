package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The three kinds of the calculator by hand. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class CalculatorTest {
    private static final float LEFT = Canvas.MIDDLE - 1.5F * 17.1F, LAST = Canvas.BOTTOM - 17;

    private Shots shots;

    private Sums sums() throws Exception {
        var sums = CalculatorPage.class.getDeclaredField("sums");
        sums.setAccessible(true);
        return (Sums) sums.get(shots.phone.page());
    }

    private Converter converter() throws Exception {
        var converter = CalculatorPage.class.getDeclaredField("converter");
        converter.setAccessible(true);
        return (Converter) converter.get(shots.phone.page());
    }

    /** One of the small keys. */
    private void small(int column, int row) throws Exception {
        shots.finger.click(Canvas.MIDDLE - 33.4 + (column + 0.5) * 66.8 / 6, ScienceKeys.FIRST + row * ScienceKeys.DOWN);
    }

    private void flat(int column, int row) throws Exception {
        shots.finger.click(LEFT + column * 17.1F, 101 + row * 10.35F);
    }

    /** From the menu on the last key. */
    private void mode(int which, float key) throws Exception {
        shots.finger.click(LEFT, key);
        shots.finger.pause(200);
        shots.finger.click(LEFT + 10, key - 7.8F - 39 + 1.5F + 11.4F * (which + 0.5F));
        shots.finger.pause(200);
    }

    @Test
    void byHand() throws Exception {
        shots = new Shots("calculator");
        Finger finger = shots.finger;
        finger.icon(App.CALCULATOR);
        assertEquals(App.CALCULATOR, finger.app());
        finger.pause(400);
        for (char one : "1234*5.6".toCharArray()) finger.screen.charTyped(new net.minecraft.client.input.CharInput(one, 0));
        shots.take("basic");
        // Takes one away, and everything when it's held.
        finger.click(LEFT, LAST - 64);
        assertEquals("1,234×5.", sums().shown());
        finger.pull(LEFT, LAST - 64, LEFT, LAST - 64);
        finger.pause(600);
        finger.release(LEFT, LAST - 64);
        assertTrue(sums().empty());
        finger.click(LEFT, LAST);
        finger.pause(200);
        shots.take("menu");
        finger.click(LEFT + 10, LAST - 7.8F - 39 + 1.5F + 11.4F * 1.5F);
        finger.pause(200);
        shots.take("scientific");
        shots.large("scientific");

        // 2 + sin(30)² with the keys: 2 + 3 0 sin x² =
        flat(1, 3);
        flat(3, 3);
        flat(2, 3);
        flat(1, 4);
        small(1, 3);
        small(1, 1);
        assertEquals("2+sin(30)" + Script.RAISE + "2" + Script.END, sums().shown());
        shots.take("a sine");
        flat(3, 4);
        assertEquals("2.25", sums().shown());
        shots.take("result");
        shots.large("result");
        small(3, 0);
        // A root and a logarithm, which want a second number.
        flat(1, 1);
        small(3, 2);
        shots.take("which root");
        flat(2, 3);
        flat(3, 4);
        assertEquals("2", sums().shown());
        small(0, 1);
        shots.take("2nd");
        shots.large("second");
        flat(1, 1);
        small(4, 2);
        flat(1, 3);
        shots.take("logarithm");
        flat(3, 4);
        assertEquals("3", sums().shown());
        small(5, 0);
        assertEquals("2.25", sums().shown());
        small(5, 4);
        assertTrue(sums().radians);
        ScienceTest.press(sums(), "= 2 ^ 10 * ( 3 + pi ) / 100 log + 5 ex + 7 !");
        shots.take("a long one");
        ScienceTest.press(sums(), "=");
        shots.take("and its result");

        // Units: 1 item is 0.015625 stacks.
        mode(2, 101 + 4 * 10.35F);
        shots.take("convert");
        assertEquals("0.015625", converter().shown());
        for (char one : "728".toCharArray()) finger.screen.charTyped(new net.minecraft.client.input.CharInput(one, 0));
        assertEquals("27", converter().shown());
        shots.take("1728 items");
        shots.large("convert");
        finger.click(Canvas.RIGHT - 12, Canvas.TOP + 12 + 19.5F + 15);
        finger.pause(500);
        shots.take("units");
        shots.large("units");
        finger.click(Canvas.X + 4 + 64 / 9F * 2.5F, Tray.LIST + 3);
        finger.pause(200);
        shots.take("time");
        finger.click(30, Tray.LIST + 10.5F + 8.6F + 5);
        finger.pause(500);
        assertEquals("seconds", converter().unit(0));
        assertEquals("ticks", converter().unit(1));
        assertEquals("34,560", converter().shown());
        // The other one can be put in too.
        finger.click(Canvas.RIGHT - 12, Canvas.TOP + 12 + 19.5F + 6);
        assertEquals("1,728", converter().shown());
        shots.take("the other way");
        finger.line();
        finger.icon(App.CALCULATOR);
        assertFalse(converter().shows());
        shots.close();
    }

    @Test
    void units() {
        assertEquals("212", Sums.write(Units.convert(new BigDecimal(100), Units.of("celsius", ""), Units.of("fahrenheit", ""))));
        assertEquals("-40", Sums.write(Units.convert(new BigDecimal(-40), Units.of("fahrenheit", ""), Units.of("celsius", ""))));
        assertEquals("0", Sums.write(Units.convert(new BigDecimal("-273.15"), Units.of("celsius", ""), Units.of("kelvin", ""))));
        assertEquals("100", Sums.write(Units.convert(new BigDecimal("27.7777777777777777777777777777777777777"), Units.of("meters_second", ""), Units.of("kilometers_hour", ""))));
        assertEquals("3", Sums.write(Units.convert(BigDecimal.ONE, Units.of("buckets", ""), Units.of("bottles", ""))));
        assertEquals("24,000", Sums.write(Units.convert(BigDecimal.ONE, Units.of("minecraft_days", ""), Units.of("ticks", ""))));
        assertEquals("5,280", Sums.write(Units.convert(BigDecimal.ONE, Units.of("miles", ""), Units.of("feet", ""))));
        for (Units.Group group : Units.Group.values()) for (Units.Unit unit : group.units) {
            assertTrue(Units.partner(unit) != unit && Units.partner(unit).group() == group, unit.key());
            BigDecimal there = Units.convert(new BigDecimal(7), unit, Units.partner(unit));
            assertEquals("7", Sums.write(Units.convert(there, Units.partner(unit), unit)), unit.key());
        }
    }
}
