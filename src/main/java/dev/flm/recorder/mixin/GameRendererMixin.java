package dev.flm.recorder.mixin;

import dev.flm.recorder.client.FlmClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderWorld", at = @At("TAIL"))
    private void flm$worldDrawn(RenderTickCounter tickCounter, CallbackInfo ci) {
        FlmClient.onWorldRendered();
    }
}
