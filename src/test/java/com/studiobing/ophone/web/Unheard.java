package com.studiobing.ophone.web;

import com.google.gson.JsonObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** For tests with calls in them: a browser with beeps instead of a microphone, which plays nothing out loud and asks nobody on the internet. */
public final class Unheard {
    private Unheard() {
    }

    public static Web web(Path folder, Web.Memory memory) throws Exception {
        Files.createDirectories(folder);
        if (!Files.exists(folder.resolve("chrome"))) Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Web web = new Web(folder, memory, TelephoneTest.MADE_UP);
        web.servers = List.of();
        return web;
    }

    /** Asks the page that's open for something, as words. */
    public static String run(Web web, String code) {
        return ChromeTest.js(ChromeTest.tab(web), "String(" + code + ")").getAsString();
    }

    public static JsonObject facts(Object talking) throws Exception {
        var phone = talking.getClass().getDeclaredField("phone");
        phone.setAccessible(true);
        return ((Telephone) phone.get(talking)).facts();
    }
}
