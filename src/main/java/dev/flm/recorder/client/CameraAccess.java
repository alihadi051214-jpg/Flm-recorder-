package dev.flm.recorder.client;

import net.minecraft.util.math.Vec3d;

/** Added to the game's Camera by CameraMixin. */
public interface CameraAccess {
    Vec3d flm$pos();
}
