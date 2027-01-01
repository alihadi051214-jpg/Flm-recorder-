package dev.flm.recorder.client.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Black-and-red base: vanilla buttons with a red tint and border. */
abstract class FlmScreen extends Screen {
    private final Screen parent;
    private final List<ButtonWidget> styled = new ArrayList<>();

    FlmScreen(String title, Screen parent) {
        super(Text.literal(title));
        this.parent = parent;
    }

    @Override protected void init() { styled.clear(); }

    ButtonWidget button(int x, int y, int w, String label, Runnable action) {
        ButtonWidget b = ButtonWidget.builder(Text.literal(label), pressed -> action.run())
                .dimensions(x, y, w, 20).build();
        styled.add(b);
        return addDrawableChild(b);
    }

    @Override public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0xF0080000);
        ctx.fill(0, 0, width, 18, 0xFF3A0000);
        ctx.fill(0, 18, width, 20, 0xFFD01818);
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        for (ButtonWidget b : styled) {
            ctx.fill(b.getX(), b.getY(), b.getX() + b.getWidth(), b.getY() + b.getHeight(),
                    b.isHovered() ? 0x60FF2020 : 0x35C00000);
            ctx.drawStrokedRectangle(b.getX(), b.getY(), b.getWidth(), b.getHeight(), 0xFFD01818);
        }
        ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, 5, 0xFFFFFFFF);
    }

    void status(DrawContext ctx, String text) {
        ctx.drawCenteredTextWithShadow(textRenderer, text, width / 2, height - 36, 0xFFFF8080);
    }

    @Override public void close() { client.setScreen(parent); }
}
