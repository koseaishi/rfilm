package dev.rfilm.media;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaybackStateTest {
    private static final MediaSource CLIP = MediaSource.local("a".repeat(64), "clip.mp4", 1_000, 60_000);
    private static final MediaSource STREAM = MediaSource.online("https://example.com/v", "stream", 60_000);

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
    void nullSourceIsStopped() {
        PlaybackState s = new PlaybackState(null, PlaybackState.Status.PLAYING, -5, 0, 3.0F, false);
        assertEquals(PlaybackState.Status.STOPPED, s.status());
        assertEquals(0, s.anchorOffsetMs());
        assertEquals(1.0F, s.volume());
    }

    @Test
    void onlineMediaWaitsBeforePlaying() {
        PlaybackState waiting = PlaybackState.EMPTY.withSource(STREAM, 1_000);
        assertEquals(PlaybackState.Status.WAITING, waiting.status());
        assertEquals(0, waiting.positionAt(9_000), "the position stands still while waiting");
        assertSame(waiting, waiting.play(2_000), "pressing play again keeps waiting");
        assertFalse(waiting.waitExpiredAt(1_000 + PlaybackState.WAIT_TIMEOUT_MS - 1));
        assertTrue(waiting.waitExpiredAt(1_000 + PlaybackState.WAIT_TIMEOUT_MS));

        PlaybackState playing = waiting.finishWaiting(5_000);
        assertEquals(PlaybackState.Status.PLAYING, playing.status());
        assertEquals(0, playing.positionAt(5_000), "starts from where it waited");
        long started = playing.anchorWallMs();
        assertEquals(2_000, playing.positionAt(started + 2_000));
        assertFalse(playing.waitExpiredAt(started + PlaybackState.WAIT_TIMEOUT_MS));
    }

    @Test
    void controlsDuringAWait() {
        PlaybackState waiting = PlaybackState.EMPTY.withSource(STREAM, 1_000);
        PlaybackState paused = waiting.pause(4_000);
        assertEquals(PlaybackState.Status.PAUSED, paused.status());
        assertEquals(0, paused.anchorOffsetMs());

        PlaybackState seeked = waiting.seek(20_000, 4_000);
        assertEquals(PlaybackState.Status.WAITING, seeked.status());
        assertEquals(20_000, seeked.positionAt(9_000));
        assertNotEquals(waiting.anchorWallMs(), seeked.anchorWallMs(), "a seek starts a new wait");

        PlaybackState looping = waiting.withLoop(true, 4_000);
        assertEquals(waiting.anchorWallMs(), looping.anchorWallMs(), "looping keeps the wait");

        PlaybackState resumed = waiting.finishWaiting(2_000).pause(10_000).play(20_000);
        assertEquals(PlaybackState.Status.WAITING, resumed.status(), "resuming waits again");
        assertEquals(PlaybackState.Status.PLAYING, paused.withSource(CLIP, 0).status(), "local media plays at once");
    }

    @Test
    void sourceValidation() {
        assertTrue(CLIP.isValid());
        assertTrue(STREAM.isValid());
        assertFalse(MediaSource.online("file:///etc/passwd", "x", 0).isValid());
        assertTrue(MediaSource.local("a".repeat(64), "f.mp4", 10, 0).isValid());
        assertTrue(MediaSource.local("A".repeat(64), "f.mp4", 10, 0).isValid(), "factory normalizes case");
        assertFalse(new MediaSource(MediaSource.Kind.LOCAL, "A".repeat(64), "f.mp4", 0, 10).isValid());
        assertFalse(MediaSource.local("abc", "f.mp4", 10, 0).isValid());
    }
}
