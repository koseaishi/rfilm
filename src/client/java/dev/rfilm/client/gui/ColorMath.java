package dev.rfilm.client.gui;

import java.util.Locale;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/// HSV with every component in [0, 1], and RGB as 0xRRGGBB without alpha. HSV to RGB is [net.minecraft.util.Mth#hsvToRgb];
/// vanilla has nothing for the other way, and the JDK's `java.awt.Color` loads AWT, which does not mix with GLFW on macOS.
public final class ColorMath {
    private static final Pattern HEX = Pattern.compile("#?([0-9a-fA-F]{6})");

    private ColorMath() {
    }

    /// Returns {hue, saturation, value}. Grays have no hue of their own, so they get `fallbackHue`, and black gets
    /// `fallbackSaturation` too: that way the picker does not jump when the brightness is dragged to zero and back.
    public static float[] rgbToHsv(int rgb, float fallbackHue, float fallbackSaturation) {
        float r = (rgb >> 16 & 0xFF) / 255.0F;
        float g = (rgb >> 8 & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        float max = Math.max(r, Math.max(g, b));
        float delta = max - Math.min(r, Math.min(g, b));
        if (max == 0.0F) {
            return new float[]{fallbackHue, fallbackSaturation, 0.0F};
        }
        if (delta == 0.0F) {
            return new float[]{fallbackHue, 0.0F, max};
        }
        float hue;
        if (max == r) {
            hue = (g - b) / delta;
        } else if (max == g) {
            hue = (b - r) / delta + 2.0F;
        } else {
            hue = (r - g) / delta + 4.0F;
        }
        return new float[]{wrapHue(hue / 6.0F), delta / max, max};
    }

    /// Into [0, 1): [net.minecraft.util.Mth#hsvToRgb] gives a wrong color for a hue of exactly 1, which a slightly
    /// negative hue becomes once 1 is added in float.
    public static float wrapHue(float hue) {
        float wrapped = hue - (float) Math.floor(hue);
        return wrapped >= 1.0F ? 0.0F : wrapped;
    }

    public static OptionalInt parseHex(String text) {
        var matcher = HEX.matcher(text.strip());
        return matcher.matches() ? OptionalInt.of(Integer.parseInt(matcher.group(1), 16)) : OptionalInt.empty();
    }

    public static String formatHex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }
}
