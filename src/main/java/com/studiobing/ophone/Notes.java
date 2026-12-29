package com.studiobing.ophone;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Everything that's written in the Notes app. The same in every world. */
final class Notes {
    enum Kind {
        TITLE, HEADING, BODY, BULLET, NUMBER,
        /** On a checklist, before and after it's checked. */
        OPEN, DONE;

        boolean list() {
            return ordinal() >= BULLET.ordinal();
        }
    }

    static final class Line {
        Kind kind;
        String text;

        Line(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }

        Line copy() {
            return new Line(kind, text);
        }
    }

    static final class Note {
        long changed = System.currentTimeMillis();
        /** When it was thrown away, or 0. */
        long deleted;
        boolean pinned;
        List<Line> lines = new ArrayList<>(List.of(new Line(Kind.TITLE, "")));

        String title() {
            for (Line line : lines) if (!line.text.isBlank()) return line.text.strip();
            return Canvas.say("new_note");
        }

        /** What comes after the title. */
        String rest() {
            StringBuilder rest = new StringBuilder();
            boolean title = true;
            for (Line line : lines) {
                if (line.text.isBlank()) continue;
                if (!title && rest.length() < 400) rest.append(rest.isEmpty() ? "" : "\n").append(line.text.strip());
                title = false;
            }
            return rest.toString();
        }

        boolean blank() {
            return lines.stream().allMatch(line -> line.text.isBlank());
        }

        boolean has(String words) {
            String all = String.join("\n", lines.stream().map(line -> line.text).toList()).toLowerCase(Locale.ROOT);
            for (String word : words.toLowerCase(Locale.ROOT).strip().split("\\s+")) if (!all.contains(word)) return false;
            return true;
        }
    }

    private static final class Saved {
        List<Note> notes = new ArrayList<>();
    }

    /** How long a deleted one can still be taken back. */
    private static final long KEPT = TimeUnit.DAYS.toMillis(30);
    private final Path file;
    private final List<Note> all = new ArrayList<>();
    private boolean changed;

    Notes(Path file) {
        this.file = file;
        Saved saved = Kept.read(file, Saved.class);
        if (saved == null || saved.notes == null) return;
        for (Note note : saved.notes) {
            if (note == null || note.lines == null || note.deleted > 0 && System.currentTimeMillis() - note.deleted > KEPT) continue;
            note.lines = new ArrayList<>(note.lines);
            note.lines.removeIf(line -> line == null || line.text == null);
            for (Line line : note.lines) if (line.kind == null) line.kind = Kind.BODY;
            if (!note.blank()) all.add(note);
        }
    }

    void save() {
        if (!changed) return;
        changed = false;
        Saved saved = new Saved();
        for (Note note : all) if (!note.blank()) saved.notes.add(note);
        Kept.write(file, saved);
    }

    Note add() {
        Note note = new Note();
        all.add(note);
        return note;
    }

    void touch(Note note) {
        note.changed = System.currentTimeMillis();
        changed = true;
    }

    void pin(Note note) {
        note.pinned = !note.pinned;
        changed = true;
    }

    /** Can be taken back for a while, but not when there's nothing in it. */
    void delete(Note note) {
        if (note.blank()) all.remove(note);
        else {
            note.deleted = System.currentTimeMillis();
            note.pinned = false;
        }
        changed = true;
    }

    void recover(Note note) {
        note.deleted = 0;
        changed = true;
    }

    void forget(Note note) {
        all.remove(note);
        changed = true;
    }

    /** The pinned ones first, and then by when they were changed. */
    List<Note> shown() {
        return all.stream().filter(note -> note.deleted == 0 && !note.blank()).sorted(Comparator.comparing((Note note) -> !note.pinned).thenComparing(note -> -note.changed)).toList();
    }

    List<Note> deleted() {
        return all.stream().filter(note -> note.deleted > 0).sorted(Comparator.comparing(note -> -note.deleted)).toList();
    }
}
