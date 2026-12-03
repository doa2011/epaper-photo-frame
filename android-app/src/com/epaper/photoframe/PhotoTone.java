package com.epaper.photoframe;

final class PhotoTone {
    enum Control {
        BRIGHTNESS("亮度"), CONTRAST("对比度"), SATURATION("饱和度"),
        TEMPERATURE("色温"), SHADOWS("阴影"), HIGHLIGHTS("高光");

        final String label;

        Control(String label) {
            this.label = label;
        }
    }

    static boolean isNeutral(int[] values) {
        for (int value : values) {
            if (value != 0) return false;
        }
        return true;
    }

    static void apply(int[] pixels, int[] values) {
        if (isNeutral(values)) return;
        float brightness = values[Control.BRIGHTNESS.ordinal()] * .9f;
        float contrast = 1f + values[Control.CONTRAST.ordinal()] * .008f;
        float saturation = 1f + values[Control.SATURATION.ordinal()] / 100f;
        float warmth = values[Control.TEMPERATURE.ordinal()] * .48f;
        float shadows = values[Control.SHADOWS.ordinal()] * .75f;
        float highlights = values[Control.HIGHLIGHTS.ordinal()] * .75f;
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int alpha = pixel >>> 24;
            if (alpha == 0) {
                pixels[i] = 0xffffffff;
                continue;
            }
            int red = (pixel >>> 16) & 255;
            int green = (pixel >>> 8) & 255;
            int blue = pixel & 255;
            float luma = .2126f * red + .7152f * green + .0722f * blue;
            float light = luma / 255f;
            float darkWeight = 1f - light;
            float offset = brightness + shadows * darkWeight * darkWeight + highlights * light * light;
            float base = (luma - 128f) * contrast + 128f + offset;
            int r = overWhite(base + (red - luma) * saturation * contrast + warmth, alpha);
            int g = overWhite(base + (green - luma) * saturation * contrast, alpha);
            int b = overWhite(base + (blue - luma) * saturation * contrast - warmth, alpha);
            pixels[i] = 0xff000000 | (r << 16) | (g << 8) | b;
        }
    }

    private static int overWhite(float channel, int alpha) {
        int clipped = Math.max(0, Math.min(255, Math.round(channel)));
        return (clipped * alpha + 255 * (255 - alpha) + 127) / 255;
    }
}
