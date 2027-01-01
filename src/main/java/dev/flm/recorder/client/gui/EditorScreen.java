package dev.flm.recorder.client.gui;

import dev.flm.recorder.core.Frame;
import dev.flm.recorder.core.Images;
import dev.flm.recorder.core.Recording;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Timeline, playback and trim points over the captured frames. */
final class EditorScreen extends FlmScreen {
    private static final int PW = 320, PH = 180;
    private static final Identifier PREVIEW = Identifier.of("flmrecorder", "preview");

    private final Path file;
    private Recording rec;
    private NativeImageBackedTexture texture;
    private Timeline timeline;
    private long position, lastTick;
    private int shown = -1;
    private boolean playing;
    private String error = "";

    EditorScreen(Screen parent, Path file) {
        super("REPLAY EDITOR", parent);
        this.file = file;
    }

    @Override protected void init() {
        super.init();
        try {
            if (rec == null) {
                rec = Recording.open(file);
                position = 0;
            }
            if (texture == null) {
                texture = new NativeImageBackedTexture(() -> "FLM preview", new NativeImage(PW, PH, false));
                client.getTextureManager().registerTexture(PREVIEW, texture);
                shown = -1;
            }
        } catch (IOException e) {
            error = "Cannot open: " + e.getMessage();
        }
        int x = width / 2 - 152;
        timeline = addDrawableChild(new Timeline(x, height - 70, 304));
        button(x, height - 46, 48, "Play", () -> {
            playing = !playing;
            lastTick = System.nanoTime();
        });
        button(x + 51, height - 46, 48, "< Step", () -> step(-1));
        button(x + 102, height - 46, 48, "Step >", () -> step(1));
        button(x + 153, height - 46, 48, "Set In", () -> ExportScreen.VIDEO.fromNanos = time());
        button(x + 204, height - 46, 48, "Set Out", () -> ExportScreen.VIDEO.toNanos = time());
        button(x + 255, height - 46, 48, "Clear", () -> ExportScreen.clearTrim(file));
        button(x, height - 23, 96, "Back", this::close);
        button(x + 100, height - 23, 100, "Camera/Render", () -> client.setScreen(new ExportScreen(this, file)));
        button(x + 204, height - 23, 99, "Export", () -> client.setScreen(new ExportScreen(this, file)));
        ExportScreen.useRecording(file);
    }

    private long duration() { return rec == null ? 0 : rec.durationNanos(); }

    private long time() { return rec == null || rec.frameCount() == 0 ? 0 : rec.time(0) + position; }

    private void step(int by) {
        if (rec == null || rec.frameCount() == 0) return;
        playing = false;
        int i = Math.max(0, Math.min(rec.frameCount() - 1, rec.indexAt(time()) + by));
        position = rec.time(i) - rec.time(0);
        timeline.sync();
    }

    private void refresh() {
        if (rec == null || texture == null || rec.frameCount() == 0) return;
        int i = rec.indexAt(time());
        if (i == shown) return;
        shown = i;
        try {
            Frame f = rec.frame(i);
            int[] px = new int[PW * PH];
            Images.resize(f, PW, PH, 1, 0, 0, px);
            NativeImage image = texture.getImage();
            for (int y = 0; y < PH; y++)
                for (int x = 0; x < PW; x++) image.setColorArgb(x, y, 0xFF000000 | px[y * PW + x]);
            texture.upload();
        } catch (IOException e) {
            error = "Damaged frame: " + e.getMessage();
        }
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (playing) {
            long now = System.nanoTime();
            position += now - lastTick;
            lastTick = now;
            if (position >= duration()) {
                position = 0;
                playing = false;
            }
            timeline.sync();
        }
        refresh();
        super.render(ctx, mouseX, mouseY, delta);
        int h = Math.max(40, height - 100), w = Math.min(width - 8, h * 16 / 9);
        h = w * 9 / 16;
        if (texture != null)
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, PREVIEW, (width - w) / 2, 24, 0f, 0f, w, h, PW, PH, PW, PH);
        ctx.drawTextWithShadow(textRenderer, error, 4, 24, 0xFFFF8080);
    }

    @Override public void removed() {
        playing = false;
        if (texture != null) {
            client.getTextureManager().destroyTexture(PREVIEW);
            texture = null;
        }
        if (rec != null) {
            try {
                rec.close();
            } catch (IOException ignored) {
                // read-only handle
            }
            rec = null;
        }
    }

    private final class Timeline extends SliderWidget {
        Timeline(int x, int y, int w) {
            super(x, y, w, 20, Text.empty(), 0);
            sync();
        }

        void sync() {
            value = duration() == 0 ? 0 : (double) position / duration();
            updateMessage();
        }

        @Override protected void updateMessage() {
            setMessage(Text.literal(String.format("%.2f s / %.2f s", position / 1e9, duration() / 1e9)));
        }

        @Override protected void applyValue() {
            position = (long) (value * Math.max(0, duration() - 1));
        }
    }
}
