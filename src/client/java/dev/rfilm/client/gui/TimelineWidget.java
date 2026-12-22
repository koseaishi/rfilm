package dev.rfilm.client.gui;

import dev.rfilm.client.RfilmColors;
import dev.rfilm.client.render.TimeFormat;
import dev.rfilm.network.RfilmPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;

public class TimelineWidget extends AbstractWidget {
    private final MediaTarget target;
    private double dragFraction = -1;

    public TimelineWidget(MediaTarget target, int x, int y, int width, int height) {
        super(x, y, width, height, Component.translatable("gui.rfilm.timeline"));
        this.target = target;
    }

    private double fraction() {
        if (dragFraction >= 0) {
            return dragFraction;
        }
        long duration = target.state().durationMs();
        return duration > 0 ? Math.clamp(target.position() / (double) duration, 0.0, 1.0) : 0.0;
    }

    private double fractionAt(double mouseX) {
        return Math.clamp((mouseX - getX()) / (double) getWidth(), 0.0, 1.0);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        int x0 = getX();
        int y0 = getY();
        int x1 = x0 + getWidth();
        int y1 = y0 + getHeight();
        int barY0 = y0 + getHeight() / 2 - 2;
        int barY1 = barY0 + 4;
        graphics.fill(x0, barY0, x1, barY1, CommonColors.DARK_GRAY);
        int head = x0 + (int) Math.round(fraction() * getWidth());
        graphics.fill(x0, barY0, head, barY1, RfilmColors.TIMELINE_PROGRESS);
        graphics.fill(head - 2, y0, head + 2, y1, (isHovered() || isFocused()) ? CommonColors.WHITE : RfilmColors.TIMELINE_PLAYHEAD);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        dragFraction = fractionAt(event.x());
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        dragFraction = fractionAt(event.x());
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        if (dragFraction < 0) {
            return;
        }
        long duration = target.state().durationMs();
        if (duration > 0) {
            target.control(RfilmPayloads.Action.SEEK, Math.round(dragFraction * duration));
        }
        dragFraction = -1;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.translatable("gui.rfilm.timeline.narration",
            TimeFormat.format(target.position()), TimeFormat.format(target.state().durationMs())));
    }
}
