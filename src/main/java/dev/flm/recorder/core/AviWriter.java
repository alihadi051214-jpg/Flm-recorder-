package dev.flm.recorder.core;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Motion-JPEG AVI, written without any native encoder. Classic AVI is limited in
 * size, so output rolls over to "name_part2.avi" before 1 GiB.
 */
public final class AviWriter implements Closeable {
    private static final long MAX_BYTES = 1L << 30;
    private final Path first;
    private final int width, height, fps;
    private final long maxBytes;
    private final List<Path> parts = new ArrayList<>();
    private RandomAccessFile out;
    private int[] sizes = new int[1024];
    private int frames, largest;

    public AviWriter(Path file, int width, int height, int fps) throws IOException {
        this(file, width, height, fps, MAX_BYTES);
    }

    AviWriter(Path file, int width, int height, int fps, long maxBytes) throws IOException {
        this.first = file;
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.maxBytes = maxBytes;
        openPart();
    }

    public List<Path> parts() { return parts; }

    private void openPart() throws IOException {
        Path path = first;
        if (!parts.isEmpty()) {
            String n = first.getFileName().toString().replaceFirst("\\.avi$", "");
            path = first.resolveSibling(n + "_part" + (parts.size() + 1) + ".avi");
        }
        parts.add(path);
        out = new RandomAccessFile(path.toFile(), "rw");
        out.setLength(0);
        frames = 0;
        largest = 0;
        out.write(header(0, 0, 0));
    }

    public void write(byte[] jpeg) throws IOException {
        if (out == null) throw new IOException("writer is closed");
        if (frames > 0 && out.getFilePointer() + jpeg.length + 16L * frames + 64 > maxBytes) {
            finishPart();
            openPart();
        }
        if (frames == sizes.length) sizes = java.util.Arrays.copyOf(sizes, frames * 2);
        ByteBuffer head = le(8);
        head.put("00dc".getBytes()).putInt(jpeg.length);
        out.write(head.array());
        out.write(jpeg);
        if ((jpeg.length & 1) != 0) out.write(0);
        sizes[frames++] = jpeg.length;
        largest = Math.max(largest, jpeg.length);
    }

    private void finishPart() throws IOException {
        long moviEnd = out.getFilePointer();
        ByteBuffer idx = le(8 + 16 * frames);
        idx.put("idx1".getBytes()).putInt(16 * frames);
        int offset = 4; // relative to the 'movi' tag
        for (int i = 0; i < frames; i++) {
            idx.put("00dc".getBytes()).putInt(0x10).putInt(offset).putInt(sizes[i]);
            offset += 8 + sizes[i] + (sizes[i] & 1);
        }
        out.write(idx.array());
        long end = out.getFilePointer();
        byte[] h = header(frames, (int) (end - 8), (int) (moviEnd - 220));
        out.seek(0);
        out.write(h);
        out.close();
    }

    /** 224 bytes: RIFF, hdrl (avih + one strl), and the start of the movi list. */
    private byte[] header(int count, int riffSize, int moviSize) {
        ByteBuffer b = le(224);
        tag(b, "RIFF").putInt(riffSize);
        tag(b, "AVI ");
        tag(b, "LIST").putInt(192);
        tag(b, "hdrl");
        tag(b, "avih").putInt(56);
        b.putInt(1_000_000 / fps).putInt(0).putInt(0).putInt(0x10).putInt(count).putInt(0).putInt(1)
                .putInt(largest).putInt(width).putInt(height).putInt(0).putInt(0).putInt(0).putInt(0);
        tag(b, "LIST").putInt(116);
        tag(b, "strl");
        tag(b, "strh").putInt(56);
        tag(b, "vids");
        tag(b, "MJPG").putInt(0).putInt(0).putInt(0).putInt(1).putInt(fps).putInt(0).putInt(count)
                .putInt(largest).putInt(-1).putInt(0);
        b.putShort((short) 0).putShort((short) 0).putShort((short) width).putShort((short) height);
        tag(b, "strf").putInt(40);
        b.putInt(40).putInt(width).putInt(height).putShort((short) 1).putShort((short) 24);
        tag(b, "MJPG").putInt(width * height * 3).putInt(0).putInt(0).putInt(0).putInt(0);
        tag(b, "LIST").putInt(moviSize);
        tag(b, "movi");
        return b.array();
    }

    private static ByteBuffer le(int n) { return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN); }
    private static ByteBuffer tag(ByteBuffer b, String s) { return b.put(s.getBytes()); }

    @Override public void close() throws IOException {
        if (out != null) {
            finishPart();
            out = null;
        }
    }
}
