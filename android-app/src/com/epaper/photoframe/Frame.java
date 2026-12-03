package com.epaper.photoframe;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;

final class Frame {
    static final int WIDTH = 800, HEIGHT = 480, SIZE = WIDTH * HEIGHT / 4;
    // SSD2677 GDEM0397F81 wire order: black, white, yellow, red.
    static final int[] COLORS = {0xff000000, 0xffffffff, 0xffffdf00, 0xffd61c18};

    static final int TRI_WIDTH = 176, TRI_HEIGHT = 264, TRI_PLANE = TRI_WIDTH * TRI_HEIGHT / 8;
    static final int TRI_SIZE = 2 * TRI_PLANE;
    private static final int[] TRI_COLORS = {COLORS[0], COLORS[1], COLORS[3]};

    enum Algorithm {
        DIRECT("清晰色块"), BAYER("有序抖动"), FLOYD_STEINBERG("照片细节 · Floyd–Steinberg");

        final String label;
        Algorithm(String label) { this.label = label; }
    }

    private static final int[] BAYER_4X4 = {
            0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5
    };

    static byte[] quantize(int[] pixels) {
        return quantize(pixels, false);
    }

    static byte[] quantize(int[] pixels, boolean tri) {
        return quantize(pixels, tri, Algorithm.DIRECT);
    }

    static byte[] quantize(int[] pixels, boolean tri, Algorithm algorithm) {
        int width = tri ? TRI_WIDTH : WIDTH;
        int height = tri ? TRI_HEIGHT : HEIGHT;
        if (pixels.length != width * height) throw new IllegalArgumentException("Invalid frame dimensions");
        int[] palette = tri ? TRI_COLORS : COLORS;
        byte[] packed = new byte[tri ? TRI_SIZE : SIZE];

        if (algorithm == Algorithm.FLOYD_STEINBERG) {
            diffuse(pixels, packed, width, height, palette, tri);
            return packed;
        }
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int code = nearest(pixel, palette);
            if (algorithm == Algorithm.BAYER && pixel != palette[code]) {
                int x = i % width, y = i / width;
                int delta = (BAYER_4X4[(y & 3) * 4 + (x & 3)] * 2 - 15) * 5;
                code = nearest(rgb(((pixel >> 16) & 255) + delta,
                        ((pixel >> 8) & 255) + delta, (pixel & 255) + delta), palette);
            }
            store(pixels, packed, i, code, palette, tri);
        }
        return packed;
    }

    private static void diffuse(int[] pixels, byte[] packed, int width, int height, int[] palette, boolean tri) {
        // One pixel of padding on either side absorbs error outside each row.
        int[] current = new int[(width + 2) * 3], next = new int[current.length];
        for (int y = 0; y < height; y++) {
            int step = (y & 1) == 0 ? 1 : -1;
            for (int x = step == 1 ? 0 : width - 1; x >= 0 && x < width; x += step) {
                int offset = (x + 1) * 3;
                int index = y * width + x;
                int original = pixels[index];
                int adjusted = rgb(((original >> 16) & 255) + current[offset] / 16,
                        ((original >> 8) & 255) + current[offset + 1] / 16,
                        (original & 255) + current[offset + 2] / 16);
                int code = nearest(adjusted, palette);
                int output = palette[code];
                store(pixels, packed, index, code, palette, tri);
                for (int channel = 0; channel < 3; channel++) {
                    int shift = 16 - channel * 8;
                    int error = ((adjusted >> shift) & 255) - ((output >> shift) & 255);
                    int pos = offset + channel;
                    current[pos + step * 3] += error * 7;
                    next[pos - step * 3] += error * 3;
                    next[pos] += error * 5;
                    next[pos + step * 3] += error;
                }
            }
            int[] previous = current;
            current = next;
            next = previous;
            java.util.Arrays.fill(next, 0);
        }
    }

    private static int rgb(int red, int green, int blue) {
        return 0xff000000 | (clamp(red) << 16) | (clamp(green) << 8) | clamp(blue);
    }

    private static int clamp(int component) {
        return Math.max(0, Math.min(255, component));
    }

    private static void store(int[] pixels, byte[] packed, int index, int code, int[] palette, boolean tri) {
        pixels[index] = palette[code];
        if (tri) {
            int mask = 0x80 >>> (index % 8);
            if (code == 0) packed[index / 8] |= (byte) mask;
            else if (code == 2) packed[TRI_PLANE + index / 8] |= (byte) mask;
        } else {
            packed[index / 4] |= (byte) (code << (6 - 2 * (index % 4)));
        }
    }

    static int[] unpack(byte[] frame) {
        if (frame.length == TRI_SIZE) {
            int[] pixels = new int[TRI_WIDTH * TRI_HEIGHT];
            for (int i = 0; i < pixels.length; i++) {
                int mask = 0x80 >>> (i % 8);
                int code = (frame[TRI_PLANE + i / 8] & mask) != 0 ? 2
                        : (frame[i / 8] & mask) != 0 ? 0 : 1;
                pixels[i] = TRI_COLORS[code];
            }
            return pixels;
        }
        if (frame.length != SIZE) throw new IllegalArgumentException("Invalid frame size");
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = COLORS[(frame[i / 4] >> (6 - 2 * (i % 4))) & 3];
        }
        return pixels;
    }

    private static int nearest(int pixel, int[] palette) {
        int best = 0, score = Integer.MAX_VALUE;
        for (int i = 0; i < palette.length; i++) {
            int dr = ((pixel >> 16) & 255) - ((palette[i] >> 16) & 255);
            int dg = ((pixel >> 8) & 255) - ((palette[i] >> 8) & 255);
            int db = (pixel & 255) - (palette[i] & 255);
            int distance = 2 * dr * dr + 4 * dg * dg + db * db;
            if (distance < score) {
                best = i;
                score = distance;
            }
        }
        return best;
    }

    static byte[] start(byte[] frame) {
        boolean tri = frame.length == TRI_SIZE;
        if (!tri && frame.length != SIZE) throw new IllegalArgumentException("Invalid frame size");
        CRC32 crc = new CRC32();
        crc.update(frame);
        return packet(15).put((byte) 1).put((byte) 1).putShort((short) (tri ? TRI_WIDTH : WIDTH))
                .putShort((short) (tri ? TRI_HEIGHT : HEIGHT)).put((byte) (tri ? 2 : 1)).putInt(frame.length)
                .putInt((int) crc.getValue()).array();
    }

    static byte[] data(byte[] frame, int sequence, int offset, int size) {
        return packet(3 + size).put((byte) 2).putShort((short) sequence)
                .put(frame, offset, size).array();
    }

    static int payload(int mtu) {
        return Math.min(241, Math.max(23, mtu) - 6);
    }

    static ByteBuffer packet(int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    record Status(int result, int state, int sequence, int received, int total) {
        static Status parse(byte[] packet) {
            if (packet.length != 13 || packet[0] != (byte) 0x80) return null;
            ByteBuffer buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
            buffer.get();
            return new Status(buffer.get() & 255, buffer.get() & 255,
                    buffer.getShort() & 65535, buffer.getInt(), buffer.getInt());
        }
    }
}
