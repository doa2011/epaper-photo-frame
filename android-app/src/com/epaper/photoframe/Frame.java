package com.epaper.photoframe;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;

final class Frame {
    static final int WIDTH = 800, HEIGHT = 480, SIZE = WIDTH * HEIGHT / 4;
    // SSD2677 GDEM0397F81 wire order: black, white, yellow, red.
    static final int[] COLORS = {0xff000000, 0xffffffff, 0xffffdf00, 0xffd61c18};

    static byte[] quantize(int[] pixels) {
        if (pixels.length != WIDTH * HEIGHT) throw new IllegalArgumentException("Invalid frame dimensions");
        byte[] packed = new byte[SIZE];
        for (int i = 0; i < pixels.length; i++) {
            int code = nearest(pixels[i]);
            pixels[i] = COLORS[code];
            packed[i / 4] |= (byte) (code << (6 - 2 * (i % 4)));
        }
        return packed;
    }

    static int[] unpack(byte[] frame) {
        if (frame.length != SIZE) throw new IllegalArgumentException("Invalid frame size");
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = COLORS[(frame[i / 4] >> (6 - 2 * (i % 4))) & 3];
        }
        return pixels;
    }

    private static int nearest(int pixel) {
        int best = 0, score = Integer.MAX_VALUE;
        for (int i = 0; i < COLORS.length; i++) {
            int dr = ((pixel >> 16) & 255) - ((COLORS[i] >> 16) & 255);
            int dg = ((pixel >> 8) & 255) - ((COLORS[i] >> 8) & 255);
            int db = (pixel & 255) - (COLORS[i] & 255);
            int distance = 2 * dr * dr + 4 * dg * dg + db * db;
            if (distance < score) {
                best = i;
                score = distance;
            }
        }
        return best;
    }

    static byte[] start(byte[] frame) {
        if (frame.length != SIZE) throw new IllegalArgumentException("Invalid frame size");
        CRC32 crc = new CRC32();
        crc.update(frame);
        return packet(15).put((byte) 1).put((byte) 1).putShort((short) WIDTH)
                .putShort((short) HEIGHT).put((byte) 1).putInt(frame.length)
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
