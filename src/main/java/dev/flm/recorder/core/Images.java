package dev.flm.recorder.core;

public final class Images {
    private Images() {}

    /**
     * Bilinear resize of a source window to dw x dh, keeping aspect ratio with black bars.
     * offsetX/offsetY shift the window (stabilisation); zoom > 1 crops the borders.
     */
    public static void resize(Frame src, int dw, int dh, float zoom, float offsetX, float offsetY, int[] out) {
        int sw = src.width(), sh = src.height();
        float scale = Math.min((float) dw / sw, (float) dh / sh);
        int vw = Math.min(dw, Math.round(sw * scale)), vh = Math.min(dh, Math.round(sh * scale));
        int left = (dw - vw) / 2, top = (dh - vh) / 2;
        java.util.Arrays.fill(out, 0);
        float stepX = sw / zoom / vw, stepY = sh / zoom / vh;
        float x0 = (sw - sw / zoom) / 2 + offsetX, y0 = (sh - sh / zoom) / 2 + offsetY;
        int[] p = src.rgb();
        for (int y = 0; y < vh; y++) {
            float fy = Math.max(0, Math.min(sh - 1, y0 + (y + 0.5f) * stepY - 0.5f));
            int ya = (int) fy, yb = Math.min(sh - 1, ya + 1), ky = (int) ((fy - ya) * 256);
            for (int x = 0; x < vw; x++) {
                float fx = Math.max(0, Math.min(sw - 1, x0 + (x + 0.5f) * stepX - 0.5f));
                int xa = (int) fx, xb = Math.min(sw - 1, xa + 1), kx = (int) ((fx - xa) * 256);
                out[(top + y) * dw + left + x] = Interpolator.mix(
                        Interpolator.mix(p[ya * sw + xa], p[ya * sw + xb], kx),
                        Interpolator.mix(p[yb * sw + xa], p[yb * sw + xb], kx), ky);
            }
        }
    }
}
