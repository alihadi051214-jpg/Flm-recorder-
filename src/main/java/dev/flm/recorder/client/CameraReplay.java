package dev.flm.recorder.client;

import dev.flm.recorder.core.ExportSettings;
import dev.flm.recorder.core.Frame;
import dev.flm.recorder.core.Images;
import dev.flm.recorder.core.JpegCodec;
import dev.flm.recorder.core.AviWriter;
import dev.flm.recorder.core.Mp4;
import dev.flm.recorder.core.Pose;
import dev.flm.recorder.core.PoseTrack;
import dev.flm.recorder.core.Recording;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.CloudRenderMode;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.Camera;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.particle.ParticlesMode;
import net.minecraft.util.math.Vec3d;

/**
 * Renders the recorded camera path again inside the loaded world, one output
 * frame at a time, as slowly as the phone needs. Every output frame is really
 * rendered. Blocks and entities are whatever the world contains NOW.
 */
public final class CameraReplay {
    private static final int WARMUP_FRAMES = 120;
    private static final Frame END = new Frame(0, 0, new int[0]);

    private volatile boolean running;
    private volatile String status = "";
    private Pose pose;
    private PoseTrack track;
    private ExportSettings video;
    private Runnable restore;
    private Writer writer;
    private long from;
    private int total, index, samples, warmup, settle, generation;
    private boolean waiting;

    public boolean running() { return running; }
    public String status() { return status; }
    public Pose cameraOverride() { return pose; }

