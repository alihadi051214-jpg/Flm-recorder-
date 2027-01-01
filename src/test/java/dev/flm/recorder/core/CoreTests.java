package dev.flm.recorder.core;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Plain-Java tests, no framework needed: see README "Running the tests". */
public final class CoreTests {
    private static int passed, failed;

    interface Body { void run() throws Exception; }

    private static void test(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("PASS  " + name);
        } catch (Throwable e) {
            failed++;
            System.out.println("FAIL  " + name + ": " + e);
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    /** Textured world seen by a camera panned by (panX, panY). */
    static Frame scene(int w, int h, double panX, double panY) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double wx = x + panX, wy = y + panY;
                int r = (int) (128 + 100 * Math.sin(wx / 11.0) * Math.cos(wy / 17.0));
                int g = (int) (128 + 100 * Math.sin((wx + wy) / 23.0));
                int b = (int) (128 + 100 * Math.cos(wx / 7.0 - wy / 13.0));
                px[y * w + x] = r << 16 | g << 8 | b;
            }
        }
        return new Frame(w, h, px);
    }

    static double psnr(int[] a, int[] b, int w, int h, int margin) {
        double se = 0;
        long n = 0;
        for (int y = margin; y < h - margin; y++) {
            for (int x = margin; x < w - margin; x++) {
                for (int s = 0; s <= 16; s += 8) {
                    int d = (a[y * w + x] >> s & 255) - (b[y * w + x] >> s & 255);
                    se += d * d;
                    n++;
                }
            }
        }
        return se == 0 ? 99 : 10 * Math.log10(255.0 * 255.0 * n / se);
    }

    static Path record(Path dir, int w, int h, int fps, int frames, double pxPerFrame) throws IOException {
        Path f = dir.resolve("test.flmr");
        try (RecordingWriter out = new RecordingWriter(f, fps, "test wörld")) {
            for (int i = 0; i < frames; i++) {
                long t = i * 1_000_000_000L / fps;
                out.pose(new Pose(t, i * 0.1, 64, 0, i * 2f, 0, 70));
                out.frame(t, JpegCodec.encode(scene(w, h, i * pxPerFrame, 0), 0.92f));
            }
        }
        return f;
    }

    static boolean ffmpegAvailable() {
        try {
            return new ProcessBuilder("ffmpeg", "-version").redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start().waitFor() == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = args.length > 0 ? Files.createDirectories(Path.of(args[0])) : Files.createTempDirectory("flm");

        test("recording round trip keeps frames, poses, times and world name", () -> {
            try (Recording r = Recording.open(record(dir, 160, 90, 20, 10, 3))) {
                check(r.frameCount() == 10, "frames " + r.frameCount());
                check(r.poses().size() == 10, "poses");
                check(r.world().equals("test wörld"), "world " + r.world());
                check(r.captureFps() == 20, "fps");
                check(r.durationNanos() == 500_000_000L, "duration " + r.durationNanos());
                check(r.indexAt(r.time(4) + 1) == 4, "indexAt");
                check(psnr(r.frame(3).rgb(), scene(160, 90, 9, 0).rgb(), 160, 90, 0) > 30, "image quality");
            }
        });

        test("truncated recording (killed game) still opens", () -> {
            Path f = record(dir, 160, 90, 20, 10, 3);
            try (RandomAccessFile raf = new RandomAccessFile(f.toFile(), "rw")) {
                raf.setLength(raf.length() - 100);
            }
            try (Recording r = Recording.open(f)) {
                check(r.frameCount() == 9, "frames " + r.frameCount());
            }
        });

        test("non-recording file is rejected", () -> {
            Path f = Files.write(dir.resolve("junk.flmr"), new byte[64]);
            try {
                Recording.open(f).close();
                check(false, "opened junk");
            } catch (IOException expected) { }
        });

        test("pose track turns the short way round and cuts on teleport", () -> {
            PoseTrack t = new PoseTrack(List.of(
                    new Pose(0, 0, 0, 0, 170, 0, 70), new Pose(100, 0, 0, 0, -170, 0, 70),
                    new Pose(200, 500, 0, 0, -170, 0, 70)));
            check(Math.abs(Math.abs(t.at(50).yaw()) - 180) < 0.01, "yaw " + t.at(50).yaw());
            check(t.at(140).x() == 0 && t.at(160).x() == 500, "teleport swept");
        });

        test("smoothing reduces camera shake", () -> {
            Random random = new Random(1);
            List<Pose> poses = new ArrayList<>();
            for (int i = 0; i < 200; i++)
                poses.add(new Pose(i * 16_000_000L, 0, 0, 0, (float) random.nextGaussian(), 0, 70));
            PoseTrack t = new PoseTrack(poses);
            double raw = 0, smooth = 0;
            for (int i = 20; i < 180; i++) {
                raw += Math.pow(t.at(i * 16_000_000L).yaw(), 2);
                smooth += Math.pow(t.smoothed(i * 16_000_000L, 1).yaw(), 2);
            }
            check(smooth < raw / 4, "raw " + raw + " smooth " + smooth);
        });

        test("motion estimation recovers a known 12 px pan", () -> {
            Frame a = scene(320, 176, 0, 0), b = scene(320, 176, 12, 0);
            Interpolator.Motion m = Interpolator.estimate(a, b, 0, 0);
            check(Math.abs(m.dx(10, 5) + 12) <= 1 && Math.abs(m.dy(10, 5)) <= 1, m.dx(10, 5) + "," + m.dy(10, 5));
            check(!m.sceneCut(), "false scene cut");
        });

        test("interpolation beats frame duplication and blending", () -> {
            Frame a = scene(320, 180, 0, 0), b = scene(320, 180, 12, 4), truth = scene(320, 180, 6, 2);
            int[] out = new int[320 * 180], blend = new int[320 * 180];
            Interpolator.render(a, b, Interpolator.estimate(a, b, -12, -4), 0.5f, out);
            for (int i = 0; i < blend.length; i++) blend[i] = Interpolator.mix(a.rgb()[i], b.rgb()[i], 128);
            double mc = psnr(out, truth.rgb(), 320, 180, 20);
            double dup = psnr(a.rgb(), truth.rgb(), 320, 180, 20);
            double mix = psnr(blend, truth.rgb(), 320, 180, 20);
            System.out.printf("      PSNR dB on synthetic pan: motion %.1f, blend %.1f, duplicate %.1f%n", mc, mix, dup);
            check(mc > mix + 6 && mc > dup + 6, "not enough better");
        });

        test("scene cut is detected and not blended", () -> {
            Random random = new Random(2);
            int[] noise = new int[320 * 180];
            for (int i = 0; i < noise.length; i++) noise[i] = random.nextInt(1 << 24);
            Frame a = scene(320, 180, 0, 0), b = new Frame(320, 180, noise);
            Interpolator.Motion m = Interpolator.estimate(a, b, 0, 0);
            int[] out = new int[320 * 180];
            Interpolator.render(a, b, m, 0.25f, out);
            check(m.sceneCut() && java.util.Arrays.equals(out, a.rgb()), "blended across a cut");
        });

        test("resize letterboxes without stretching", () -> {
            int[] white = new int[100 * 100];
            java.util.Arrays.fill(white, 0xFFFFFF);
            int[] out = new int[200 * 100];
            Images.resize(new Frame(100, 100, white), 200, 100, 1, 0, 0, out);
            check(out[0] == 0 && out[100 * 50 + 100] == 0xFFFFFF, "letterbox");
        });

        test("AVI splits into parts when too large", () -> {
            byte[] jpeg = JpegCodec.encode(scene(64, 64, 0, 0), 0.9f);
            try (AviWriter w = new AviWriter(dir.resolve("split.avi"), 64, 64, 30, 20_000)) {
                for (int i = 0; i < 40; i++) w.write(jpeg);
                check(w.parts().size() > 1, "no split");
            }
        });

        for (int fps : new int[] {30, 60, 120}) {
            test("export 20 fps recording to 720p " + fps + " fps", () -> {
                try (Recording r = Recording.open(record(dir, 320, 180, 20, 20, 6))) {
                    ExportSettings s = new ExportSettings();
                    s.fps = fps;
                    long start = System.nanoTime();
                    Exporter.Result res = Exporter.export(r, s, dir.resolve("out" + fps + ".avi"), null);
                    check(res.frames() == fps, "frames " + res.frames());
                    check(res.interpolated() > 0, "nothing interpolated");
                    System.out.printf("      %d frames, %d synthesised, %.1f s on this machine%n",
                            res.frames(), res.interpolated(), (System.nanoTime() - start) / 1e9);
                }
            });
        }

        test("1080p export with blur, stabilisation and trim", () -> {
            try (Recording r = Recording.open(record(dir, 320, 180, 30, 30, 4))) {
                ExportSettings s = new ExportSettings();
                s.height = 1080;
                s.fps = 60;
                s.motionBlur = 0.5f;
                s.stabilize = 0.5f;
                s.fromNanos = 0;
                s.toNanos = 500_000_000L;
                Exporter.Result res = Exporter.export(r, s, dir.resolve("fx1080.avi"), null);
                check(res.frames() == 30, "frames " + res.frames());
            }
        });

        if (!ffmpegAvailable()) System.out.println("SKIP  H.264 MP4: no ffmpeg on this machine");
        else test("H.264 MP4 through a configured ffmpeg", () -> {
            try (Recording r = Recording.open(record(dir, 320, 180, 30, 30, 4))) {
                ExportSettings s = new ExportSettings();
                s.fps = 120;
                s.ffmpegPath = "ffmpeg";
                Exporter.Result res = Exporter.export(r, s, dir.resolve("h264.avi"), null);
                check(res.mp4() != null && Files.size(res.mp4()) > 1000, res.note());
            }
        });

        test("missing ffmpeg keeps the AVI and explains why", () -> {
            try (Recording r = Recording.open(record(dir, 160, 90, 20, 5, 4))) {
                ExportSettings s = new ExportSettings();
                s.ffmpegPath = "/nonexistent/ffmpeg";
                Exporter.Result res = Exporter.export(r, s, dir.resolve("noff.avi"), null);
                check(res.mp4() == null && Files.exists(res.files().get(0)), "no AVI");
                check(res.note().contains("could not start"), res.note());
            }
        });

        test("cancelled export leaves no partial video", () -> {
            try (Recording r = Recording.open(record(dir, 160, 90, 20, 10, 4))) {
                Exporter.Result res = Exporter.export(r, new ExportSettings(), dir.resolve("cancel.avi"),
                        new Exporter.Progress() {
                            int done;
                            public void update(int d, int total) { done = d; }
                            public boolean cancelled() { return done >= 3; }
                        });
                check(res.files().isEmpty() && !Files.exists(dir.resolve("cancel.avi")), "left a file");
            }
        });

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
