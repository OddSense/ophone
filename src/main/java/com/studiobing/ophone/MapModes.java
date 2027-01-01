package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

/** How the map looks: as light as it is outside, or always by day or by night, and with or without names. */
final class MapModes extends MapPanel {
    enum Light {
        OUTSIDE(Canvas.Mark.MAP, null), DAY(Canvas.Mark.SUN, 0F), NIGHT(Canvas.Mark.MOON, 1F);

        final Canvas.Mark mark;
        /** From 0 to 1, or null for whatever it is right now. */
        final @Nullable Float dark;

        Light(Canvas.Mark mark, @Nullable Float dark) {
            this.mark = mark;
            this.dark = dark;
        }

        String title() {
            return Canvas.say("maps.mode." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    private static final float HIGH = 50.4F, TILE = 17;

    MapModes(MapsPage page) {
        super(page);
    }

    @Override
    float[] stops() {
        return new float[]{MapSheet.fits(HIGH)};
    }

    @Override
    void draw(Canvas c) {
        MapSheet s = sheet;
        float line = s.top + 7.2F, size = 0.4F;
        c.boldCentered(Canvas.say("maps.modes"), s.left + s.wide / 2, line - 3.5F * size, size, s.ink());
        s.round(c, Canvas.Mark.CROSS, s.left + s.wide - 6.6F, line, 3.5F, () -> sheet.close(this));
        var player = MinecraftClient.getInstance().player;
        double px = player == null ? 0 : player.getX(), down = player == null ? 0 : MapsPage.down(player);
        Light[] all = Light.values();
        float gap = 1.8F, wide = (s.wide - 2 * MapSheet.IN - (all.length - 1) * gap) / all.length, x = s.left + MapSheet.IN, y = s.top + 13.6F;
        for (Light light : all) {
            boolean on = phone.look().mapLight == light;
            if (on) c.box(x - 0.7F, y - 0.7F, wide + 1.4F, TILE + 1.4F, 4.3F, s.link());
            float night = light.dark == null ? MapsPage.darkness() : light.dark;
            MapsPage.map(c, phone.atlas, x, y, wide, TILE, 3.7F, px, down, 0.55F, night);
            // Half of each, as it has both.
            if (light == Light.OUTSIDE) c.disc(x + wide / 2, y + TILE / 2, 3.2F, 0x66000000);
            if (light == Light.OUTSIDE) c.mark(Canvas.Mark.HALF, x + wide / 2 - 2, y + TILE / 2 - 2, 4, Canvas.WHITE);
            boolean lit = s.tap(c, x - gap / 2, y - 1, wide + gap, TILE + 7, () -> {
                phone.look().mapLight = light;
                phone.settings.changed();
            });
            if (lit) c.box(x, y, wide, TILE, 3.7F, 0x1FFFFFFF);
            c.boldCentered(c.boldFit(light.title(), 0.29F, wide + 1), x + wide / 2, y + TILE + 3.6F - 3.5F * 0.29F, 0.29F, on ? s.link() : s.ink());
            x += wide + gap;
        }
        y += TILE + 7;
        float high = 9.6F, left = s.left + MapSheet.IN, room = s.wide - 2 * MapSheet.IN;
        s.card(c, left, y, room, high, 4.8F, s.card());
        s.tap(c, left, y, room, high, () -> {
            phone.look().mapNames = !phone.look().mapNames;
            phone.settings.changed();
        });
        c.firm(Canvas.say("maps.names"), left + 3.6F, y + high / 2 - 3.5F * 0.34F, 0.34F, s.ink());
        c.toggle(left + room - 15.4F, y + high / 2 - 4, phone.look().mapNames);
    }
}
