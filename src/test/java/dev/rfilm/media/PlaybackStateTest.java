package dev.rfilm.media;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaybackStateTest {
    private static final MediaSource CLIP = MediaSource.online("https://example.com/v", "clip", 60_000);

    @Test
    void playingAdvancesWithWallClock() {
        PlaybackState s = PlaybackState.EMPTY.withSource(CLIP, 1_000);
        assertEquals(PlaybackState.Status.PLAYING, s.status());
        assertEquals(0, s.positionAt(1_000));
        assertEquals(5_000, s.positionAt(6_000));
    }

    @Test
    void pauseFreezesAndResumeContinues() {
        PlaybackState s = PlaybackState.EMPTY.withSource(CLIP, 0).pause(10_000);
        assertEquals(PlaybackState.Status.PAUSED, s.status());
        assertEquals(10_000, s.positionAt(50_000));
        s = s.play(100_000);
        assertEquals(10_000, s.positionAt(100_000));
        assertEquals(12_500, s.positionAt(102_500));
    }

    @Test
    void seekKeepsPlayingOrPaused() {
        PlaybackState playing = PlaybackState.EMPTY.withSource(CLIP, 0).seek(30_000, 5_000);
        assertEquals(PlaybackState.Status.PLAYING, playing.status());
        assertEquals(31_000, playing.positionAt(6_000));
        PlaybackState paused = PlaybackState.EMPTY.withSource(CLIP, 0).pause(1_000).seek(40_000, 2_000);
        assertEquals(PlaybackState.Status.PAUSED, paused.status());
        assertEquals(40_000, paused.positionAt(9_000));
    }

    @Test
    void clampsAtEndAndLoops() {
        PlaybackState s = PlaybackState.EMPTY.withSource(CLIP, 0);
        assertEquals(60_000, s.positionAt(90_000));
        assertTrue(s.hasFinishedAt(60_000));
        assertFalse(s.hasFinishedAt(59_999));
        PlaybackState looping = s.withLoop(true, 0);
        assertEquals(30_000, looping.positionAt(90_000));
        assertFalse(looping.hasFinishedAt(90_000));
    }

    @Test
    void restartAfterEnd() {
        PlaybackState ended = PlaybackState.EMPTY.withSource(CLIP, 0).end();
        PlaybackState again = ended.play(200_000);
        assertEquals(0, again.positionAt(200_000));
    }

    @Test
    void twoObserversAgree() {
        // Clients derive the same position from the same anchor whenever they look.
        PlaybackState s = PlaybackState.EMPTY.withSource(CLIP, 1_000).seek(12_345, 4_000);
        for (long t = 4_000; t < 40_000; t += 777) {
            assertEquals(s.positionAt(t), new PlaybackState(s.source(), s.status(), s.anchorOffsetMs(), s.anchorWallMs(), s.volume(), s.loop()).positionAt(t));
        }
    }

    @Test
    void nullSourceIsStopped() {
        PlaybackState s = new PlaybackState(null, PlaybackState.Status.PLAYING, -5, 0, 3.0F, false);
        assertEquals(PlaybackState.Status.STOPPED, s.status());
        assertEquals(0, s.anchorOffsetMs());
        assertEquals(1.0F, s.volume());
    }

    @Test
    void sourceValidation() {
        assertTrue(CLIP.isValid());
        assertFalse(MediaSource.online("file:///etc/passwd", "x", 0).isValid());
        assertTrue(MediaSource.local("a".repeat(64), "f.mp4", 10, 0).isValid());
        assertTrue(MediaSource.local("A".repeat(64), "f.mp4", 10, 0).isValid(), "factory normalizes case");
        assertFalse(new MediaSource(MediaSource.Kind.LOCAL, "A".repeat(64), "f.mp4", 0, 10).isValid());
        assertFalse(MediaSource.local("abc", "f.mp4", 10, 0).isValid());
    }
}
