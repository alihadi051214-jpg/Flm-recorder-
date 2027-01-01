package dev.flm.recorder.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * H.264 MP4 needs an external ffmpeg. If one is configured and runnable it is used;
 * either way a shell script with the exact commands is written next to the video.
 */
public final class Mp4 {
    private Mp4() {}

    public record Outcome(Path file, String note) {}

    public static List<String> command(String ffmpeg, Path in, Path out, int mbps) {
        return List.of(ffmpeg, "-y", "-i", in.toString(), "-c:v", "libx264", "-preset", "veryfast",
                "-b:v", mbps + "M", "-pix_fmt", "yuv420p", "-movflags", "+faststart", out.toString());
    }

    public static Outcome convert(List<Path> parts, ExportSettings s) throws IOException {
        List<String> script = new ArrayList<>();
        script.add("#!/bin/sh");
        script.add("# Run in Termux from this folder:  pkg install ffmpeg && sh <this file>");
        script.add("cd \"$(dirname \"$0\")\"");
        for (Path p : parts) {
            String n = p.getFileName().toString();
            List<String> c = command("ffmpeg", Path.of(n), Path.of(mp4Name(n)), s.bitrateMbps);
            script.add(String.join(" ", c.stream().map(a -> "'" + a.replace("'", "'\\''") + "'").toList()));
        }
        Path first = parts.get(0);
        Files.write(first.resolveSibling(first.getFileName().toString().replaceFirst("\\.avi$", "") + "_to_mp4.sh"), script);

        if (s.ffmpegPath.isBlank()) return new Outcome(null, "AVI written. For H.264 MP4 run the .sh script (Termux).");
        Path firstMp4 = null;
        try {
            for (Path p : parts) {
                Path out = p.resolveSibling(mp4Name(p.getFileName().toString()));
                Path log = p.resolveSibling("ffmpeg.log");
                Process proc = new ProcessBuilder(command(s.ffmpegPath, p, out, s.bitrateMbps))
                        .redirectErrorStream(true).redirectOutput(log.toFile()).start();
                if (!proc.waitFor(2, TimeUnit.HOURS) || proc.exitValue() != 0) {
                    proc.destroyForcibly();
                    return new Outcome(null, "AVI written, but ffmpeg failed. See ffmpeg.log");
                }
                if (firstMp4 == null) firstMp4 = out;
            }
        } catch (IOException e) {
            return new Outcome(null, "AVI written. ffmpeg could not start: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Outcome(null, "AVI written. MP4 conversion interrupted.");
        }
        return new Outcome(firstMp4, "H.264 MP4 written.");
    }

    private static String mp4Name(String avi) { return avi.replaceFirst("\\.avi$", "") + ".mp4"; }
}
