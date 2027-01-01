package dev.flm.recorder.client;

import dev.flm.recorder.core.ExportSettings;
import dev.flm.recorder.core.Exporter;
import dev.flm.recorder.core.Recording;
import java.nio.file.Path;

/** Runs a captured-frame export on a low-priority thread. */
public final class ExportTask {
    private volatile boolean running, cancel;
    private volatile String status = "";

    public boolean running() { return running; }
    public String status() { return status; }
    public void cancel() { cancel = true; }

    public void start(Path recording, ExportSettings settings, Path output) {
        if (running) return;
        running = true;
        cancel = false;
        status = "Starting export";
        Thread thread = new Thread(() -> {
            try (Recording rec = Recording.open(recording)) {
                Exporter.Result r = Exporter.export(rec, settings, output, new Exporter.Progress() {
                    public void update(int done, int total) {
                        status = "Exporting " + done + " / " + total;
                    }
                    public boolean cancelled() { return cancel; }
                });
                status = r.files().isEmpty() ? r.note()
                        : r.note() + " (" + r.interpolated() + " of " + r.frames() + " frames interpolated)";
            } catch (Throwable e) {
                FlmClient.LOG.error("Export failed", e);
                status = "Export failed: " + e.getMessage();
            } finally {
                running = false;
            }
        }, "FLM export");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }
}
