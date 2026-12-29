package com.studiobing.ophone;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Everything the phone says has words, so nobody ever reads something like ophone.my_contact. */
class WordsTest {
    @Test
    void said() throws Exception {
        Path project = Path.of("").toAbsolutePath();
        while (!Files.isDirectory(project.resolve("src/main/java"))) project = project.getParent();
        Set<String> words = JsonParser.parseString(Files.readString(project.resolve("src/main/resources/assets/ophone/lang/en_us.json"))).getAsJsonObject().keySet();
        // Only whole ones. What's put together from two parts ends in a dot or a line.
        Pattern said = Pattern.compile("Canvas\\.say\\(\"([a-z0-9_.]*[a-z0-9])\"[,)]");
        Set<String> missing = new TreeSet<>();
        int count = 0;
        try (var files = Files.walk(project.resolve("src/main/java"))) {
            for (Path file : files.filter(one -> one.toString().endsWith(".java")).toList()) {
                var found = said.matcher(Files.readString(file));
                while (found.find()) {
                    count++;
                    if (!words.contains("ophone." + found.group(1))) missing.add(file.getFileName() + ": " + found.group(1));
                }
            }
        }
        assertTrue(count > 200, "only " + count);
        assertEquals(Set.of(), missing);
    }
}