    public void start(Path recording, ExportSettings settings, ReplaySettings world, Path output) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (running || mc.world == null || mc.player == null) {
            status = "Open the world first";
            return;
        }
        if (!mc.isInSingleplayer()) {
            status = "Camera re-render works in singleplayer only";
            return;
        }
        if (FlmClient.recorder().state() != Recorder.State.IDLE || FlmClient.export().running()) {
            status = "Stop recording or exporting first";
            return;
        }
        try (Recording rec = Recording.open(recording)) {
            if (!rec.world().equals(mc.world.getRegistryKey().getValue().toString())) {
                status = "Recorded in " + rec.world() + ": go to that dimension";
                return;
            }
            track = new PoseTrack(rec.poses());
            Camera camera = mc.gameRenderer.getCamera();
            Vec3d here = ((CameraAccess) camera).flm$pos();
            double reach = Math.max(32, (world.renderDistance - 2) * 16);
            for (Pose p : rec.poses()) {
                if (Math.hypot(p.x() - here.x, p.z() - here.z) > reach) {
                    status = "Stand closer to the path or raise render distance";
                    return;
                }
            }
            from = Math.max(track.start(), settings.fromNanos);
            long to = Math.min(track.end(), settings.toNanos);
            if (to <= from) {
                status = "The selected range is empty";
                return;
            }
            total = (int) Math.max(1, Math.round((to - from) * (double) settings.fps / 1e9));
            video = settings;
            samples = settings.motionBlur > 0 ? 3 : 1;
            writer = new Writer(output, settings, samples);
        } catch (IOException | RuntimeException e) {
            status = "Re-render failed: " + e.getMessage();
            FlmClient.LOG.error("Re-render failed to start", e);
            return;
        }
        apply(mc.options, world);
        running = true;
        index = 0;
        warmup = WARMUP_FRAMES;
        settle = 1;
        waiting = false;
        generation++;
        pose = poseFor(0);
        status = "Loading chunks";
        mc.setScreen(null);
    }

    private void apply(GameOptions o, ReplaySettings w) {
        int distance = o.getViewDistance().getValue();
        CloudRenderMode clouds = o.getCloudRenderMode().getValue();
        ParticlesMode particles = o.getParticles().getValue();
        boolean shadows = o.getEntityShadows().getValue(), ao = o.getAo().getValue();
        boolean bob = o.getBobView().getValue(), hidden = o.hudHidden;
        int fov = o.getFov().getValue();
        double fovEffects = o.getFovEffectScale().getValue();
        restore = () -> {
            o.getViewDistance().setValue(distance);
            o.getCloudRenderMode().setValue(clouds);
            o.getParticles().setValue(particles);
            o.getEntityShadows().setValue(shadows);
            o.getAo().setValue(ao);
            o.getBobView().setValue(bob);
            o.getFov().setValue(fov);
            o.getFovEffectScale().setValue(fovEffects);
            o.hudHidden = hidden;
        };
        o.getViewDistance().setValue(w.renderDistance);
        o.getCloudRenderMode().setValue(CloudRenderMode.values()[w.clouds % CloudRenderMode.values().length]);
        o.getParticles().setValue(ParticlesMode.values()[w.particles % ParticlesMode.values().length]);
        o.getEntityShadows().setValue(w.entityShadows);
        o.getAo().setValue(w.smoothLighting);
        o.getBobView().setValue(false);
        o.getFov().setValue(w.fov > 0 ? w.fov : Math.max(30, Math.min(110, Math.round(track.at(from).fov()))));
        o.getFovEffectScale().setValue(0.0);
        o.hudHidden = true; // hides the hand as well as the HUD
    }

    private Pose poseFor(int sample) {
        long frame = Math.round(1e9 / video.fps);
        long t = from + Math.round((sample / samples) * 1e9 / video.fps);
        if (samples > 1) t += (long) (frame * video.motionBlur * (sample % samples) / samples);
        return track.smoothed(t, video.stabilize);
    }

    void onWorldRendered() {
        if (!running || waiting) return;
        if (writer.error != null) {
            finish("Re-render failed: " + writer.error);
            return;
        }
        if (settle > 0) { settle--; return; }
        if (warmup > 0) { warmup--; return; }
        waiting = true;
        int mine = generation;
        ScreenshotRecorder.takeScreenshot(MinecraftClient.getInstance().getFramebuffer(), 1, image -> {
            try (NativeImage img = image) {
                if (mine != generation || !running) return;
                if (!writer.put(Recorder.toFrame(img))) {
                    finish("Re-render failed: writer stalled");
                    return;
                }
                index++;
                status = "Rendering " + index / samples + " / " + total;
                if (index >= total * samples) {
                    finish(null);
                } else {
                    pose = poseFor(index);
                    settle = 1; // let one frame be drawn from the new position
                    waiting = false;
                }
            }
        });
    }

    public void cancel() {
        if (running) finish("Cancelled");
    }

    private void finish(String problem) {
        running = false;
        pose = null;
        generation++;
        restore.run();
        Writer w = writer;
        status = problem != null ? problem : "Saving video";
        w.cancelled = problem != null;
        FlmClient.say(status);
        if (problem == null) w.onSaved = note -> status = note;
        w.done = true;
    }

    private static final class Writer implements Runnable {
        final BlockingQueue<Frame> queue = new ArrayBlockingQueue<>(2);
        volatile boolean done, cancelled;
        volatile String error;
        volatile java.util.function.Consumer<String> onSaved = note -> {};
        private final ExportSettings s;
        private final int samples;
        private final AviWriter avi;

        Writer(Path output, ExportSettings s, int samples) throws IOException {
            this.s = s;
            this.samples = samples;
            avi = new AviWriter(output, s.width(), s.height, s.fps);
            Thread t = new Thread(this, "FLM re-render writer");
            t.setPriority(Thread.MIN_PRIORITY + 1);
            t.start();
        }

        boolean put(Frame f) {
            try {
                return queue.offer(f, 20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        @Override public void run() {
            try {
                int w = s.width(), h = s.height;
                int[] scaled = new int[w * h];
                int[][] sum = samples > 1 ? new int[3][w * h] : null;
                int n = 0;
                while (!cancelled && (!done || !queue.isEmpty())) {
                    Frame f = queue.poll(100, TimeUnit.MILLISECONDS);
                    if (f == null) continue;
                    Images.resize(f, w, h, 1, 0, 0, scaled);
                    if (sum != null) {
                        for (int i = 0; i < scaled.length; i++) {
                            sum[0][i] += scaled[i] >> 16 & 255;
                            sum[1][i] += scaled[i] >> 8 & 255;
                            sum[2][i] += scaled[i] & 255;
                        }
                        if (++n < samples) continue;
                        for (int i = 0; i < scaled.length; i++) {
                            scaled[i] = sum[0][i] / n << 16 | sum[1][i] / n << 8 | sum[2][i] / n;
                            sum[0][i] = sum[1][i] = sum[2][i] = 0;
                        }
                        n = 0;
                    }
                    avi.write(JpegCodec.encode(new Frame(w, h, scaled), s.jpegQuality));
                }
                avi.close();
                if (cancelled) {
                    for (Path p : avi.parts()) Files.deleteIfExists(p);
                } else {
                    onSaved.accept(Mp4.convert(avi.parts(), s).note());
                }
            } catch (IOException | InterruptedException | RuntimeException e) {
                FlmClient.LOG.error("Re-render writer failed", e);
                error = e.getMessage();
                queue.clear();
            }
        }
    }
}
