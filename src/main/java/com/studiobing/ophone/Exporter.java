package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Makes a video out of a montage. Every picture is drawn like on the phone, but one after the other as fast as they can be packed, which is quicker than
 * watching it. It only takes a few milliseconds of each frame of the game, and goes on while the phone's put away.
 */
final class Exporter {
    private static final int RATE = 30;
    /** How much of a frame it may take, in nanoseconds. */
    private static final long BUDGET = 5_000_000;
    private final Phone phone;
    private @Nullable Montage montage;
    private @Nullable Projector projector;
    private @Nullable FilmRecorder recorder;
    private int frame, all;
    private boolean finishing;
    private long worked;
    /** What came out last, and whether it didn't work. */
    @Nullable Path made;
    boolean failed;
    /** When somebody was last watching it work, so a notice isn't needed. */
    long watched;

    Exporter(Phone phone) {
        this.phone = phone;
    }

    boolean works() {
        return montage != null;
    }

    /** Whether it's this one. */
    boolean makes(Montage one) {
        return montage != null && montage.id.equals(one.id);
    }

    /** How much of it is done. */
    float part() {
        return montage == null ? 1 : all == 0 ? 0 : 0.98F * frame / all;
    }

    void start(Montage of) {
        if (works() || of.pieces.isEmpty()) return;
        made = null;
        failed = finishing = false;
        try {
            Montage copy = of.copy();
            recorder = new FilmRecorder(phone.photos.fresh(".mov"), copy.shape.width, copy.shape.height, RATE);
            projector = new Projector(phone);
            montage = copy;
            frame = 0;
            all = Math.max(1, (int) Math.round(copy.seconds() * RATE));
        } catch (IOException e) {
            failed = true;
            OPhone.LOG.warn("oPhone couldn't start to make a video", e);
        }
    }

    void cancel() {
        if (montage == null || finishing) return;
        recorder.forget();
        over();
    }

    private void over() {
        if (projector != null) projector.close();
        montage = null;
        projector = null;
        recorder = null;
        finishing = false;
    }

    /** With every frame of the game, or twenty times a second while the phone isn't drawn. */
    void step() {
        Montage of = montage;
        if (of == null || finishing) return;
        long until = Util.getMeasuringTimeNano() + BUDGET;
        worked = Util.getMeasuringTimeMs();
        while (frame < all && recorder.ready() && !recorder.broken()) {
            double second = (frame + 0.01) / RATE;
            // Every picture has to be the right one, so it waits for that.
            if (!projector.show(of, second, true)) break;
            recorder.easel.draw(c -> projector.draw(c, of, second, Canvas.X, Canvas.Y, Canvas.WIDTH, Easel.high(of.shape.width, of.shape.height)));
            recorder.take(Math.round(frame * 1000F / RATE));
            frame++;
            if (Util.getMeasuringTimeNano() > until) break;
        }
        if (frame >= all || recorder.broken()) finish(of);
    }

    void tick() {
        if (montage != null && Util.getMeasuringTimeMs() - worked > 200) step();
    }

    /** What's known of a clip, by what it's made of: whether all of that is from the game, and who can be seen in it. */
    private Facts.Fact fact(Montage of) {
        Facts.Fact fact = new Facts.Fact();
        fact.made = !of.pieces.isEmpty();
        Map<UUID, Bit.Tag> seen = new LinkedHashMap<>();
        for (Montage.Piece piece : of.pieces) {
            Path from = phone.photos.named(piece.file);
            Facts.Fact known = from == null ? null : phone.photos.facts.of(from);
            fact.made &= known != null && known.game();
            // Everything moves in there, so there's no place to point at.
            if (known != null) for (Bit.Tag one : known.tags()) if (seen.size() < Bit.Tag.MOST) seen.putIfAbsent(one.player(), one.at(-1, -1));
        }
        // What a video sounds like can be in there without its pictures.
        for (Montage.Song song : of.songs) {
            Path from = song.video ? phone.photos.named(song.path) : null;
            if (song.video) fact.made &= from != null && phone.photos.facts.of(from).game();
        }
        fact.seen = new ArrayList<>(seen.values());
        return fact;
    }

    private void finish(Montage of) {
        finishing = true;
        projector.close();
        Mixer mixer = new Mixer(of, phone.photos::named, phone.music.speaker::open);
        recorder.finish((int) Math.round(all * 1000.0 / RATE), mixer, file -> {
            if (file == null) {
                failed = true;
                over();
                return;
            }
            phone.photos.add(file, fact(of), there -> {
                over();
                made = there;
                failed = there == null;
                if (failed) return;
                if (Util.getMeasuringTimeMs() - watched > 500) phone.notices.post(App.CLIPS, "made", of.name, Canvas.say("video_saved"), () -> phone.photo(there));
            });
        });
    }
}
