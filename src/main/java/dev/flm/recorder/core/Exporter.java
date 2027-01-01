package dev.flm.recorder.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Turns a recording into video. Holds at most two decoded source frames. */
public final class Exporter {
    public interface Progress {
        void update(int done, int total);
        boolean cancelled();
    }

    public record Result(List<Path> files, int frames, int interpolated, Path mp4, String note) {}

    public static Result export(Recording rec, ExportSettings s, Path aviOut, Progress progress) throws IOException {
        if (rec.frameCount() == 0) throw new IOException("The recording has no frames");
        long first = Math.max(rec.time(0), s.fromNanos);
        long last = Math.min(rec.time(0) + rec.durationNanos(), s.toNanos);
        if (last <= first) throw new IOException("The selected range is empty");
        int total = (int) Math.max(1, Math.round((last - first) * (double) s.fps / 1e9));
        PoseTrack track = rec.poses().isEmpty() ? null : new PoseTrack(rec.poses());

        int w = s.width(), h = s.height;
        int[] scaled = new int[w * h];
        Source src = new Source(rec);
        int interpolated = 0;
        List<Path> parts;
        try (AviWriter avi = new AviWriter(aviOut, w, h, s.fps)) {
            for (int i = 0; i < total; i++) {
                if (progress != null && progress.cancelled()) break;
                long t = first + Math.round(i * 1e9 / s.fps);
                boolean made = src.at(t, s.interpolate);
                if (made) interpolated++;
                if (s.motionBlur > 0 && s.interpolate) src.blur(t, (long) (s.motionBlur * 1e9 / s.fps));

                float zoom = 1f, ox = 0, oy = 0;
                if (s.stabilize > 0 && track != null) {
                    Pose real = track.at(t), smooth = track.smoothed(t, s.stabilize);
                    float perDegree = pixelsPerDegree(src.current.height(), real.fov());
                    zoom = 1f + 0.08f * s.stabilize;
                    float limitX = src.current.width() * (1 - 1 / zoom) / 2;
                    float limitY = src.current.height() * (1 - 1 / zoom) / 2;
                    ox = limit((float) PoseTrack.wrap(smooth.yaw() - real.yaw()) * perDegree, limitX);
                    oy = limit((smooth.pitch() - real.pitch()) * perDegree, limitY);
                }
                Images.resize(src.current, w, h, zoom, ox, oy, scaled);
                avi.write(JpegCodec.encode(new Frame(w, h, scaled), s.jpegQuality));
                if (progress != null) progress.update(i + 1, total);
            }
            parts = avi.parts();
        }
        if (progress != null && progress.cancelled()) {
            for (Path p : parts) Files.deleteIfExists(p);
            return new Result(List.of(), 0, 0, null, "Cancelled");
        }
        Mp4.Outcome mp4 = Mp4.convert(parts, s);
        return new Result(parts, total, interpolated, mp4.file(), mp4.note());
    }

    /** Screen pixels per degree of camera turn at the centre of the view (fov is vertical). */
    static float pixelsPerDegree(int height, float verticalFov) {
        return (float) (height / 2.0 / Math.tan(Math.toRadians(verticalFov) / 2) * Math.PI / 180);
    }

    private static float limit(float v, float max) { return Math.max(-max, Math.min(max, v)); }

    /** Produces the source-resolution image at an arbitrary time. */
    private static final class Source {
        final Recording rec;
        int ia = -1, ib = -1;
        Frame a, b, current;
        Interpolator.Motion motion;
        int[] mid;

        Source(Recording rec) { this.rec = rec; }

        private void load(int i) throws IOException {
            if (i == ia) return;
            int j = Math.min(rec.frameCount() - 1, i + 1);
            a = i == ib ? b : rec.frame(i);
            b = j == i ? a : rec.frame(j);
            ia = i;
            ib = j;
            motion = null;
        }

        /** Returns true when the picture was synthesised rather than captured. */
        boolean at(long t, boolean interpolate) throws IOException {
            int i = rec.indexAt(t);
            load(i);
            long span = rec.time(ib) - rec.time(ia);
            float u = span <= 0 ? 0 : (float) ((t - rec.time(ia)) / (double) span);
            u = Math.max(0, Math.min(1, u));
            if (!interpolate) { current = a; return false; }
            if (u < 0.02f) { current = a; return false; }
            if (u > 0.98f) { current = b; return false; }
            // never invent motion across a long stall
            if (span > 250_000_000L || a.width() != b.width() || a.height() != b.height()) {
                current = a;
                return false;
            }
            if (motion == null) motion = hinted();
            if (mid == null || mid.length != a.rgb().length) mid = new int[a.rgb().length];
            Interpolator.render(a, b, motion, u, mid);
            current = new Frame(a.width(), a.height(), mid);
            return true;
        }

        private Interpolator.Motion hinted() {
            float hx = 0, hy = 0;
            if (!rec.poses().isEmpty()) {
                PoseTrack track = new PoseTrack(rec.poses());
                Pose p = track.at(rec.time(ia)), q = track.at(rec.time(ib));
                float k = pixelsPerDegree(a.height(), p.fov());
                // turning right or down moves the picture left or up
                hx = -(float) PoseTrack.wrap(q.yaw() - p.yaw()) * k;
                hy = -(q.pitch() - p.pitch()) * k;
            }
            return Interpolator.estimate(a, b, hx, hy);
        }

        /** Shutter blur: average 3 sub-frames across the shutter interval. */
        void blur(long t, long shutter) throws IOException {
            int n = current.rgb().length;
            int[] r = new int[n], g = new int[n], bl = new int[n];
            for (int k = 0; k < 3; k++) {
                at(t + shutter * k / 3, true);
                int[] p = current.rgb();
                for (int i = 0; i < n; i++) {
                    r[i] += p[i] >> 16 & 255;
                    g[i] += p[i] >> 8 & 255;
                    bl[i] += p[i] & 255;
                }
            }
            int[] out = new int[n];
            for (int i = 0; i < n; i++) out[i] = r[i] / 3 << 16 | g[i] / 3 << 8 | bl[i] / 3;
            current = new Frame(current.width(), current.height(), out);
        }
    }
}
