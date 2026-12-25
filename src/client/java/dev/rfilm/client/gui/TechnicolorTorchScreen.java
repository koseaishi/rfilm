package dev.rfilm.client.gui;

import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import dev.rfilm.client.render.VideoTexture;
import dev.rfilm.network.RfilmPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.CommonColors;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.OptionalInt;

/// Picks the color of a technicolor torch: hue and saturation on a wheel, brightness on a slider beside it, or a typed
/// hex code. Nothing is sent until Done is pressed.
public class TechnicolorTorchScreen extends Screen {
    private static final int WHEEL_TEXTURE_SIZE = 256;
    private static final int MAX_WHEEL_SIZE = 120;
    private static final int GAP = 8;
    private static final int SLIDER_WIDTH = 12;
    private static final int COLUMN_WIDTH = 80;
    private static final int BUTTON_WIDTH = 98;
    private static final int MARKER_SIZE = 5;
    /// Markers are drawn dark on light colors and light on dark ones, so they stay visible on any color.
    private static final float MARKER_CONTRAST_THRESHOLD = 0.6F;

    /// The widget whose value [#rgb] reports. HSV to RGB loses precision (both ways are rounded to 8-bit channels),
    /// so a typed code is sent exactly as typed rather than through the HSV the wheel and slider show it with.
    private enum ChangedWidget {
        WHEEL,
        BRIGHTNESS_SLIDER,
        HEX_FIELD
    }

    private final BlockPos pos;
    /// The torch's own color starts out in the hex field, so pressing Done straight away leaves it unchanged.
    private ChangedWidget lastChanged = ChangedWidget.HEX_FIELD;
    private int typedRgb;
    private float hue;
    private float saturation;
    private float value;
    private @Nullable VideoTexture wheelTexture;
    private @Nullable EditBox hexBox;
    private boolean writingHexBox;
    private int wheelSize;
    private int left;
    private int top;

    public TechnicolorTorchScreen(BlockPos pos, int initialColor) {
        super(Component.translatable("gui.rfilm.torch.title"));
        this.pos = pos.immutable();
        typedRgb = initialColor & 0xFFFFFF;
        showOnHsvWidgets(typedRgb);
    }

    public int rgb() {
        return switch (lastChanged) {
            case WHEEL, BRIGHTNESS_SLIDER -> Mth.hsvToRgb(hue, saturation, value) & 0xFFFFFF;
            case HEX_FIELD -> typedRgb;
        };
    }

    private void showOnHsvWidgets(int rgb) {
        float[] hsv = ColorMath.rgbToHsv(rgb, hue, saturation);
        hue = hsv[0];
        saturation = hsv[1];
        value = hsv[2];
    }

