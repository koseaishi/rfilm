package dev.rfilm.client;

import dev.rfilm.client.media.Subtitles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SubtitlesTest {
    @Test
    void srt() {
        Subtitles s = Subtitles.parse("""
            1
            00:00:01,000 --> 00:00:02,500
            Hello <i>there</i>

            2
            00:00:03,000 --> 00:00:04,000
            Line one
            Line two
            """, "srt");
        assertEquals(2, s.cues().size());
        assertNull(s.textAt(500));
        assertEquals("Hello there", s.textAt(1_500));
        assertEquals("Line one\nLine two", s.textAt(3_500));
        assertNull(s.textAt(4_000));
    }

    @Test
    void vttWithHeaderAndSettings() {
        Subtitles s = Subtitles.parse("""
            WEBVTT
            Kind: captions

            00:01.000 --> 00:02.000 align:start position:0%
            Short timestamps

            01:00:00.000 --> 01:00:01.000
            An hour in
            """, "vtt");
        assertEquals("Short timestamps", s.textAt(1_200));
        assertEquals("An hour in", s.textAt(3_600_500));
    }

    @Test
    void ass() {
        Subtitles s = Subtitles.parse("""
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\\i1}Hi{\\i0}, you\\Nthere
            """, "ass");
        assertEquals("Hi, you\nthere", s.textAt(1_500));
    }

    @Test
    void assTimesBeyondIntMilliseconds() {
        Subtitles s = Subtitles.parse("""
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,600000:00:00.00,600000:00:02.00,Default,,0,0,0,,Late
            """, "ass");
        assertEquals("Late", s.textAt(600_000L * 3_600_000L + 1_000));
    }

    @Test
    void byteOrderMarkIsIgnored() {
        Subtitles s = Subtitles.parse("\uFEFF1\n00:00:01,000 --> 00:00:02,000\nHello\n", "srt");
        assertEquals("Hello", s.textAt(1_500));
    }

    @Test
    void sidecarLookup(@TempDir Path dir) throws IOException {
        Path video = Files.writeString(dir.resolve("movie.mkv"), "");
        assertNull(Subtitles.findSidecar(video, "en"));
        Files.writeString(dir.resolve("movie.fr.srt"), "");
        assertEquals(dir.resolve("movie.fr.srt"), Subtitles.findSidecar(video, "en"));
        Files.writeString(dir.resolve("movie.srt"), "");
        assertEquals(dir.resolve("movie.srt"), Subtitles.findSidecar(video, "en"));
        Files.writeString(dir.resolve("movie.en.vtt"), "");
        assertEquals(dir.resolve("movie.en.vtt"), Subtitles.findSidecar(video, "en"));
    }
}
