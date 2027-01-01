package com.studiobing.ophone;

/** On the way somewhere: where to, how far it still is, and the way to stop. */
final class MapGoing extends MapPanel {
    private static final float HIGH = 15.4F;

    MapGoing(MapsPage page) {
        super(page);
    }

    @Override
    float[] stops() {
        return new float[]{MapSheet.fits(HIGH)};
    }

    @Override
    boolean closes() {
        return false;
    }

    @Override
    void draw(Canvas c) {
        Places.Place target = phone.places.target();
        if (target == null) return;
        MapSheet s = sheet;
        float line = s.top + HIGH / 2 + 0.5F, wide = 17, right = s.left + s.wide - MapSheet.IN - 1, x = s.left + 4;
        String far = page.far(target), time = page.time(target);
        s.tap(c, s.left, s.top, s.wide - wide - 5, HIGH, () -> page.look(target));
        MapSign.of(phone, target).disc(c, x + 3.4F, line, 3.4F);
        float words = x + 9, room = right - wide - 2 - words, size = 0.38F;
        c.bold(c.boldFit(target.name(), size, room), words, line - 3.9F, size, s.ink());
        c.firm(c.fit(time.isEmpty() ? Canvas.say("another_world") : time + "  " + far, 0.3F, room), words, line + 0.9F, 0.3F, s.soft());
        boolean lit = s.tap(c, right - wide, line - 4, wide, 8, () -> phone.places.go(null));
        c.box(right - wide, line - 4, wide, 8, 4, lit ? 0xFFFF6A60 : 0xFFFF3B30);
        c.boldCentered(c.boldFit(Canvas.say("end"), 0.38F, wide - 3), right - wide / 2, line - 3.5F * 0.38F, 0.38F, Canvas.WHITE);
    }
}
