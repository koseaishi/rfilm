package dev.rfilm.client;

import dev.rfilm.client.media.MediaProbe;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MediaProbeTest {
    @Test
    void parsesBanner() {
        MediaProbe p = MediaProbe.parse("""
            Input #0, matroska,webm, from 'clip.mkv':
              Duration: 00:01:02.50, start: 0.000000, bitrate: 1200 kb/s
              Stream #0:0(eng): Video: h264 (High), yuv420p(tv, bt709, progressive), 1920x1080 [SAR 1:1 DAR 16:9], 23.98 fps, 23.98 tbr, 1k tbn (default)
              Stream #0:1(eng): Audio: opus, 48000 Hz, stereo, fltp (default)
            """);
        assertEquals(62_500, p.durationMs());
        assertEquals(1920, p.width());
        assertEquals(1080, p.height());
        assertEquals(23.98, p.fps(), 1e-6);
        assertTrue(p.hasVideo());
        assertTrue(p.hasAudio());
    }

    @Test
    void durationBeyondIntMilliseconds() {
        MediaProbe p = MediaProbe.parse("  Duration: 600000:00:00.25, start: 0.000000, bitrate: 1 kb/s\n");
        assertEquals(600_000L * 3_600_000L + 250, p.durationMs());
    }

    @Test
    void audioOnlyAndCoverArt() {
        MediaProbe p = MediaProbe.parse("""
              Duration: 00:03:00.00, start: 0.025057, bitrate: 320 kb/s
              Stream #0:0: Audio: mp3, 44100 Hz, stereo, fltp, 320 kb/s
              Stream #0:1: Video: mjpeg (Baseline), yuvj420p(pc), 500x500, 90k tbr, 90k tbn (attached pic)
            """);
        assertEquals(180_000, p.durationMs());
        assertFalse(p.hasVideo());
        assertTrue(p.hasAudio());
    }
}
