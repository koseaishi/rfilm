package dev.rfilm.client.gui;

import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.media.SubtitleTrack;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;

import java.util.List;

public class SubtitleTrackScreen extends MediaScreen {
    private final Screen parent;

    public SubtitleTrackScreen(Screen parent, MediaTarget target) {
        super(target, Component.translatable("gui.rfilm.subtitles.tracks"));
        this.parent = parent;
    }

    static Component nameOf(SubtitleTrack track) {
        return track.automatic() ? Component.translatable("gui.rfilm.subtitles.track.automatic", track.name()) : Component.literal(track.name());
    }

    @Override
    protected void init() {
        super.init();
        TrackList list = addRenderableWidget(new TrackList());
        setInitialFocus(list);
        int w = Math.min(200, width - 20);
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, _ -> onClose()).bounds((width - w) / 2, height - 26, w, 20).build());
    }

    private void choose(SubtitleTrack track) {
        MediaPlayer player = target.player();
        if (player != null) {
            player.chooseSubtitleTrack(track);
            ClientConfig config = ClientConfig.get();
            if (!config.subtitles) {
                config.subtitles = true;
                config.save();
            }
        }
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private final class TrackList extends ObjectSelectionList<TrackEntry> {
        TrackList() {
            super(SubtitleTrackScreen.this.minecraft, SubtitleTrackScreen.this.width, SubtitleTrackScreen.this.height - 56, 24, 18);
            MediaPlayer player = target.player();
            List<SubtitleTrack> tracks = player == null ? List.of() : player.subtitleTracks();
            SubtitleTrack current = player == null ? null : player.subtitleTrack();
            for (SubtitleTrack track : tracks) {
                TrackEntry entry = new TrackEntry(track);
                addEntry(entry);
                if (track.equals(current)) {
                    setSelected(entry);
                }
            }
            TrackEntry selected = getSelected();
            if (selected != null) {
                centerScrollOn(selected);
            }
        }

        @Override
        public int getRowWidth() {
            return Math.min(300, width - 40);
        }
    }

    private final class TrackEntry extends ObjectSelectionList.Entry<TrackEntry> {
        private final SubtitleTrack track;

        TrackEntry(SubtitleTrack track) {
            this.track = track;
        }

        @Override
        public Component getNarration() {
            return Component.translatable("narrator.select", nameOf(track));
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            String name = font.plainSubstrByWidth(nameOf(track).getString(), getContentWidth());
            graphics.centeredText(font, name, getContentXMiddle(), getContentYMiddle() - font.lineHeight / 2, hovered ? CommonColors.YELLOW : CommonColors.WHITE);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            choose(track);
            return true;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (event.isSelection()) {
                choose(track);
                return true;
            }
            return super.keyPressed(event);
        }
    }
}
