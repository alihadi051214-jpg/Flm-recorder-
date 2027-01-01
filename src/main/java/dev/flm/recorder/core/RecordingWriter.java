package dev.flm.recorder.core;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Append-only .flmr file, so a crash loses at most the last record.
 * Header: magic, version, captureFps, world name.
 * Records: 'F' time, length, JPEG  |  'P' time, x, y, z, yaw, pitch, fov.
 */
public final class RecordingWriter implements Closeable {
    static final int MAGIC = 0x464C4D52; // "FLMR"
    static final int VERSION = 1;
    private final DataOutputStream out;

    public RecordingWriter(Path file, int captureFps, String world) throws IOException {
        out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file), 1 << 16));
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeInt(captureFps);
        out.writeUTF(world);
    }

    public synchronized void frame(long timeNanos, byte[] jpeg) throws IOException {
        out.writeByte('F');
        out.writeLong(timeNanos);
        out.writeInt(jpeg.length);
        out.write(jpeg);
    }

    public synchronized void pose(Pose p) throws IOException {
        out.writeByte('P');
        out.writeLong(p.timeNanos());
        out.writeDouble(p.x());
        out.writeDouble(p.y());
        out.writeDouble(p.z());
        out.writeFloat(p.yaw());
        out.writeFloat(p.pitch());
        out.writeFloat(p.fov());
    }

    @Override public synchronized void close() throws IOException { out.close(); }
}
