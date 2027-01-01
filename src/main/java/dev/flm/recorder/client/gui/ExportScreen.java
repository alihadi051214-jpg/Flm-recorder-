package dev.flm.recorder.client.gui;

import dev.flm.recorder.client.FlmClient;
import dev.flm.recorder.client.ReplaySettings;
import dev.flm.recorder.core.ExportSettings;
import java.nio.file.Path;
import java.util.function.Supplier;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Left column: video. Right column: settings for the camera re-render. */
final class ExportScreen extends FlmScreen {
    static final ExportSettings VIDEO = new ExportSettings();
    private static final ReplaySettings WORLD = new ReplaySettings();
    private static final String[] CLOUDS = {"off", "fast", "fancy"};
    private static final String[] PARTICLES = {"all", "decreased", "minimal"};
    private static Path trimmed;
    private final Path file;

    ExportScreen(Screen parent, Path file) {
        super("EXPORT VIDEO", parent);
        this.file = file;
    }

    /** Trim points belong to one recording. */
    static void useRecording(Path file) {
        if (!file.equals(trimmed)) clearTrim(file);
    }

    static void clearTrim(Path file) {
        trimmed = file;
        VIDEO.fromNanos = Long.MIN_VALUE;
        VIDEO.toNanos = Long.MAX_VALUE;
    }

    @Override protected void init() {
        super.init();
        useRecording(file);
        int l = width / 2 - 154, r = width / 2 + 4;
        cycle(l, 34, () -> "Resolution: " + VIDEO.height + "p", () -> VIDEO.height = VIDEO.height == 720 ? 1080 : 720);
        cycle(l, 56, () -> "Frame rate: " + VIDEO.fps,
                () -> VIDEO.fps = VIDEO.fps == 30 ? 60 : VIDEO.fps == 60 ? 120 : 30);
        cycle(l, 78, () -> "H.264 bitrate: " + VIDEO.bitrateMbps + " Mbps",
                () -> VIDEO.bitrateMbps = VIDEO.bitrateMbps >= 20 ? 4 : VIDEO.bitrateMbps + 4);
        cycle(l, 100, () -> "Interpolation: " + onOff(VIDEO.interpolate), () -> VIDEO.interpolate ^= true);
        cycle(l, 122, () -> "Motion blur: " + percent(VIDEO.motionBlur), () -> VIDEO.motionBlur = next(VIDEO.motionBlur));
        cycle(l, 144, () -> "Smoothing/shake: " + percent(VIDEO.stabilize), () -> VIDEO.stabilize = next(VIDEO.stabilize));

        cycle(r, 34, () -> "Render distance: " + WORLD.renderDistance,
                () -> WORLD.renderDistance = WORLD.renderDistance >= 16 ? 2 : WORLD.renderDistance + 2);
        cycle(r, 56, () -> "Clouds: " + CLOUDS[WORLD.clouds], () -> WORLD.clouds = (WORLD.clouds + 1) % 3);
        cycle(r, 78, () -> "Particles: " + PARTICLES[WORLD.particles], () -> WORLD.particles = (WORLD.particles + 1) % 3);
        cycle(r, 100, () -> "Entity shadows: " + onOff(WORLD.entityShadows), () -> WORLD.entityShadows ^= true);
        cycle(r, 122, () -> "Smooth lighting: " + onOff(WORLD.smoothLighting), () -> WORLD.smoothLighting ^= true);
        cycle(r, 144, () -> "FOV: " + (WORLD.fov == 0 ? "as recorded" : WORLD.fov),
                () -> WORLD.fov = WORLD.fov == 0 ? 50 : WORLD.fov >= 110 ? 0 : WORLD.fov + 10);

        button(l, 180, 150, "Export recorded video", () -> {
            VIDEO.ffmpegPath = FlmClient.config().ffmpegPath;
            if (!FlmClient.replay().running())
                FlmClient.export().start(file, copy(), output("video"));
        });
        button(r, 180, 150, "Re-render camera path", () -> {
            VIDEO.ffmpegPath = FlmClient.config().ffmpegPath;
            FlmClient.replay().start(file, copy(), WORLD, output("rerender"));
        });
        button(width / 2 - 75, height - 23, 150, "Back", this::close);
    }

    private static ExportSettings copy() {
        ExportSettings c = new ExportSettings();
        c.height = VIDEO.height;
        c.fps = VIDEO.fps;
        c.bitrateMbps = VIDEO.bitrateMbps;
        c.interpolate = VIDEO.interpolate;
        c.motionBlur = VIDEO.motionBlur;
        c.stabilize = VIDEO.stabilize;
        c.fromNanos = VIDEO.fromNanos;
        c.toNanos = VIDEO.toNanos;
        c.ffmpegPath = VIDEO.ffmpegPath;
        return c;
    }

    private Path output(String kind) {
        String base = file.getFileName().toString().replaceFirst("\\.flmr$", "");
        String name = base + "_" + kind + "_" + VIDEO.height + "p" + VIDEO.fps;
        Path out = FlmClient.config().videos.resolve(name + ".avi");
        for (int i = 2; java.nio.file.Files.exists(out); i++)
            out = FlmClient.config().videos.resolve(name + "_" + i + ".avi");
        return out;
    }

    private void cycle(int x, int y, Supplier<String> label, Runnable change) {
        ButtonWidget[] b = new ButtonWidget[1];
        b[0] = button(x, y, 150, label.get(), () -> {
            change.run();
            b[0].setMessage(Text.literal(label.get()));
        });
    }

    private static String onOff(boolean v) { return v ? "on" : "off"; }
    private static String percent(float v) { return v == 0 ? "off" : Math.round(v * 100) + "%"; }
    private static float next(float v) { return v >= 1 ? 0 : v + 0.25f; }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawTextWithShadow(textRenderer, "Video", width / 2 - 154, 23, 0xFFFF6060);
        ctx.drawTextWithShadow(textRenderer, "Re-render only", width / 2 + 4, 23, 0xFFFF6060);
        ctx.drawCenteredTextWithShadow(textRenderer, "Shaders, anti-aliasing, sim distance: not implemented",
                width / 2, 168, 0xFF999999);
        String s = FlmClient.export().running() || FlmClient.replay().status().isEmpty()
                ? FlmClient.export().status() : FlmClient.replay().status();
        ctx.drawCenteredTextWithShadow(textRenderer, s, width / 2, 204, 0xFFFF8080);
    }
}
