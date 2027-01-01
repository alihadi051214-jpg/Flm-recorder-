package dev.flm.recorder.core;

/** One image as packed 0x00RRGGBB pixels. */
public record Frame(int width, int height, int[] rgb) {
    public Frame {
        if (rgb.length != width * height) throw new IllegalArgumentException("pixel count does not match size");
    }
}
