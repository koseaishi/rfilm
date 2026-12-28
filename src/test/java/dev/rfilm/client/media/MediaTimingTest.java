package dev.rfilm.client.media;

import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MediaTimingTest {
    private static final MediaSource SOURCE = MediaSource.local("a".repeat(64), "v.mp4", 1_000L, 60_000L);
    private static final MediaSource STREAM = MediaSource.online("https://example.com/v", "v", 60_000L);

    @Test
    void predictionAndConfirmationAreTheSameTimeline() {
        PlaybackState paused = PlaybackState.EMPTY.withSource(SOURCE, 1_000L).pause(5_000L);
        // The client predicts PLAY at its estimate of server time; the server anchors it 40 ms later.
        PlaybackState predicted = paused.play(10_000L);
        PlaybackState confirmed = paused.play(10_040L);
        assertTrue(MediaPlayer.sameTimeline(predicted, confirmed));
        // Both describe the same position at the same time, so decoders need no restart.
        assertTrue(Math.abs(predicted.positionAt(20_000L) - confirmed.positionAt(20_000L)) <= 40);
    }

    @Test
    void realChangesAreDifferentTimelines() {
        PlaybackState playing = PlaybackState.EMPTY.withSource(SOURCE, 1_000L);
        assertFalse(MediaPlayer.sameTimeline(playing, playing.pause(2_000L)));
        assertFalse(MediaPlayer.sameTimeline(playing, playing.seek(30_000L, 2_000L)));
        assertFalse(MediaPlayer.sameTimeline(playing, playing.withLoop(true, 2_000L)));
        assertTrue(MediaPlayer.sameTimeline(playing, playing.withVolume(0.5F)));
    }

    @Test
    void decodersBufferedWhileWaitingKeepPlaying() {
        PlaybackState waiting = PlaybackState.EMPTY.withSource(STREAM, 1_000L).seek(10_000L, 2_000L);
        assertTrue(MediaPlayer.sameTimeline(waiting, waiting.finishWaiting(9_000L)));
        // The client predicts the wait at its own estimate of the server time.
        assertTrue(MediaPlayer.sameTimeline(waiting, PlaybackState.EMPTY.withSource(STREAM, 1_000L).seek(10_000L, 2_040L)));
        assertFalse(MediaPlayer.sameTimeline(waiting, waiting.seek(30_000L, 3_000L).finishWaiting(9_000L)));
    }

    @Test
    void imagesAreStill() {
        String banner = """
            Input #0, png_pipe, from 'picture.png':
              Duration: N/A, bitrate: N/A
              Stream #0:0: Video: png, rgba(pc, gbr/unknown/unknown), 1280x720, 25 fps, 25 tbr, 25 tbn
            """;
        MediaProbe probe = MediaProbe.parse(banner);
        assertTrue(probe.isStill());
        String video = """
            Input #0, mov,mp4,m4a,3gp,3g2,mj2, from 'clip.mp4':
              Duration: 00:00:03.00, start: 0.000000, bitrate: 133 kb/s
              Stream #0:0[0x1](und): Video: h264 (High) (avc1 / 0x31637661), yuv420p, 640x360, 30 fps, 30 tbr
              Stream #0:1[0x2](und): Audio: aac (LC) (mp4a / 0x6134706D), 44100 Hz, mono, fltp, 69 kb/s
            """;
        assertFalse(MediaProbe.parse(video).isStill());
    }
}
