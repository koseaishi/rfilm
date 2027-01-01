package dev.rfilm.client;

import com.google.gson.JsonParser;
import dev.rfilm.client.media.SubtitleTrack;
import dev.rfilm.client.media.YtDlpResolver;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class YtDlpResolverTest {
    @Test
    void separateStreams() throws Exception {
        var info = JsonParser.parseString("""
            {"title": "A video", "duration": 125.5,
             "requested_formats": [
               {"url": "https://v/video", "vcodec": "vp9", "width": 1280, "height": 720, "fps": 30, "available_at": 1700000000,
                "http_headers": {"User-Agent": "UA", "Referer": "https://r"}},
               {"url": "https://v/audio", "vcodec": "none", "acodec": "opus", "available_at": 1700000006}],
             "subtitles": {"de": [{"ext": "vtt", "url": "https://s/de"}], "en-GB": [{"ext": "json3", "url": "x"}, {"ext": "vtt", "url": "https://s/en"}]},
             "automatic_captions": {"de": [{"ext": "vtt", "url": "https://s/auto-de"}],
               "fr": [{"ext": "vtt", "url": "https://s/playlist", "protocol": "m3u8_native"}, {"ext": "vtt", "url": "https://s/auto-fr", "name": "French"}],
               "sv-orig": [{"ext": "vtt", "url": "https://s/auto-sv", "name": "Swedish (Original)"}]}}
            """).getAsJsonObject();
        YtDlpResolver.Resolved r = YtDlpResolver.parse(info, "en");
        assertEquals("A video", r.title());
        assertEquals(125_500, r.durationMs());
        assertEquals("https://v/video", r.videoUrl());
        assertEquals("https://v/audio", r.audioUrl());
        assertEquals(1280, r.width());
        assertEquals(720, r.height());
        assertTrue(r.headers().contains("User-Agent: UA\r\n"));
        // Both streams are needed, so the later of the two is when playback can start.
        assertEquals(1_700_000_006_000L, r.availableAtMs());
        // The preferred language comes first, and automatic captions last, without the languages that have manual subtitles.
        assertEquals(List.of(
            new SubtitleTrack("en-GB", "en-GB", false, "https://s/en"),
            new SubtitleTrack("de", "de", false, "https://s/de"),
            new SubtitleTrack("sv-orig", "Swedish (Original)", true, "https://s/auto-sv"),
            new SubtitleTrack("fr", "French", true, "https://s/auto-fr")
        ), r.subtitles());
        assertEquals(r.subtitles().get(0), YtDlpResolver.pickSubtitle(r.subtitles(), "en"));
        assertEquals(r.subtitles().get(1), YtDlpResolver.pickSubtitle(r.subtitles(), "de"));
        assertNull(YtDlpResolver.pickSubtitle(r.subtitles(), "ja"));
    }

    @Test
    void combinedStream() throws Exception {
        var info = JsonParser.parseString("""
            {"title": "Combined", "url": "https://v/both", "width": 640, "height": 360}
            """).getAsJsonObject();
        YtDlpResolver.Resolved r = YtDlpResolver.parse(info, "en");
        assertEquals("https://v/both", r.videoUrl());
        assertNull(r.audioUrl());
        assertEquals(0, r.durationMs());
        assertEquals(0, r.availableAtMs());
    }

    @Test
    void missingUrl() {
        var info = JsonParser.parseString("{\"title\": \"x\"}").getAsJsonObject();
        assertThrows(YtDlpResolver.ResolveException.class, () -> YtDlpResolver.parse(info, "en"));
    }

    @Test
    void languageMatching() {
        assertTrue(YtDlpResolver.matches("en-GB", "en"));
        assertTrue(YtDlpResolver.matches("EN", "en"));
        assertTrue(!YtDlpResolver.matches("eng", "en"));
    }
}
