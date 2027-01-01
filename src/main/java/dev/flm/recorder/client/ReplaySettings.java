package dev.flm.recorder.client;

/** World settings applied while the camera path is rendered again. */
public final class ReplaySettings {
    public int renderDistance = 6;
    public int clouds = 0;          // index into CloudRenderMode: off, fast, fancy
    public int particles = 0;       // index into ParticlesMode
    public boolean entityShadows = true;
    public boolean smoothLighting = true;
    public int fov = 0;             // 0 = as recorded
}
