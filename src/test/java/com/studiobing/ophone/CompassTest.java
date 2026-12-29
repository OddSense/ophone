package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Compass app, looking around. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class CompassTest {
    @Test
    void around() throws Exception {
        Shots shots = new Shots("compass");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        var player = MinecraftClient.getInstance().player;
        phone.places.add(new Places.Place("Trading Hall", Atlas.name(MinecraftClient.getInstance().world), -210, 340));
        finger.icon(App.COMPASS);
        assertEquals(App.COMPASS, finger.app());
        finger.pause(500);
        shots.take("compass");
        shots.large("whole");
        // Straight to the north.
        player.setYaw(180);
        player.setPitch(0);
        player.lastYaw = 180;
        player.lastPitch = 0;
        finger.pause(700);
        shots.take("north");
        // Keeps a direction, and turns away from it.
        finger.click(Canvas.MIDDLE, 57);
        player.setYaw(230);
        player.lastYaw = 230;
        finger.pause(700);
        shots.take("a kept direction");
        finger.click(Canvas.MIDDLE, 57);
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 14);
        finger.pause(200);
        shots.take("waypoints");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 19 - 5 - 11.4 * 2.5 + 1.5);
        finger.pause(300);
        shots.take("the way there");
        shots.large("way");
        assertTrue(phone.page().night());
        assertEquals("The Nether", CompassPage.dimension("minecraft:the_nether"));
        assertEquals("Twilight Forest", CompassPage.dimension("twilightforest:twilight_forest"));
        shots.close();
    }
}
