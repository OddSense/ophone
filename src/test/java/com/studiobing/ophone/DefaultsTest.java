package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the phone looks like for somebody who has just installed the mod. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class DefaultsTest {
    @Test
    void firstLook() throws Exception {
        Shots shots = new Shots("defaults");
        shots.wide = 780;
        shots.across = 3;
        Phone phone = shots.phone;
        shots.finger.lock();
        shots.finger.pause(300);
        shots.take("Lock Screen");
        PictureTest.set(phone, Phone.class, "locked", false);
        shots.finger.pause(300);
        shots.take("Home Screen");
        shots.finger.drag(Canvas.MIDDLE + 26, 120, Canvas.MIDDLE - 26, 120, 0);
        shots.finger.pause(700);
        shots.take("Second Page");
        shots.save();
        // Everything that isn't from the App Store has a place, and no page is empty.
        Layout layout = phone.home.layout();
        for (App app : App.values()) assertEquals(!app.extra(), layout.with(app) != null, app + "");
        for (var page : layout.pages) assertTrue(!page.isEmpty(), "an empty page");
        shots.close();
    }
}
