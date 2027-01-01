package dev.flm.recorder.client;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** config/flmrecorder.properties, plus the output folders under the game directory. */
public final class Config {
    public int captureFps = 20;      // 20 or 30
    public int captureHeight = 360;  // 240, 360 or 480
    public int jpegPercent = 80;
    public String ffmpegPath = "";
    private final Path file;
    public final Path recordings, videos;

    public Config(Path gameDir) {
        file = gameDir.resolve("config").resolve("flmrecorder.properties");
        recordings = gameDir.resolve("flmrecorder").resolve("recordings");
        videos = gameDir.resolve("flmrecorder").resolve("videos");
        try {
            Files.createDirectories(recordings);
            Files.createDirectories(videos);
            if (Files.exists(file)) {
                Properties p = new Properties();
                try (Reader in = Files.newBufferedReader(file)) {
                    p.load(in);
                }
                captureFps = number(p, "captureFps", captureFps, 20, 30);
                captureHeight = number(p, "captureHeight", captureHeight, 240, 480);
                jpegPercent = number(p, "jpegPercent", jpegPercent, 40, 95);
                ffmpegPath = p.getProperty("ffmpegPath", "").trim();
            } else {
                save();
            }
        } catch (IOException e) {
            FlmClient.LOG.warn("Could not load FLM Recorder settings", e);
        }
    }

    private static int number(Properties p, String key, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(key, "" + fallback).trim())));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public void save() {
        Properties p = new Properties();
        p.setProperty("captureFps", "" + captureFps);
        p.setProperty("captureHeight", "" + captureHeight);
        p.setProperty("jpegPercent", "" + jpegPercent);
        p.setProperty("ffmpegPath", ffmpegPath);
        try {
            Files.createDirectories(file.getParent());
            try (Writer out = Files.newBufferedWriter(file)) {
                p.store(out, "FLM Recorder");
            }
        } catch (IOException e) {
            FlmClient.LOG.warn("Could not save FLM Recorder settings", e);
        }
    }
}
