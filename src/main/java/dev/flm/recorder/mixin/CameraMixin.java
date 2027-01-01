package dev.flm.recorder.mixin;

import dev.flm.recorder.client.CameraAccess;
import dev.flm.recorder.client.FlmClient;
import dev.flm.recorder.core.Pose;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin implements CameraAccess {
    @Shadow private Vec3d pos;
    @Shadow protected abstract void setPos(double x, double y, double z);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Override public Vec3d flm$pos() { return pos; }

    @Inject(method = "update", at = @At("TAIL"))
    private void flm$followRecording(World area, Entity focused, boolean thirdPerson, boolean inverseView,
            float tickProgress, CallbackInfo ci) {
        Pose p = FlmClient.replay().cameraOverride();
        if (p != null) {
            setRotation(p.yaw(), p.pitch());
            setPos(p.x(), p.y(), p.z());
        }
    }
}
