package dev.flm.recorder.client.gui;

import dev.flm.recorder.client.Config;
import dev.flm.recorder.client.FlmClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

final class SettingsScreen extends FlmScreen {
    SettingsScreen(Screen parent) { super("SETTINGS", parent); }

    @Override protected void init() {
        super.init();
        Config c = FlmClient.config();
        int x = width / 2 - 100;
        button(x, 30, 200, "Capture FPS: " + c.captureFps, () -> {
            c.captureFps = c.captureFps == 20 ? 30 : 20;
            clearAndInit();
        });
        button(x, 54, 200, "Capture size: " + c.captureHeight + "p", () -> {
            c.captureHeight = c.captureHeight == 240 ? 360 : c.captureHeight == 360 ? 480 : 240;
            clearAndInit();
        });
        button(x, 78, 200, "Capture JPEG quality: " + c.jpegPercent, () -> {
            c.jpegPercent = c.jpegPercent >= 90 ? 60 : c.jpegPercent + 10;
            clearAndInit();
        });
        button(width / 2 - 75, height - 23, 150, "Back", this::close);
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Lower values use less memory and storage",
                width / 2, 106, 0xFFAAAAAA);
    }

    @Override public void removed() { FlmClient.config().save(); }
}
