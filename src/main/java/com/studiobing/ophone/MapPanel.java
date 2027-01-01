package com.studiobing.ophone;

/** What's on the map's sheet. There's always one on it, and the ones it was opened from wait behind it. */
abstract class MapPanel {
    final MapsPage page;
    final Phone phone;
    final MapSheet sheet;
    final Page.Scroll scroll = new Page.Scroll();
    /** Which of its heights it's at. */
    int stop;

    MapPanel(MapsPage page) {
        this.page = page;
        phone = page.phone;
        sheet = page.sheet;
    }

    /** How high the sheet can be with this on it, from the lowest to the highest. */
    abstract float[] stops();

    /** Everything's measured as if the sheet was as wide as the glass, and it's made smaller together with the sheet. */
    abstract void draw(Canvas c);

    /** Whether it's gone once it's pulled all the way down. */
    boolean closes() {
        return true;
    }

    void closed() {
    }

    Guides guides() {
        return phone.places.guides;
    }
}
