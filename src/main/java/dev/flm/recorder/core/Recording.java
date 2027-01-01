package dev.flm.recorder.core;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.Channels;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Read side of a .flmr file. Only the index and camera poses are held in memory. */
public final class Recording implements Closeable {
    private final RandomAccessFile file;
    private final int captureFps;
    private final String world;
    private long[] times = new long[1024];
    private long[] offsets = new long[1024];
    private int[] lengths = new int[1024];
    private int count;
    private final List<Pose> poses = new ArrayList<>();

    private Recording(RandomAccessFile file, int captureFps, String world) {
        this.file = file;
        this.captureFps = captureFps;
        this.world = world;
    }

    /** A truncated last record (game killed mid-write) is ignored. */
    public static Recording open(Path path) throws IOException {
        RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r");
        try {
            long size = Files.size(path);
            DataInputStream in = new DataInputStream(
                    new BufferedInputStream(Channels.newInputStream(raf.getChannel()), 1 << 16));
            if (in.readInt() != RecordingWriter.MAGIC) throw new IOException("Not an FLM recording: " + path);
            if (in.readInt() != RecordingWriter.VERSION) throw new IOException("Unsupported recording version");
            int fps = in.readInt();
            int nameBytes = in.readUnsignedShort();
            byte[] name = in.readNBytes(nameBytes);
            // world names are written with writeUTF; re-read through the same decoder
            byte[] utf = new byte[nameBytes + 2];
            utf[0] = (byte) (nameBytes >> 8);
            utf[1] = (byte) nameBytes;
            System.arraycopy(name, 0, utf, 2, name.length);
            String world = new DataInputStream(new java.io.ByteArrayInputStream(utf)).readUTF();
            Recording r = new Recording(raf, fps, world);
            long pos = 4 + 4 + 4 + 2 + nameBytes;
            try {
                while (pos < size) {
                    int type = in.readByte();
                    long t = in.readLong();
                    if (type == 'F') {
                        int len = in.readInt();
                        long data = pos + 1 + 8 + 4;
                        if (len <= 0 || data + len > size) break;
                        in.skipNBytes(len);
                        r.add(t, data, len);
                        pos = data + len;
                    } else if (type == 'P') {
                        r.poses.add(new Pose(t, in.readDouble(), in.readDouble(), in.readDouble(),
                                in.readFloat(), in.readFloat(), in.readFloat()));
                        pos += 1 + 8 + 24 + 12;
                    } else {
                        break;
                    }
                }
            } catch (EOFException truncated) {
                // keep what was complete
            }
            return r;
        } catch (IOException e) {
            raf.close();
            throw e;
        }
    }

    private void add(long t, long off, int len) {
        if (count == times.length) {
            times = java.util.Arrays.copyOf(times, count * 2);
            offsets = java.util.Arrays.copyOf(offsets, count * 2);
            lengths = java.util.Arrays.copyOf(lengths, count * 2);
        }
        times[count] = t;
        offsets[count] = off;
        lengths[count] = len;
        count++;
    }

    public int frameCount() { return count; }
    public int captureFps() { return captureFps; }
    public String world() { return world; }
    public long time(int i) { return times[i]; }
    public List<Pose> poses() { return poses; }

    public long durationNanos() {
        return count == 0 ? 0 : times[count - 1] - times[0] + 1_000_000_000L / Math.max(1, captureFps);
    }

    /** Index of the last frame at or before the given time. */
    public int indexAt(long timeNanos) {
        int i = java.util.Arrays.binarySearch(times, 0, count, timeNanos);
        return i >= 0 ? i : Math.max(0, -i - 2);
    }

    public synchronized byte[] jpeg(int i) throws IOException {
        if (i < 0 || i >= count) throw new IndexOutOfBoundsException("frame " + i);
        byte[] b = new byte[lengths[i]];
        file.seek(offsets[i]);
        file.readFully(b);
        return b;
    }

    public Frame frame(int i) throws IOException { return JpegCodec.decode(jpeg(i)); }

    @Override public void close() throws IOException { file.close(); }
}