    @Override
    protected void init() {
        if (wheelTexture == null) {
            wheelTexture = createWheelTexture();
        }
        wheelSize = Math.max(40, Math.min(MAX_WHEEL_SIZE, height - 90));
        int wheel = wheelSize;
        left = (width - (wheel + GAP + SLIDER_WIDTH + GAP * 2 + COLUMN_WIDTH)) / 2;
        top = (height - (wheel + GAP * 2 + 20)) / 2 + 6;
        addRenderableWidget(new HueSaturationWheel(left, top, wheel));
        int sliderX = left + wheel + GAP;
        addRenderableWidget(new BrightnessSlider(sliderX, top, wheel));

        int columnX = sliderX + SLIDER_WIDTH + GAP * 2;
        EditBox box = new EditBox(font, columnX, top + wheel - 20, COLUMN_WIDTH, 20, Component.translatable("gui.rfilm.torch.hex"));
        box.setMaxLength(7);
        box.setHint(Component.translatable("gui.rfilm.torch.hex_hint"));
        box.setResponder(this::onHexTyped);
        hexBox = addRenderableWidget(box);
        writeHexBox();
        setInitialFocus(box);

        int buttonsY = top + wheel + GAP * 2;
        int buttonsLeft = width / 2 - BUTTON_WIDTH - 2;
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, _ -> done()).bounds(buttonsLeft, buttonsY, BUTTON_WIDTH, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, _ -> onClose())
            .bounds(buttonsLeft + BUTTON_WIDTH + 4, buttonsY, BUTTON_WIDTH, 20).build());
    }

    private void onHexTyped(String text) {
        if (writingHexBox || hexBox == null) {
            return;
        }
        OptionalInt parsed = ColorMath.parseHex(text);
        hexBox.setTextColor(parsed.isPresent() || text.isEmpty() ? CommonColors.TEXT_GRAY : CommonColors.SOFT_RED);
        parsed.ifPresent(rgb -> {
            typedRgb = rgb;
            lastChanged = ChangedWidget.HEX_FIELD;
            showOnHsvWidgets(rgb);
        });
    }

    private void writeHexBox() {
        if (hexBox == null) {
            return;
        }
        writingHexBox = true;
        hexBox.setValue(ColorMath.formatHex(rgb()));
        hexBox.setTextColor(CommonColors.TEXT_GRAY);
        writingHexBox = false;
    }

    private void done() {
        ClientPlayNetworking.send(new RfilmPayloads.SetTorchColor(pos, rgb()));
        onClose();
    }

    @Override
    public void tick() {
        if (minecraft.level == null || !(minecraft.level.getBlockEntity(pos) instanceof TechnicolorTorchBlockEntity)) {
            onClose();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        int wheel = wheelSize;
        graphics.centeredText(font, title, width / 2, top - 18, CommonColors.WHITE);
        int columnX = left + wheel + GAP + SLIDER_WIDTH + GAP * 2;
        int previewBottom = top + wheel - 20 - GAP - font.lineHeight - 2;
        graphics.fill(columnX, top, columnX + COLUMN_WIDTH, previewBottom, ARGB.opaque(rgb()));
        graphics.outline(columnX - 1, top - 1, COLUMN_WIDTH + 2, previewBottom - top + 2, CommonColors.WHITE);
        graphics.text(font, Component.translatable("gui.rfilm.torch.hex"), columnX, top + wheel - 20 - font.lineHeight - 2, CommonColors.LIGHT_GRAY);
    }

    @Override
    public void removed() {
        if (wheelTexture != null) {
            wheelTexture.close();
            wheelTexture = null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /// The wheel at full brightness: drawing it tinted gray gives any other brightness, as HSV scales linearly with it.
    private static VideoTexture createWheelTexture() {
        VideoTexture texture = new VideoTexture(WHEEL_TEXTURE_SIZE, WHEEL_TEXTURE_SIZE);
        ByteBuffer pixels = MemoryUtil.memAlloc(WHEEL_TEXTURE_SIZE * WHEEL_TEXTURE_SIZE * 4);
        try {
            float radius = WHEEL_TEXTURE_SIZE / 2.0F;
            for (int y = 0; y < WHEEL_TEXTURE_SIZE; y++) {
                for (int x = 0; x < WHEEL_TEXTURE_SIZE; x++) {
                    float dx = x + 0.5F - radius;
                    float dy = y + 0.5F - radius;
                    float distance = (float) Math.sqrt(dx * dx + dy * dy);
                    int rgb = Mth.hsvToRgb(hueAt(dx, dy), Math.min(1.0F, distance / radius), 1.0F);
                    // A one texel ramp at the rim instead of a jagged edge.
                    float alpha = Math.clamp(radius - distance, 0.0F, 1.0F);
                    pixels.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) Math.round(alpha * 255.0F));
                }
            }
            pixels.flip();
            texture.upload(pixels);
        } finally {
            MemoryUtil.memFree(pixels);
        }
        return texture;
    }

    /// Red to the right, going counterclockwise through yellow and green as on most color wheels.
    private static float hueAt(double dx, double dy) {
        return ColorMath.wrapHue((float) (Math.atan2(-dy, dx) / (2.0 * Math.PI)));
    }

    private static int markerColor(int rgb) {
        float luminance = (0.299F * ARGB.red(rgb) + 0.587F * ARGB.green(rgb) + 0.114F * ARGB.blue(rgb)) / 255.0F;
        return luminance > MARKER_CONTRAST_THRESHOLD ? CommonColors.BLACK : CommonColors.WHITE;
    }

    private final class HueSaturationWheel extends AbstractWidget {
        HueSaturationWheel(int x, int y, int size) {
            super(x, y, size, size, Component.translatable("gui.rfilm.torch.wheel"));
        }

        private double radius() {
            return getWidth() / 2.0;
        }

        private double centerX() {
            return getX() + radius();
        }

        private double centerY() {
            return getY() + radius();
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            double dx = mouseX - centerX();
            double dy = mouseY - centerY();
            return super.isMouseOver(mouseX, mouseY) && dx * dx + dy * dy <= radius() * radius();
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            if (wheelTexture != null) {
                graphics.blit(GuiPipeline.TEXTURED, wheelTexture.id(), getX(), getY(), 0.0F, 0.0F, getWidth(), getHeight(),
                    WHEEL_TEXTURE_SIZE, WHEEL_TEXTURE_SIZE, WHEEL_TEXTURE_SIZE, WHEEL_TEXTURE_SIZE, ARGB.gray(value));
            }
            double angle = hue * 2.0 * Math.PI;
            int markerX = (int) Math.round(centerX() + Math.cos(angle) * saturation * radius());
            int markerY = (int) Math.round(centerY() - Math.sin(angle) * saturation * radius());
            graphics.outline(markerX - MARKER_SIZE / 2, markerY - MARKER_SIZE / 2, MARKER_SIZE, MARKER_SIZE, markerColor(rgb()));
        }

        private void pick(double mouseX, double mouseY) {
            double dx = mouseX - centerX();
            double dy = mouseY - centerY();
            hue = hueAt(dx, dy);
            saturation = (float) Math.min(1.0, Math.sqrt(dx * dx + dy * dy) / radius());
            lastChanged = ChangedWidget.WHEEL;
            writeHexBox();
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            pick(event.x(), event.y());
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double dx, double dy) {
            pick(event.x(), event.y());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, Component.translatable("gui.rfilm.torch.wheel.narration",
                Math.round(hue * 360.0F), Math.round(saturation * 100.0F)));
        }
    }

    private final class BrightnessSlider extends AbstractWidget {
        BrightnessSlider(int x, int y, int height) {
            super(x, y, SLIDER_WIDTH, height, Component.translatable("gui.rfilm.torch.brightness"));
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            int x0 = getX();
            int y0 = getY();
            int x1 = x0 + getWidth();
            int y1 = y0 + getHeight();
            graphics.fillGradient(x0, y0, x1, y1, ARGB.opaque(Mth.hsvToRgb(hue, saturation, 1.0F)), CommonColors.BLACK);
            graphics.outline(x0 - 1, y0 - 1, getWidth() + 2, getHeight() + 2, isHovered() || isFocused() ? CommonColors.WHITE : CommonColors.GRAY);
            int markerY = y1 - Math.round(value * getHeight());
            graphics.fill(x0 - 2, markerY - 1, x1 + 2, markerY + 1, markerColor(rgb()));
        }

        private void pick(double mouseY) {
            value = (float) Math.clamp((getY() + getHeight() - mouseY) / getHeight(), 0.0, 1.0);
            lastChanged = ChangedWidget.BRIGHTNESS_SLIDER;
            writeHexBox();
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            pick(event.y());
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double dx, double dy) {
            pick(event.y());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, Component.translatable("gui.rfilm.torch.brightness.narration", Math.round(value * 100.0F)));
        }
    }
}
