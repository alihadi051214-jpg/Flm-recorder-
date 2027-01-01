package dev.flm.recorder.client.gui;

import dev.flm.recorder.client.FlmClient;
import dev.flm.recorder.client.Recorder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

final class RecordingsScreen extends FlmScreen {
    static Path selected;
    private int page;
    private boolean confirmDelete;
    private String message = "";

    RecordingsScreen(Screen parent) { super("MY RECORDINGS", parent); }

    @Override protected void init() {
        super.init();
        List<Path> files;
        try (Stream<Path> s = Files.list(FlmClient.config().recordings)) {
            files = s.filter(p -> p.toString().endsWith(".flmr"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed()).toList();
        } catch (IOException e) {
            files = List.of();
            message = "Cannot list recordings: " + e.getMessage();
        }
        int rows = Math.max(1, (height - 96) / 22);
        int pages = Math.max(1, (files.size() + rows - 1) / rows);
        page = Math.floorMod(page, pages);
        for (int i = 0; i < rows && page * rows + i < files.size(); i++) {
            Path p = files.get(page * rows + i);
            String label = p.getFileName() + "  " + p.toFile().length() / (1024 * 1024) + " MB";
            button(width / 2 - 140, 26 + i * 22, 280, (p.equals(selected) ? "> " : "") + label, () -> {
                selected = p;
                confirmDelete = false;
                clearAndInit();
            });
        }
        if (files.isEmpty()) message = "No recordings yet";
        int y = height - 24, x = width / 2 - 158;
        button(x, y, 60, "Back", this::close);
        button(x + 64, y, 60, "Next " + (page + 1) + "/" + pages, () -> {
            page++;
            clearAndInit();
        });
        button(x + 128, y, 60, "Editor", () -> {
            if (selected != null) client.setScreen(new EditorScreen(this, selected));
        });
        button(x + 192, y, 60, "Export", () -> {
            if (selected != null) client.setScreen(new ExportScreen(this, selected));
        });
        button(x + 256, y, 60, confirmDelete ? "Confirm" : "Delete", this::delete);
    }

    private void delete() {
        if (selected == null) return;
        if (FlmClient.recorder().state() != Recorder.State.IDLE || FlmClient.export().running()) {
            message = "Stop recording or exporting first";
        } else if (!confirmDelete) {
            confirmDelete = true;
        } else {
            try {
                Files.deleteIfExists(selected);
                selected = null;
            } catch (IOException e) {
                message = "Delete failed: " + e.getMessage();
            }
            confirmDelete = false;
        }
        clearAndInit();
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        status(ctx, message);
    }
}
