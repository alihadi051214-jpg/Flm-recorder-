package dev.flm.recorder.core;

/** Camera state at a point in recording time (pauses excluded). */
public record Pose(long timeNanos, double x, double y, double z, float yaw, float pitch, float fov) {}
