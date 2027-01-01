package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** One of the player's lock screens, with everything that belongs to it. */
final class Poster {
    /** As the settings know it, or null for the usual one. */
    @Nullable String wallpaper;
    LockLine line = LockLine.DATE;
    Dial dial = new Dial();
    /** How that was kept before. */
    private @Nullable Integer font, color;
    List<LockWidget> widgets = new ArrayList<>();
    /** The two buttons at the bottom. Null is an empty place. */
    @Nullable Control left = Control.FLASHLIGHT, right = Control.CAMERA;
    /** Whether the wallpaper moves behind the clock. */
    boolean deep;
    /** Whether it comes with Focus, and goes with it. */
    boolean focus;

    Poster copy() {
        Poster other = new Poster();
        other.wallpaper = wallpaper;
        other.line = line;
        other.dial = dial.copy();
        other.widgets = new ArrayList<>(widgets);
        other.left = left;
        other.right = right;
        other.deep = deep;
        other.focus = focus;
        return other;
    }

    /** The file can be from another version or changed by hand. */
    Poster mended() {
        if (line == null) line = LockLine.DATE;
        dial = font != null ? Dial.before(font, color) : dial == null ? new Dial() : dial.mended();
        font = color = null;
        widgets = widgets == null ? new ArrayList<>() : LockWidget.fitting(widgets);
        if (left != null && !left.key()) left = null;
        if (right != null && !right.key()) right = null;
        return this;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Poster o && Objects.equals(wallpaper, o.wallpaper) && line == o.line && dial.equals(o.dial) && widgets.equals(o.widgets) && left == o.left && right == o.right
            && deep == o.deep && focus == o.focus;
    }

    @Override
    public int hashCode() {
        return Objects.hash(wallpaper, line, dial, widgets, left, right, deep, focus);
    }
}
