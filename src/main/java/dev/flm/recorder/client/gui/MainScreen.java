package dev.flm.recorder.client.gui;

import dev.flm.recorder.client.FlmClient;
import dev.flm.recorder.client.Recorder;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public final class MainScreen extends FlmScreen {
    private ButtonWidget start, stop, pause, cancel;

    public MainScreen(Screen parent) { super("FLM RECORDER", parent); }

    @Override protected void init() {
        super.init();
        Recorder r = FlmClient.recorder();
        int left = width / 2 - 154, right = width / 2 + 4;
        start = button(left, 30, 150, "Start Recording", () -> {
            client.setScreen(null);
            r.start();
        });
        stop = button(right, 30, 150, "Stop Recording", r::stop);
        pause = button(left, 54, 150, "Pause", () -> {
            r.togglePause();
            client.setScreen(null);
        });
        button(right, 54, 150, "My Recordings", () -> client.setScreen(new RecordingsScreen(this)));
        button(left, 78, 150, "Replay Editor", () -> openSelected(true));
        button(right, 78, 150, "Export Video", () -> openSelected(false));
        button(left, 102, 150, "Settings", () -> client.setScreen(new SettingsScreen(this)));
        cancel = button(right, 102, 150, "Cancel export", () -> {
            FlmClient.export().cancel();
            FlmClient.replay().cancel();
        });
        button(width / 2 - 75, height - 24, 150, "Back", this::close);
    }

    private void openSelected(boolean editor) {
        if (RecordingsScreen.selected == null) client.setScreen(new RecordingsScreen(this));
        else if (editor) client.setScreen(new EditorScreen(this, RecordingsScreen.selected));
        else client.setScreen(new ExportScreen(this, RecordingsScreen.selected));
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        Recorder.State state = FlmClient.recorder().state();
        start.active = state == Recorder.State.IDLE;
        stop.active = pause.active = state != Recorder.State.IDLE;
        pause.setMessage(Text.literal(state == Recorder.State.PAUSED ? "Resume" : "Pause"));
        cancel.active = FlmClient.export().running() || FlmClient.replay().running();
        super.render(ctx, mouseX, mouseY, delta);
        String text = FlmClient.replay().status();
        if (text.isEmpty() || FlmClient.export().running()) text = FlmClient.export().status();
        status(ctx, text);
    }
}
