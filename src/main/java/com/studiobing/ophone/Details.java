package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** What's known about a photo, on a sheet from below: when it was taken, with which camera, and where. */
final class Details {
    static final float HIGH = 92;
    private static final DateTimeFormatter FULL = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy", Locale.ENGLISH);
    private final Phone phone;
    /** Looking at the file every time would be slow. */
    private @Nullable Path measured;
    private long size;

    Details(Phone phone) {
        this.phone = phone;
    }

    float top(float part) {
        return Canvas.BOTTOM - HIGH * part;
    }

    void draw(Canvas c, Path photo, float part) {
        if (!photo.equals(measured)) {
            measured = photo;
            try {
                size = Files.size(photo);
            } catch (IOException e) {
                size = 0;
            }
        }
        Facts.Fact fact = phone.photos.facts.of(photo);
        float x = Canvas.X + 4, wide = Canvas.WIDTH - 8, right = x + wide, y = top(part);
        c.box(Canvas.X, y, Canvas.WIDTH, HIGH + 12, 8, Canvas.isDark() ? 0xFF1C1C1E : 0xFFF2F2F7);
        c.box(Canvas.MIDDLE - 5, y + 2, 10, 1, 0.5F, Canvas.FAINT);
        var when = phone.photos.when(photo);
        c.bold(c.boldFit(when.format(FULL), 0.36F, wide - 18), x + 1, y + 6, 0.36F, Canvas.INK);
        c.right(when.format(Canvas.HOUR), right - 1, y + 6, 0.36F, Canvas.SOFT);
        String name = photo.getFileName().toString();
        c.text(c.fit(name, 0.34F, wide - 2), x + 1, y + 11, 0.34F, Canvas.SOFT);

        // Which camera, and how large it is.
        int card = Canvas.isDark() ? 0xFF2C2C2E : 0xFFFFFFFF;
        y += 16;
        c.box(x, y, wide, 21, 4.4F, card);
        String camera = fact.screen ? Canvas.say(fact.length > 0 ? "control.record" : "screenshot") : fact.imported ? Canvas.say("imported") : fact.width == 0 ? Canvas.say("app.photos") : Canvas.say(fact.selfie ? "front_camera" : "back_camera");
        c.bold(camera, x + 3.4F, y + 2.6F, 0.4F, Canvas.INK);
        c.boldRight(name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT).replace("JPEG", "JPG"), right - 3.4F, y + 2.8F, 0.33F, Canvas.SOFT);
        c.rect(x, y + 7.4F, wide, 0.2F, Canvas.LINE);
        String lens = fact.screen || fact.imported || fact.width == 0 ? "" : (fact.zoom < 1 ? "." + Math.round(fact.zoom * 10) : String.format(Locale.ROOT, "%.1f", fact.zoom).replace(".0", "")) + "x";
        String measure = (fact.width > 0 ? fact.width + " x " + fact.height + "    " : "") + Viewer.megabytes(size) + (lens.isEmpty() ? "" : "    " + lens);
        c.text(c.fit(measure, 0.38F, wide - 7), x + 3.4F, y + 9.6F, 0.38F, Canvas.INK);
        String more = fact.length > 0 ? Grid.time(fact.length / 1000.0, false) + "    " + (fact.slow != null ? fact.slow.rate() : 30) + " FPS" : fact.edit != null ? Canvas.say("edited") : "";
        if (fact.portrait != null) more = Portrait.label((fact.edit != null && fact.edit.portrait != null ? fact.edit.portrait : fact.portrait.style()).f()) + (more.isEmpty() ? "" : "    " + more);
        if (fact.around > 0) more = Math.round(fact.around) + "°" + (more.isEmpty() ? "" : "    " + more);
        if (more.isEmpty() && !fact.with.isEmpty()) more = String.join(", ", fact.with);
        c.text(c.fit(more.isEmpty() ? Canvas.say("not_edited") : more, 0.38F, wide - 7), x + 3.4F, y + 14.8F, 0.38F, Canvas.SOFT);

        // Where it was, as far as the map knows it.
        y += 24;
        if (!fact.placed()) {
            c.box(x, y, wide, 12, 4.4F, card);
            c.text(Canvas.say("no_place"), x + 3.4F, y + 6 - 3.5F * 0.4F, 0.4F, Canvas.SOFT);
            return;
        }
        float high = 41;
        c.box(x, y, wide, high, 4.4F, card);
        var world = MinecraftClient.getInstance().world;
        boolean here = world != null && world.getRegistryKey() != null && world.getRegistryKey().getValue().toString().equals(fact.dimension);
        float map = high - 11;
        if (here) MapsPage.map(c, phone.atlas, x, y, wide, map, 4.4F, fact.x + 0.5, phone.atlas.show(fact.x, fact.z) + 0.5, 0.6F);
        else c.box(x, y, wide, map, 4.4F, Canvas.GRAY);
        c.disc(x + wide / 2, y + map / 2, 4.4F, 0x33000000);
        c.disc(x + wide / 2, y + map / 2 - 0.3F, 4, Canvas.WHITE);
        Photos.Shown small = phone.photos.small(photo);
        if (small != null) PhotosPage.picture(c, small, x + wide / 2 - 3.4F, y + map / 2 - 3.7F, 6.8F, 6.8F, 3.4F);
        c.bold(c.boldFit(fact.place(), 0.4F, wide - 34), x + 3.4F, y + map + 2, 0.4F, Canvas.INK);
        c.text(fact.world(), x + 3.4F, y + map + 6.4F, 0.33F, Canvas.SOFT);
        c.right(fact.x + "  " + fact.y + "  " + fact.z, right - 3.4F, y + map + 4, 0.36F, Canvas.SOFT);
    }
}
