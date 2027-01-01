package dev.flm.recorder.client;

import dev.flm.recorder.core.Frame;
import dev.flm.recorder.core.Images;
import dev.flm.recorder.core.JpegCodec;
import dev.flm.recorder.core.Pose;
import dev.flm.recorder.core.RecordingWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.math.Vec3d;

/**
 * Live capture. The render thread only requests an asynchronous GPU readback and
 * copies the pixels; scaling, JPEG and disk writes happen on a writer thread.
 */
public final class Recorder {
    public enum State { IDLE, RECORDING, PAUSED }

    private static final long MB = 1024 * 1024;
    private final Config config;
    private State state = State.IDLE;
    private Session session;
    private long clock, lastSample, nextFrame, lastPose;
    private int inFlight, lowMemoryStreak, dropped;

    Recorder(Config config) { this.config = config; }

    public State state() { return state; }
    public long elapsedNanos() { return clock; }
    public int dropped() { return dropped; }

    public void start() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (state != State.IDLE || mc.world == null) return;
        if (FlmClient.replay().running()) {
            FlmClient.say("Wait for the camera re-render to finish");
            return;
        }
        if (FlmClient.export().running()) {
            FlmClient.say("Wait for the export to finish");
            return;
        }
        try {
            // fail now, not mid-recording, if this runtime cannot encode JPEG
            JpegCodec.encode(new Frame(16, 16, new int[256]), 0.8f);
            if (Files.getFileStore(config.recordings).getUsableSpace() < 300 * MB) {
                FlmClient.say("Less than 300 MB free: not recording");
                return;
            }
            String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            Path file = config.recordings.resolve(name + ".flmr");
            session = new Session(file, new RecordingWriter(file, config.captureFps,
                    mc.world.getRegistryKey().getValue().toString()), config.jpegPercent / 100f);
        } catch (Throwable e) {
            FlmClient.LOG.error("Could not start recording", e);
            FlmClient.say("Cannot record: " + e.getMessage());
            return;
        }
        clock = 0;
        nextFrame = 0;
        lastPose = -1_000_000_000L;
        lastSample = System.nanoTime();
        inFlight = 0;
        dropped = 0;
        lowMemoryStreak = 0;
        state = State.RECORDING;
    }

    public void togglePause() {
        if (state == State.RECORDING) state = State.PAUSED;
        else if (state == State.PAUSED) state = State.RECORDING;
    }

    public void stop() {
        if (state == State.IDLE) return;
        state = State.IDLE;
        Session s = session;
        session = null;
        s.finish();
        FlmClient.say("Saved " + s.file.getFileName() + (dropped > 0 ? " (" + dropped + " frames skipped)" : ""));
    }

    /** Render thread, once the world and hand are drawn and before the HUD. */
    void onWorldRendered() {
        long now = System.nanoTime();
        long delta = Math.min(now - lastSample, 500_000_000L);
        lastSample = now;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (state != State.RECORDING || mc.isPaused()) return;
        clock += delta;
        Session s = session;
        if (s.failed) {
            FlmClient.say("Recording stopped: could not write the file");
            stop();
            return;
        }
        if (clock - lastPose >= 15_000_000L) {
            lastPose = clock;
            Camera camera = mc.gameRenderer.getCamera();
            Vec3d p = ((CameraAccess) camera).flm$pos();
            s.offer(new Item(null, new Pose(clock, p.x, p.y, p.z, camera.getYaw(), camera.getPitch(),
                    mc.options.getFov().getValue()), 0, 0));
        }
        if (clock < nextFrame) return;
        long interval = 1_000_000_000L / config.captureFps;
        nextFrame += interval;
        if (nextFrame <= clock) nextFrame = clock + interval;

        Runtime rt = Runtime.getRuntime();
        long free = rt.maxMemory() - rt.totalMemory() + rt.freeMemory();
        if (free < 64 * MB) {
            dropped++;
            if (++lowMemoryStreak > 100) {
                FlmClient.say("Recording stopped: the game is out of memory");
                stop();
            }
            return;
        }
        lowMemoryStreak = 0;
        if (inFlight >= 2 || s.queue.remainingCapacity() < 2) {
            dropped++;
            return;
        }
        capture(s, clock);
    }

    private void capture(Session s, long time) {
        Framebuffer fb = MinecraftClient.getInstance().getFramebuffer();
        int height = Math.min(config.captureHeight, fb.textureHeight);
        int width = Math.round(fb.textureWidth * (float) height / fb.textureHeight) & ~1;
        int factor = Math.max(1, fb.textureHeight / height);
        // the game only accepts factors that divide both sides exactly
        while (factor > 1 && (fb.textureWidth % factor != 0 || fb.textureHeight % factor != 0)) factor--;
        inFlight++;
        ScreenshotRecorder.takeScreenshot(fb, factor, image -> {
            try (NativeImage img = image) {
                inFlight--;
                if (session == s && !s.offer(new Item(toFrame(img), null, time, width << 16 | height))) dropped++;
            }
        });
    }

    static Frame toFrame(NativeImage img) {
        int[] px = img.copyPixelsArgb();
        for (int i = 0; i < px.length; i++) px[i] &= 0xFFFFFF;
        return new Frame(img.getWidth(), img.getHeight(), px);
    }

    private record Item(Frame frame, Pose pose, long time, int size) {}

    private static final class Session implements Runnable {
        final Path file;
        final BlockingQueue<Item> queue = new ArrayBlockingQueue<>(8);
        volatile boolean failed, finishing;
        private final RecordingWriter out;
        private final float quality;

        Session(Path file, RecordingWriter out, float quality) {
            this.file = file;
            this.out = out;
            this.quality = quality;
            Thread t = new Thread(this, "FLM writer");
            t.setPriority(Thread.MIN_PRIORITY + 1);
            t.start();
        }

        boolean offer(Item item) { return !failed && queue.offer(item); }

        void finish() { finishing = true; }

        @Override public void run() {
            try (out) {
                while (!finishing || !queue.isEmpty()) {
                    Item item = queue.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (item == null) continue;
                    if (item.pose() != null) {
                        out.pose(item.pose());
                        continue;
                    }
                    Frame f = item.frame();
                    int w = item.size() >>> 16, h = item.size() & 0xFFFF;
                    if (f.width() != w || f.height() != h) {
                        int[] scaled = new int[w * h];
                        Images.resize(f, w, h, 1, 0, 0, scaled);
                        f = new Frame(w, h, scaled);
                    }
                    out.frame(item.time(), JpegCodec.encode(f, quality));
                }
            } catch (IOException | InterruptedException | RuntimeException e) {
                FlmClient.LOG.error("Recording writer failed", e);
                failed = true;
                queue.clear();
            }
        }
    }
}
