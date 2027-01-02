package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/** The keys on the sides of every model are part of it, and don't hang next to it in the air. */
class KeysTest {
    @Test
    void straight() {
        for (Handset what : Handset.values()) {
            for (boolean open : what.folds() ? new boolean[]{false, true} : new boolean[]{false}) {
                Handset.Size size = what.size(open);
                for (Handset.Key key : what.keys(open)) {
                    boolean top = key.edge() == Handset.Edge.TOP;
                    float first = top ? size.left() + (open || what.folds() ? size.hinge() : size.corner()) : size.top() + size.corner(), last = top ? size.left() + size.wide() - size.corner() : size.top() + size.high() - size.corner();
                    assertTrue(key.from() >= first - 0.01F && key.from() + key.length() <= last + 0.01F, what + (open ? " open " : " ") + key + " from " + first + " to " + last);
                }
            }
        }
    }

    /** From behind and close up, where the gaps were. */
    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void pictures() throws Exception {
        Shots shots = new Shots("keys");
        Turntable table = new Turntable();
        int wide = 420, high = 560;
        BufferedImage all = new BufferedImage(6 * wide, 4 * high, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = all.createGraphics();
        g.setColor(new java.awt.Color(0xE9E9EF));
        g.fillRect(0, 0, all.getWidth(), all.getHeight());
        Handset[] models = Handset.values();
        for (int i = 0; i < 2 * models.length; i++) {
            Handset what = models[i % models.length];
            // The keys for the sound from behind, and then the one that locks it from above.
            boolean above = i >= models.length;
            table.draw(2 * wide, 2 * high, above ? 200 : 150, above ? -38 : 8, 0, above ? 1.1F : 1.3F, new Wear(what, Finish.SPACE_BLACK, false), 0, false, null);
            g.drawImage(Studio.read(table.picture()).getScaledInstance(wide, high, java.awt.Image.SCALE_AREA_AVERAGING), i % 6 * wide, i / 6 * high, null);
        }
        g.dispose();
        Studio.save(all, new File(System.getProperty("pictures"), "keys.png"));
        table.close();
        shots.close();
    }
}
