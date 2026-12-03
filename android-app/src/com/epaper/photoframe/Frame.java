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

    static byte[] quantize(int[] pixels, boolean tri) {
        if (!tri) return quantize(pixels);
        if (pixels.length != TRI_WIDTH * TRI_HEIGHT) throw new IllegalArgumentException("Invalid tri-color dimensions");
        byte[] packed = new byte[TRI_SIZE];
        for (int i = 0; i < pixels.length; i++) {
            int code = nearest(pixels[i], TRI_COLORS);
            pixels[i] = TRI_COLORS[code];
            int mask = 0x80 >>> (i % 8);
            if (code == 0) packed[i / 8] |= (byte) mask;
            else if (code == 2) packed[TRI_PLANE + i / 8] |= (byte) mask;
        }
        return packed;
    }

    static byte[] quantize(int[] pixels) {
        if (pixels.length != WIDTH * HEIGHT) throw new IllegalArgumentException("Invalid frame dimensions");
        byte[] packed = new byte[SIZE];
        for (int i = 0; i < pixels.length; i++) {
            int code = nearest(pixels[i], COLORS);
            pixels[i] = COLORS[code];
            packed[i / 4] |= (byte) (code << (6 - 2 * (i % 4)));
        }
        return packed;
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
