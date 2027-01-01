package dev.flm.recorder.client.gui;

import dev.flm.recorder.client.FlmClient;
import dev.flm.recorder.client.Recorder;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

/** REC indicator, duration and FPS. Drawn after capture, so it never appears in videos. */
public final class Hud implements HudElement {
    @Override public void render(DrawContext ctx, RenderTickCounter tickCounter) {
        Recorder r = FlmClient.recorder();
        if (r.state() == Recorder.State.IDLE) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean paused = r.state() == Recorder.State.PAUSED;
        long s = r.elapsedNanos() / 1_000_000_000L;
        String text = String.format("%s %02d:%02d  %d FPS", paused ? "PAUSED" : "REC", s / 60, s % 60,
                mc.getCurrentFps());
        ctx.fill(4, 4, 140, 30, 0xA0000000);
        boolean blink = paused || (System.currentTimeMillis() / 500 & 1) == 0;
        if (blink) ctx.fill(8, 9, 14, 15, paused ? 0xFFFFAA00 : 0xFFFF2020);
        ctx.drawTextWithShadow(mc.textRenderer, text, 18, 8, 0xFFFFFFFF);
        ctx.drawTextWithShadow(mc.textRenderer, "F7 pause  F6 stop", 8, 19, 0xFFBBBBBB);
    }
}
