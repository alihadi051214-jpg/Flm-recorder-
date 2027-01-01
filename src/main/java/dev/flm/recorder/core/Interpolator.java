package dev.flm.recorder.core;

/**
 * Block-matching motion estimation and motion-compensated in-between frames.
 *
 * For each 16x16 block of frame A, find where it moved to in frame B, starting
 * from a camera-rotation prediction and the neighbours' vectors, then refining.
 * In-between pixels are sampled along the (smoothed) vector from both frames.
 * Blocks with no good match fall back to the nearer source frame.
 */
public final class Interpolator {
    private static final int BLOCK = 16;
    private static final int BAD_MATCH = 28; // mean absolute luma error

    /** Motion field for one frame pair; reusable for every t between them. */
    public static final class Motion {
        final int cols, rows;
        final float[] dx, dy;
        final boolean[] bad;
        final boolean cut;

        Motion(int cols, int rows, boolean cut, float[] dx, float[] dy, boolean[] bad) {
            this.cols = cols;
            this.rows = rows;
            this.cut = cut;
            this.dx = dx;
            this.dy = dy;
            this.bad = bad;
        }

        public float dx(int col, int row) { return dx[row * cols + col]; }
        public float dy(int col, int row) { return dy[row * cols + col]; }
        public boolean sceneCut() { return cut; }
    }

