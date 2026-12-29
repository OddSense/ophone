package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Changing the controls, all with one finger: hold, move, pull at a corner, take away, and add. */
class ControlsTest {
    private Phone phone;
    private Finger finger;

    private List<Control> order() {
        return phone.look().controls.stream().map(tile -> tile.what).toList();
    }

    /** Where one of them is: its left and upper edge, and how large it is. */
    private float[] box(Control what) {
        List<Look.Tile> tiles = phone.look().controls;
        int at = order().indexOf(what);
        int[] place = Controls.places(tiles).get(at);
        return new float[]{Controls.LEFT + place[0] * Controls.STEP, Controls.TOP + place[1] * Controls.STEP, tiles.get(at).wide * Controls.STEP - Controls.GAP, tiles.get(at).high * Controls.STEP - Controls.GAP};
    }

    private float[] middle(Control what) {
        float[] box = box(what);
        return new float[]{box[0] + box[2] / 2, box[1] + box[3] / 2};
    }

    @Test
    void change() throws Exception {
        Shots shots = new Shots("controls");
        phone = shots.phone;
        finger = shots.finger;
        Controls controls = phone.shade.controls;
        finger.drag(68, 8, 66, 90, 0);
        finger.pause(600);
        assertEquals(Shade.Over.CONTROLS, phone.shade.over);
        shots.take("as it is");

        // Held and let go without moving, on a control and next to all of them: it can be changed from then on.
        boolean lit = phone.look().flashlight;
        float[] at = middle(Control.FLASHLIGHT);
        finger.press(at[0], at[1]);
        finger.pause(600);
        assertTrue(controls.editing());
        finger.release(at[0], at[1]);
        finger.pause(400);
        assertTrue(controls.editing(), "letting go doesn't end it");
        assertEquals(lit, phone.look().flashlight, "and presses nothing");
        assertEquals(Shade.Over.CONTROLS, phone.shade.over);
        shots.take("held and let go");
        // A click on one, or between two, does nothing. Far from all of them ends it.
        finger.click(at[0], at[1]);
        finger.click(at[0] + Controls.UNIT / 2 + Controls.GAP / 2, at[1]);
        assertTrue(controls.editing());
        finger.click(Canvas.MIDDLE, Canvas.Y + 12);
        assertFalse(controls.editing());
        assertEquals(Shade.Over.CONTROLS, phone.shade.over);
        finger.press(Canvas.MIDDLE, Canvas.Y + 12);
        finger.pause(600);
        finger.release(Canvas.MIDDLE, Canvas.Y + 12);
        assertTrue(controls.editing(), "also where there's nothing");
        finger.click(Canvas.MIDDLE, Canvas.Y + 12);
        assertFalse(controls.editing());

        // Held and moved right away, without letting go in between.
        List<Control> before = order();
        float[] to = middle(Control.CONNECTIONS);
        finger.press(at[0], at[1]);
        finger.pause(600);
        int changes = 0;
        List<Control> last = order();
        for (int i = 0; i < 40; i++) {
            finger.move(at[0] + (to[0] - at[0]) * i / 40, at[1] + (to[1] - at[1]) * i / 40, at[0] + (to[0] - at[0]) * (i + 1) / 40, at[1] + (to[1] - at[1]) * (i + 1) / 40, 1);
            finger.pause(20);
            if (i == 20) shots.take("on its way");
            if (!order().equals(last)) changes++;
            last = order();
        }
        // Resting there, everything stays as it is.
        finger.pause(700);
        assertEquals(last, order(), "nothing goes back and forth");
        System.out.println("LIVE the others made room " + changes + " times on a way past " + before.indexOf(Control.FLASHLIGHT) + " of them");
        assertTrue(changes >= 1 && changes <= 12, changes + " changes");
        shots.take("above the first");
        finger.release(to[0], to[1]);
        finger.pause(400);
        assertTrue(controls.editing());
        assertTrue(order().indexOf(Control.FLASHLIGHT) < 2, order().toString());
        assertEquals(before.size(), order().size());

        // Pulled at its corner it gets wider, and back again.
        float[] box = box(Control.FLASHLIGHT);
        float right = box[0] + box[2], below = box[1] + box[3];
        Look.Tile tile = phone.look().controls.get(order().indexOf(Control.FLASHLIGHT));
        assertEquals(1, tile.wide);
        finger.press(right - 1, below - 1);
        finger.move(right - 1, below - 1, right + 4, below - 1, 4);
        assertEquals(1, tile.wide, "not far enough");
        finger.move(right + 4, below - 1, right + 14, below - 1, 6);
        assertEquals(2, tile.wide);
        shots.take("wider");
        finger.release(right + 14, below - 1);
        finger.pause(300);
        box = box(Control.FLASHLIGHT);
        right = box[0] + box[2];
        below = box[1] + box[3];
        finger.drag(right - 1, below - 1, right - 14, below - 1, 60);
        assertEquals(1, tile.wide);
        assertTrue(controls.editing());

        // Away, and another one in.
        int count = order().size();
        box = box(Control.FLASHLIGHT);
        finger.click(box[0] + 1, box[1] + 1);
        assertEquals(count - 1, order().size());
        assertFalse(order().contains(Control.FLASHLIGHT));
        shots.take("away");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 10.5F);
        finger.pause(500);
        shots.take("everything there is");
        finger.click(Canvas.X + 4 + (Canvas.WIDTH - 8) / 8F, Canvas.Y + 22 + 13 + 8);
        finger.pause(500);
        assertEquals(count, order().size());
        assertTrue(controls.editing());
        finger.click(Canvas.X + 9.4F, Canvas.Y + 6.7F);
        assertFalse(controls.editing());
        finger.pause(300);
        shots.take("done");
        shots.close();
    }
}
