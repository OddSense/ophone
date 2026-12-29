package com.studiobing.ophone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DownloadTest {
    @Test
    void newerIsBigger() {
        assertTrue(Download.compare(Path.of("159.0.8154.112"), Path.of("99.0.1.1")) > 0);
        assertTrue(Download.compare(Path.of("159.0.8154.112"), Path.of("159.0.8154.99")) > 0);
        assertEquals(0, Download.compare(Path.of("159.0.8154.112"), Path.of("159.0.8154.112")));
    }

    /** The real thing, 200 MB from Google. */
    @Test
    @EnabledIfSystemProperty(named = "download", matches = ".+")
    void getsChrome() throws Exception {
        Path folder = Files.createTempDirectory("ophone-download");
        assertNull(Download.find(folder));
        assertTrue(Download.old(folder));
        // What's left of an older one that works, and of one that never finished.
        for (String version : List.of("100.0.0.1", "999.0.0.1")) Files.createDirectories(folder.resolve("chrome").resolve(version));
        Files.createFile(folder.resolve("chrome/100.0.0.1/done"));
        double[] last = {0};
        long start = System.nanoTime();
        Download.get(folder, done -> {
            assertTrue(done >= last[0] && done <= 1);
            last[0] = done;
        });
        System.out.println("LIVE download took " + (System.nanoTime() - start) / 1_000_000 + " ms");
        assertEquals(1, last[0], 1e-9);
        assertFalse(Download.old(folder));
        Path program = Download.find(folder);
        assertNotNull(program);
        Download.tidy(folder);
        try (var left = Files.list(folder.resolve("chrome"))) {
            assertEquals(1, left.filter(Files::isDirectory).count());
        }
        Chrome chrome = new Chrome(program, folder.resolve("profile"), List.of("--mute-audio"));
        System.out.println("LIVE started Chrome " + chrome.version);
        chrome.close();
        assertFalse(chrome.running());
        // Already there, so this time it's only a question to Google.
        start = System.nanoTime();
        Download.get(folder, done -> {
        });
        System.out.println("LIVE second time took " + (System.nanoTime() - start) / 1_000_000 + " ms");
        var delete = Download.class.getDeclaredMethod("delete", Path.class);
        delete.setAccessible(true);
        delete.invoke(null, folder);
    }
}
