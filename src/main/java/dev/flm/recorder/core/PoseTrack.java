package dev.flm.recorder.core;

import java.util.List;

/** Continuous camera path from discrete samples: cubic position, shortest-arc angles. */
public final class PoseTrack {
    private final List<Pose> p;

    public PoseTrack(List<Pose> poses) {
        if (poses.isEmpty()) throw new IllegalArgumentException("Recording has no camera data");
        p = poses;
    }

    public long start() { return p.get(0).timeNanos(); }
    public long end() { return p.get(p.size() - 1).timeNanos(); }

    private int indexAt(long t) {
        int lo = 0, hi = p.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (p.get(mid).timeNanos() <= t) lo = mid; else hi = mid - 1;
        }
        return lo;
    }

    public Pose at(long t) {
        int i = indexAt(t);
        Pose a = p.get(i);
        if (t <= a.timeNanos() || i == p.size() - 1) return withTime(a, t);
        Pose b = p.get(i + 1);
        double u = (double) (t - a.timeNanos()) / (b.timeNanos() - a.timeNanos());
        // A teleport or dimension change must cut, not sweep through the world.
        if (sq(b.x() - a.x()) + sq(b.y() - a.y()) + sq(b.z() - a.z()) > 64) return withTime(u < 0.5 ? a : b, t);
        Pose z = p.get(Math.max(0, i - 1)), c = p.get(Math.min(p.size() - 1, i + 2));
        return new Pose(t,
                spline(z.x(), a.x(), b.x(), c.x(), u),
                spline(z.y(), a.y(), b.y(), c.y(), u),
                spline(z.z(), a.z(), b.z(), c.z(), u),
                (float) (a.yaw() + wrap(b.yaw() - a.yaw()) * u),
                (float) (a.pitch() + (b.pitch() - a.pitch()) * u),
                (float) (a.fov() + (b.fov() - a.fov()) * u));
    }

    /**
     * Gaussian-weighted average of orientation and position around t.
     * amount 0..1 maps to a window of 0..250 ms. This is what removes camera shake.
     */
    public Pose smoothed(long t, double amount) {
        Pose centre = at(t);
        if (amount <= 0) return centre;
        double sigma = amount * 125_000_000.0;
        double wx = 0, wy = 0, wz = 0, yaw = 0, pitch = 0, total = 0;
        for (int k = -8; k <= 8; k++) {
            double offset = k * sigma / 4;
            double w = Math.exp(-0.5 * sq(offset / sigma));
            Pose s = at(Math.max(start(), Math.min(end(), t + (long) offset)));
            if (sq(s.x() - centre.x()) + sq(s.y() - centre.y()) + sq(s.z() - centre.z()) > 64) s = centre;
            wx += w * s.x();
            wy += w * s.y();
            wz += w * s.z();
            yaw += w * wrap(s.yaw() - centre.yaw());
            pitch += w * s.pitch();
            total += w;
        }
        return new Pose(t, wx / total, wy / total, wz / total,
                (float) (centre.yaw() + yaw / total), (float) (pitch / total), centre.fov());
    }

    public static double wrap(double deg) {
        deg %= 360;
        if (deg >= 180) deg -= 360;
        if (deg < -180) deg += 360;
        return deg;
    }

    private static Pose withTime(Pose a, long t) {
        return new Pose(t, a.x(), a.y(), a.z(), a.yaw(), a.pitch(), a.fov());
    }

    private static double sq(double v) { return v * v; }

    private static double spline(double p0, double p1, double p2, double p3, double u) {
        return 0.5 * (2 * p1 + (p2 - p0) * u + (2 * p0 - 5 * p1 + 4 * p2 - p3) * u * u
                + (3 * p1 - p0 - 3 * p2 + p3) * u * u * u);
    }
}
