package com.epaper.photoframe;

import java.util.Arrays;

public final class FrameTest {
    private static void testAlgorithms(boolean tri) {
        int width = tri ? Frame.TRI_WIDTH : Frame.WIDTH;
        int height = tri ? Frame.TRI_HEIGHT : Frame.HEIGHT;
        int[] gradient = new int[width * height];
        for (int i = 0; i < gradient.length; i++) {
            int gray = i % width * 255 / (width - 1);
            gradient[i] = 0xff000000 | gray * 0x010101;
        }
        byte[] direct = Frame.quantize(gradient.clone(), tri);
        for (Frame.Algorithm algorithm : Frame.Algorithm.values()) {
            int[] preview = gradient.clone();
            byte[] packed = Frame.quantize(preview, tri, algorithm);
            assert packed.length == (tri ? Frame.TRI_SIZE : Frame.SIZE);
            assert Arrays.equals(preview, Frame.unpack(packed));
            assert Arrays.equals(packed, Frame.quantize(gradient.clone(), tri, algorithm));
            if (algorithm != Frame.Algorithm.DIRECT) assert !Arrays.equals(direct, packed);
            for (int color : Frame.COLORS) {
                if (tri && color == Frame.COLORS[2]) continue;
                int[] solid = new int[gradient.length];
                Arrays.fill(solid, color);
                assert Arrays.equals(Frame.quantize(solid.clone(), tri), Frame.quantize(solid, tri, algorithm));
            }
        }
    }

    private static void testPhotoTones() {
        int[] tone = new int[PhotoTone.Control.values().length];
        int[] original = {0xff404040, 0xffc0c0c0, 0xffc03020, 0xffffffff};
        int[] pixels = original.clone();
        PhotoTone.apply(pixels, tone);
        assert Arrays.equals(original, pixels);

        tone[PhotoTone.Control.BRIGHTNESS.ordinal()] = 30;
        pixels[3] = 0;
        PhotoTone.apply(pixels, tone);
        assert (pixels[0] & 255) > 64 && (pixels[1] & 255) > 192;
        assert pixels[3] == 0xffffffff;

        Arrays.fill(tone, 0);
        tone[PhotoTone.Control.SATURATION.ordinal()] = -100;
        pixels = original.clone();
        PhotoTone.apply(pixels, tone);
        int gray = pixels[2] & 255;
        assert pixels[2] == (0xff000000 | gray * 0x010101);

        Arrays.fill(tone, 0);
        tone[PhotoTone.Control.SHADOWS.ordinal()] = 50;
        pixels = original.clone();
        PhotoTone.apply(pixels, tone);
        assert (pixels[0] & 255) - 64 > (pixels[1] & 255) - 192;

        Arrays.fill(tone, 0);
        tone[PhotoTone.Control.HIGHLIGHTS.ordinal()] = -50;
        pixels = original.clone();
        PhotoTone.apply(pixels, tone);
        assert 192 - (pixels[1] & 255) > 64 - (pixels[0] & 255);
        System.out.println("PASS: photo tone adjustment, neutral output and white padding");
    }

    public static void main(String[] args) {
        testPhotoTones();
        testAlgorithms(false);
        testAlgorithms(true);
        System.out.println("PASS: all three algorithms on both panel formats");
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
