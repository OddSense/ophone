package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Things that have just enough room, or less. */
class WithinTest {
    @Test
    void limits() {
        assertEquals(3, Within.of(5, 1, 3));
        assertEquals(1, Within.of(-5, 1, 3));
        assertEquals(2.5F, Within.of(2.5F, 1, 3));
        assertEquals(4F, Within.of(2F, 4F, 3F), "the least counts");
        assertEquals(4, Within.of(2, 4, 3));
        assertTrue(Float.isNaN(Within.of(Float.NaN, 1, 3)));
    }

    /** The names on a photo that gets smaller and smaller, like in a new post while the emoji open. */
    @Test
    void names() {
        List<Bit.Tag> tags = List.of(tag("Kai", 0.5F, 0.2F), tag("xX_LongPlayer_Xx", 0.02F, 0.4F), tag("WWWWWWWWWWWWWWWW", 0.99F, 0.99F));
        for (float width = 80; width > 1; width -= 0.013F) {
            float x = Canvas.MIDDLE - width / 2, height = width * 4 / 3;
            List<NameTags.Place> places = NameTags.lay(tags, name -> name.length() * 2.6F + 8, x, 30, width, height);
            assertEquals(3, places.size());
            if (width < 12) continue;
            for (NameTags.Place one : places) assertTrue(one.left() >= x + 0.99F && one.left() + one.wide() <= x + width - 0.99F, one + " on " + width);
        }
    }

    private static Bit.Tag tag(String name, float x, float y) {
        return new Bit.Tag(UUID.nameUUIDFromBytes(name.getBytes()), name, x, y);
    }
}
