package dev.flm.recorder.core;

public final class ExportSettings {
    public int height = 720;          // 720 or 1080
    public int fps = 60;              // 30, 60 or 120
    public int bitrateMbps = 8;       // used for H.264
    public float jpegQuality = 0.88f;
    public boolean interpolate = true;
    public float motionBlur = 0f;     // 0..1 of the frame interval
    public float stabilize = 0f;      // 0..1
    public long fromNanos = Long.MIN_VALUE;
    public long toNanos = Long.MAX_VALUE;
    public String ffmpegPath = "";

    public int width() { return height == 1080 ? 1920 : 1280; }
}
