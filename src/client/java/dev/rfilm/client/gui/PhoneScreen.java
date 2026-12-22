package dev.rfilm.client.gui;

import dev.rfilm.client.media.PhoneSession;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public class PhoneScreen extends MediaControlScreen {
    private static final int PHONE_BODY_COLOR = 0xFF1A1A1E;
    private static final int PHONE_BEZEL_COLOR = 0xFF2C2C33;

    public PhoneScreen() {
        super(MediaTarget.Phone.INSTANCE, Component.translatable("gui.rfilm.phone.title"));
    }

    @Override
    protected void init() {
        PhoneSession.setOpen(true);
        super.init();
    }

    @Override
    protected void drawVideo(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
        PhoneSession.render();
        graphics.fill(x0 - 8, y0 - 8, x1 + 8, y1 + 8, PHONE_BODY_COLOR);
        graphics.fill(x0 - 7, y0 - 7, x1 + 7, y1 + 7, PHONE_BEZEL_COLOR);
        super.drawVideo(graphics, x0, y0, x1, y1);
    }

    @Override
    public void removed() {
        PhoneSession.setOpen(false);
        super.removed();
    }
}
