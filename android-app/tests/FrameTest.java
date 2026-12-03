package com.epaper.photoframe;

import java.util.Arrays;

public final class FrameTest {
    public static void main(String[] args) {
        int[] pixels = new int[Frame.WIDTH * Frame.HEIGHT];
        Arrays.fill(pixels, Frame.COLORS[0]);
        System.arraycopy(Frame.COLORS, 0, pixels, 0, Frame.COLORS.length);
        byte[] image = Frame.quantize(pixels);
        assert image.length == 96000;
        assert image[0] == 0x1b;
        assert image[1] == 0;
        assert Arrays.equals(pixels, Frame.unpack(image));
        byte[] start = Frame.start(new byte[Frame.SIZE]);
        assert Arrays.equals(start, new byte[]{1, 1, 0x20, 3, (byte) 0xe0, 1, 1,
                0, 0x77, 1, 0, 0x67, 0x1c, 0x5e, 0x5e});
        assert Arrays.equals(Frame.data(image, 0x1234, 0, 2), new byte[]{2, 0x34, 0x12, 0x1b, 0});
        assert Frame.payload(23) == 17;
        assert Frame.payload(247) == 241;
        assert Frame.payload(517) == 241;
        assert Frame.Status.parse(new byte[12]) == null;
        var status = Frame.Status.parse(new byte[]{(byte) 0x80, 0, 2, 0x34, 0x12, 0, 0x77, 1, 0, 0, 0x77, 1, 0});
        assert status.state() == 2 && status.sequence() == 0x1234;
        assert status.received() == Frame.SIZE && status.total() == Frame.SIZE;
        int[] triPixels = new int[Frame.TRI_WIDTH * Frame.TRI_HEIGHT];
        Arrays.fill(triPixels, Frame.COLORS[1]);
        triPixels[0] = Frame.COLORS[0];
        triPixels[1] = Frame.COLORS[3];
        byte[] triFrame = Frame.quantize(triPixels, true);
        assert triFrame.length == 11616;
        assert (triFrame[0] & 255) == 0x80;
        assert (triFrame[5808] & 255) == 0x40;
        assert Arrays.equals(triPixels, Frame.unpack(triFrame));
        byte[] triStart = Frame.start(triFrame);
        assert triStart[2] == (byte) 176 && triStart[3] == 0;
        assert triStart[4] == 8 && triStart[5] == 1 && triStart[6] == 2;
        System.out.println("PASS: WFT0190CZ22 two planes and START format");
        System.out.println("PASS: SSD2677 packing, CRC32, DATA framing, MTU and status");
    }
}
