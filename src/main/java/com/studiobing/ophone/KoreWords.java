package com.studiobing.ophone;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The list of words and how they sound, and the numbers that Kore knows the sounds by. It's searched as it is in the file, so it takes no more room than that. */
final class KoreWords {
    /** The sounds and their numbers, as Kore learned them. */
    private static final String SOUNDS = ";:,.!?—…\"()“” \u0303ʣʥʦʨᵝꭧAIOQSTWYᵊabcdefhijklmnopqrstuvwxyzɑɐɒæβɔɕçɖðʤəɚɛɜɟɡɥɨɪʝɯɰŋɳɲɴøɸθœɹɾɻʁɽʂʃʈʧʊʋʌɣɤχʎʒʔˈˌːʰʲ↓→↗↘ᵻ";
    private static final int[] NUMBERS = {1, 2, 3, 4, 5, 6, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 31, 33, 35, 36, 39, 41, 42, 43, 44, 45, 46, 47, 48, 50, 51, 52, 53, 54, 55, 56, 57, 58, 59, 60, 61, 62, 63, 64,
        65, 66, 67, 68, 69, 70, 71, 72, 75, 76, 77, 78, 80, 81, 82, 83, 85, 86, 87, 90, 92, 99, 101, 102, 103, 110, 111, 112, 113, 114, 115, 116, 118, 119, 120, 123, 125, 126, 128, 129, 130, 131, 132, 133,
        135, 136, 138, 139, 140, 142, 143, 147, 148, 156, 157, 158, 162, 164, 169, 171, 172, 173, 177};
    /** Longer than this, Kore gets lost. */
    static final int MOST = 500;
    private final byte[] all;

    KoreWords(Path file) throws IOException {
        all = Files.readAllBytes(file);
    }

    /** How it sounds, or null. */
    @Nullable String find(String word) {
        byte[] what = word.getBytes(StandardCharsets.UTF_8);
        int low = 0, high = all.length;
        while (low < high) {
            int middle = low + high >>> 1;
            while (middle > low && all[middle - 1] != '\n') middle--;
            int gap = middle;
            while (all[gap] != '\t') gap++;
            int end = gap;
            while (all[end] != '\n') end++;
            int compared = Arrays.compareUnsigned(all, middle, gap, what, 0, what.length);
            if (compared == 0) return new String(all, gap + 1, end - gap - 1, StandardCharsets.UTF_8);
            if (compared < 0) low = end + 1;
            else high = middle;
        }
        return null;
    }

    /** What Kore reads instead of the sounds. Something it doesn't know is left out, which can only be a sign. */
    static byte[] numbers(String sounds) {
        byte[] found = new byte[Math.min(MOST, sounds.length())];
        int count = 0;
        for (int i = 0; i < sounds.length() && count < found.length; i++) {
            int at = SOUNDS.indexOf(sounds.charAt(i));
            if (at >= 0) found[count++] = (byte) NUMBERS[at];
        }
        return Arrays.copyOf(found, count);
    }

    /** Puts the downloaded lists together, sorted. The last one counts more. */
    static void write(List<Path> lists, Path to) throws IOException {
        Map<String, String> words = new TreeMap<>((a, b) -> Arrays.compareUnsigned(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8)));
        for (Path list : lists)
            try (JsonReader in = new JsonReader(Files.newBufferedReader(list))) {
                in.beginObject();
                while (in.hasNext()) {
                    String word = in.nextName(), sounds = sounds(in);
                    if (sounds != null && !sounds.isEmpty()) words.put(word, sounds);
                }
            }
        try (OutputStream out = new java.io.BufferedOutputStream(Files.newOutputStream(to))) {
            for (Map.Entry<String, String> one : words.entrySet()) out.write((one.getKey() + "\t" + one.getValue() + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Some words sound another way when they do something. How they mostly sound is enough here. */
    private static @Nullable String sounds(JsonReader in) throws IOException {
        if (in.peek() == JsonToken.STRING) return in.nextString();
        String found = null;
        in.beginObject();
        while (in.hasNext()) {
            String kind = in.nextName();
            if (in.peek() == JsonToken.NULL) in.nextNull();
            else if (kind.equals("DEFAULT")) found = in.nextString();
            else in.nextString();
        }
        in.endObject();
        return found;
    }
}
