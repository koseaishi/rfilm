package dev.rfilm.client.gui;

import org.junit.jupiter.api.Test;

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

class ColorMathTest {
    private static final float EPSILON = 1.0e-6F;

    @Test
    void primariesAndSecondaries() {
        assertHsv(0.0F, 1.0F, 1.0F, 0xFF0000);
        assertHsv(1.0F / 6.0F, 1.0F, 1.0F, 0xFFFF00);
        assertHsv(2.0F / 6.0F, 1.0F, 1.0F, 0x00FF00);
        assertHsv(3.0F / 6.0F, 1.0F, 1.0F, 0x00FFFF);
        assertHsv(4.0F / 6.0F, 1.0F, 1.0F, 0x0000FF);
        assertHsv(5.0F / 6.0F, 1.0F, 1.0F, 0xFF00FF);
    }

    @Test
    void saturationAndValue() {
        assertHsv(0.0F, 127 / 255.0F, 1.0F, 0xFF8080);
        assertHsv(4.0F / 6.0F, 1.0F, 128 / 255.0F, 0x000080);
    }

    @Test
    void graysAndBlackKeepTheFallbacks() {
        assertHsv(0.4F, 0.0F, 1.0F, 0xFFFFFF);
        assertHsv(0.4F, 0.0F, 128 / 255.0F, 0x808080);
        assertHsv(0.4F, 0.8F, 0.0F, 0x000000);
    }

    @Test
    void huesStayBelowOne() {
        assertEquals(0.0F, ColorMath.wrapHue(1.0F));
        assertEquals(0.0F, ColorMath.wrapHue(-1.0e-9F), "a tiny negative hue rounds to 1 once wrapped");
        assertEquals(0.75F, ColorMath.wrapHue(-0.25F), EPSILON);
        assertEquals(0.25F, ColorMath.wrapHue(1.25F), EPSILON);
    }

    @Test
    void hexCodes() {
        assertEquals(OptionalInt.of(0x12ABEF), ColorMath.parseHex("#12abEF"));
        assertEquals(OptionalInt.of(0x12ABEF), ColorMath.parseHex(" 12ABEF "));
        assertEquals(OptionalInt.empty(), ColorMath.parseHex("#12ABE"));
        assertEquals(OptionalInt.empty(), ColorMath.parseHex("#12ABEG"));
        assertEquals(OptionalInt.empty(), ColorMath.parseHex(""));
        assertEquals("#00A0FF", ColorMath.formatHex(0x00A0FF));
        assertEquals("#00A0FF", ColorMath.formatHex(0xFF00A0FF), "alpha is dropped");
    }

    private static void assertHsv(float hue, float saturation, float value, int rgb) {
        assertArrayEquals(new float[]{hue, saturation, value}, ColorMath.rgbToHsv(rgb, 0.4F, 0.8F), EPSILON, () -> ColorMath.formatHex(rgb));
    }
}
