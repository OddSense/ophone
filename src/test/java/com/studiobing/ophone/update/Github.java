package com.studiobing.ophone.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A made-up GitHub on this computer, and a made-up folder with mods. */
public final class Github implements AutoCloseable {
    private final HttpServer server;
    public final Path mods, memory;
    public final Path jar;
    public volatile byte[] file = new byte[0];
    public volatile JsonObject said;
    public volatile int code = 200;
    /** How long each piece of the file takes, in milliseconds. */
    public volatile int slow;
    public final AtomicInteger asked = new AtomicInteger(), loaded = new AtomicInteger();

    public Github(String version) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/latest", exchange -> {
            asked.incrementAndGet();
            byte[] answer = (said == null ? "{}" : said.toString()).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code, answer.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(answer);
            }
        });
        server.createContext("/download/", exchange -> {
            loaded.incrementAndGet();
            exchange.sendResponseHeaders(200, file.length);
            try (OutputStream out = exchange.getResponseBody()) {
                for (int at = 0; at < file.length; at += 4096) {
                    out.write(file, at, Math.min(4096, file.length - at));
                    out.flush();
                    if (slow > 0) Thread.sleep(slow);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        Path folder = Files.createTempDirectory("ophone-update");
        mods = Files.createDirectories(folder.resolve("mods"));
        memory = folder.resolve("config/update.json");
        jar = Files.write(mods.resolve("ophone-" + version + ".jar"), jar(version, "{\"fabricloader\":\">=0.16\"}", 1000));
        Files.write(mods.resolve("other-1.0.jar"), new byte[]{1});
    }

    public String at(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    /** A mod with nothing but its name in it, and something that makes it larger. */
    public static byte[] jar(String version, String depends, int size) throws IOException {
        ByteArrayOutputStream to = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(to)) {
            zip.putNextEntry(new ZipEntry("fabric.mod.json"));
            zip.write(("{\"schemaVersion\":1,\"id\":\"ophone\",\"version\":\"" + version + "\",\"depends\":" + depends + "}").getBytes(StandardCharsets.UTF_8));
            zip.setMethod(ZipOutputStream.DEFLATED);
            zip.putNextEntry(new ZipEntry("something"));
            byte[] some = new byte[size];
            new java.util.Random(1).nextBytes(some);
            zip.write(some);
        }
        return to.toByteArray();
    }

    /** What GitHub answers about a release with this file. */
    public JsonObject release(String version, byte[] file, String notes) {
        this.file = file;
        JsonObject asset = new JsonObject(), all = new JsonObject();
        asset.addProperty("name", "ophone-" + version + ".jar");
        asset.addProperty("size", file.length);
        asset.addProperty("digest", "sha256:" + sum(file));
        asset.addProperty("browser_download_url", at("/download/v" + version + "/ophone-" + version + ".jar"));
        JsonArray assets = new JsonArray();
        assets.add(asset);
        all.addProperty("tag_name", "v" + version);
        all.addProperty("draft", false);
        all.addProperty("prerelease", false);
        all.addProperty("body", notes);
        all.add("assets", assets);
        return said = all;
    }

    static String sum(byte[] file) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Updater updater(String version) {
        Map<String, String> versions = Map.of("minecraft", "1.21.11", "fabricloader", "0.19.2", "java", "21", "fabric-api", "0.141.4+1.21.11");
        return new Updater(new Updater.Installed(version, jar, versions::get), memory, at("/latest"), at("/download/"));
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