    /** hintX/hintY: expected pixel motion from A to B, from the recorded camera turn. */
    public static Motion estimate(Frame a, Frame b, float hintX, float hintY) {
        if (a.width() != b.width() || a.height() != b.height()) throw new IllegalArgumentException("size mismatch");
        int w = a.width(), h = a.height();
        byte[] la = luma(a), lb = luma(b);
        int cols = (w + BLOCK - 1) / BLOCK, rows = (h + BLOCK - 1) / BLOCK;
        int[] vx = new int[cols * rows], vy = new int[cols * rows];
        boolean[] bad = new boolean[cols * rows];
        int badCount = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int i = r * cols + c, x0 = c * BLOCK, y0 = r * BLOCK;
                // candidates: no motion, camera prediction, left and upper neighbour
                int[][] cand = {
                        {0, 0},
                        {Math.round(hintX), Math.round(hintY)},
                        {c > 0 ? vx[i - 1] : 0, c > 0 ? vy[i - 1] : 0},
                        {r > 0 ? vx[i - cols] : 0, r > 0 ? vy[i - cols] : 0}};
                int bx = 0, by = 0, best = Integer.MAX_VALUE;
                for (int[] v : cand) {
                    int s = sad(la, lb, w, h, x0, y0, v[0], v[1], best);
                    if (s < best) { best = s; bx = v[0]; by = v[1]; }
                }
                for (int step = 8; step >= 1; step >>= 1) {
                    int cx = bx, cy = by;
                    for (int oy = -step; oy <= step; oy += step) {
                        for (int ox = -step; ox <= step; ox += step) {
                            if (ox == 0 && oy == 0) continue;
                            int s = sad(la, lb, w, h, x0, y0, cx + ox, cy + oy, best);
                            if (s < best) { best = s; bx = cx + ox; by = cy + oy; }
                        }
                    }
                }
                vx[i] = bx;
                vy[i] = by;
                int pixels = Math.min(BLOCK, w - x0) * Math.min(BLOCK, h - y0);
                bad[i] = best / Math.max(1, pixels / 4) > BAD_MATCH;
                if (bad[i]) badCount++;
            }
        }
        return new Motion(cols, rows, badCount > cols * rows * 0.6, median(vx, cols, rows), median(vy, cols, rows), bad);
    }

    /** Sum of absolute differences on every second pixel in both directions. */
    private static int sad(byte[] a, byte[] b, int w, int h, int x0, int y0, int dx, int dy, int stopAt) {
        int sum = 0;
        for (int y = y0; y < Math.min(h, y0 + BLOCK); y += 2) {
            int by = clamp(y + dy, h - 1);
            for (int x = x0; x < Math.min(w, x0 + BLOCK); x += 2) {
                sum += Math.abs((a[y * w + x] & 255) - (b[by * w + clamp(x + dx, w - 1)] & 255));
            }
            if (sum >= stopAt) return sum;
        }
        // a slight preference for short vectors keeps flat areas (sky) still
        return sum + Math.abs(dx) + Math.abs(dy);
    }

    private static float[] median(int[] v, int cols, int rows) {
        float[] out = new float[v.length];
        int[] n = new int[9];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int k = 0;
                for (int j = -1; j <= 1; j++)
                    for (int i = -1; i <= 1; i++)
                        n[k++] = v[clamp(r + j, rows - 1) * cols + clamp(c + i, cols - 1)];
                java.util.Arrays.sort(n);
                out[r * cols + c] = n[4];
            }
        }
        return out;
    }

    /** Frame at fraction t (0..1) between a and b, written into out. */
    public static void render(Frame a, Frame b, Motion m, float t, int[] out) {
        int w = a.width(), h = a.height();
        if (m.cut) {
            System.arraycopy(t < 0.5f ? a.rgb() : b.rgb(), 0, out, 0, w * h);
            return;
        }
        int[] pa = a.rgb(), pb = b.rgb();
        int weightB = Math.round(t * 256);
        for (int y = 0; y < h; y++) {
            float gy = Math.max(0, Math.min(m.rows - 1, (y + 0.5f) / BLOCK - 0.5f));
            int r0 = (int) gy, r1 = Math.min(m.rows - 1, r0 + 1);
            float fy = gy - r0;
            for (int x = 0; x < w; x++) {
                float gx = Math.max(0, Math.min(m.cols - 1, (x + 0.5f) / BLOCK - 0.5f));
                int c0 = (int) gx, c1 = Math.min(m.cols - 1, c0 + 1);
                float fx = gx - c0;
                float dx = lerp(lerp(m.dx[r0 * m.cols + c0], m.dx[r0 * m.cols + c1], fx),
                        lerp(m.dx[r1 * m.cols + c0], m.dx[r1 * m.cols + c1], fx), fy);
                float dy = lerp(lerp(m.dy[r0 * m.cols + c0], m.dy[r0 * m.cols + c1], fx),
                        lerp(m.dy[r1 * m.cols + c0], m.dy[r1 * m.cols + c1], fx), fy);
                int ax = clamp(Math.round(x - t * dx), w - 1), ay = clamp(Math.round(y - t * dy), h - 1);
                int bx = clamp(Math.round(x + (1 - t) * dx), w - 1), by = clamp(Math.round(y + (1 - t) * dy), h - 1);
                int ca = pa[ay * w + ax], cb = pb[by * w + bx];
                int k = weightB;
                if (m.bad[(y / BLOCK) * m.cols + x / BLOCK]) k = t < 0.5f ? 0 : 256;
                out[y * w + x] = mix(ca, cb, k);
            }
        }
    }

    static int mix(int a, int b, int k) {
        int rb = ((a & 0xFF00FF) * (256 - k) + (b & 0xFF00FF) * k) >>> 8 & 0xFF00FF;
        int g = ((a & 0x00FF00) * (256 - k) + (b & 0x00FF00) * k) >>> 8 & 0x00FF00;
        return rb | g;
    }

    private static byte[] luma(Frame f) {
        byte[] out = new byte[f.rgb().length];
        for (int i = 0; i < out.length; i++) {
            int p = f.rgb()[i];
            out[i] = (byte) ((((p >> 16) & 255) * 77 + ((p >> 8) & 255) * 150 + (p & 255) * 29) >> 8);
        }
        return out;
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static int clamp(int v, int max) { return v < 0 ? 0 : Math.min(v, max); }
}
