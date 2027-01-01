package dev.rfilm.client.media;

import dev.rfilm.Rfilm;
import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.render.VideoTexture;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import net.minecraft.network.chat.Component;
import org.joml.Vector2i;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/// All methods must be called on the client (render) thread.
public final class MediaPlayer implements AutoCloseable {
    public enum Status {
        RESOLVING,
        READY,
        NEEDS_LOCAL_FILE,
        MISSING_FFMPEG,
        MISSING_YTDLP,
        ERROR
    }

    public enum SubtitleStatus {
        LOADING,
        READY,
        FAILED
    }

    private record Prepared(MediaInput input, MediaProbe probe, List<SubtitleTrack> tracks, @Nullable SubtitleTrack defaultTrack) {
    }

    private final MediaSource source;
    private final LongSupplier clock;
    private final BooleanSupplier frozen;
    private CompletableFuture<Prepared> preparing;
    private CompletableFuture<Subtitles> subtitles = CompletableFuture.completedFuture(Subtitles.EMPTY);
    private @Nullable String loadedTrackId;
    private @Nullable Prepared prepared;
    private Status status = Status.RESOLVING;
    private @Nullable Component error;
    private @Nullable Path ffmpeg;

    private @Nullable VideoDecoder video;
    private @Nullable AudioStream audio;
    private @Nullable VideoTexture texture;
    private volatile @Nullable PlaybackState activeState;
    private boolean wantVideo;
    private boolean wantAudio;
    private boolean stillShown;
    private float gain;
    private int restarts;
    private @Nullable CompletableFuture<YtDlpResolver.Resolved> refreshing;
    private long lastRefreshNanos = Long.MIN_VALUE / 2;
    private long audioRetryAtNanos;
    private boolean forceRestart;

    /// A stream that ends this long before the media does has failed (its URL stopped working).
    private static final long EARLY_END_MS = 3000;
    private static final long REFRESH_INTERVAL_NANOS = 10_000_000_000L;
    private static final long AUDIO_RETRY_NANOS = 1_000_000_000L;

    public MediaPlayer(MediaSource source, LongSupplier clock, BooleanSupplier frozen) {
        this.source = source;
        this.clock = clock;
        this.frozen = frozen;
        this.preparing = prepare();
    }

    public MediaSource source() {
        return source;
    }

    public Status status() {
        return status;
    }

    public @Nullable Component error() {
        return error;
    }

    public @Nullable VideoTexture texture() {
        return texture != null && texture.hasFrame() ? texture : null;
    }

    /// The subtitle to show at a playback position, following the player's subtitle settings.
    public @Nullable String subtitleAt(long positionMs) {
        if (!ClientConfig.get().subtitles || subtitleStatus() != SubtitleStatus.READY) {
            return null;
        }
        return subtitles.resultNow().textAt(positionMs - SubtitleChoices.offsetMs(source));
    }

    public SubtitleStatus subtitleStatus() {
        return switch (subtitles.state()) {
            case RUNNING -> SubtitleStatus.LOADING;
            case SUCCESS -> SubtitleStatus.READY;
            case FAILED, CANCELLED -> SubtitleStatus.FAILED;
        };
    }

    public List<SubtitleTrack> subtitleTracks() {
        return prepared == null ? List.of() : prepared.tracks();
    }

    public @Nullable SubtitleTrack subtitleTrack() {
        if (prepared == null) {
            return null;
        }
        String chosen = SubtitleChoices.trackId(source);
        for (SubtitleTrack track : prepared.tracks()) {
            if (track.id().equals(chosen)) {
                return track;
            }
        }
        return prepared.defaultTrack();
    }

    /// Choosing the current track again retries loading it if that failed.
    public void chooseSubtitleTrack(SubtitleTrack track) {
        SubtitleTrack current = subtitleTrack();
        if (current == null || !current.id().equals(track.id())) {
            SubtitleChoices.chooseTrack(source, track.id());
        } else if (subtitleStatus() == SubtitleStatus.FAILED) {
            loadedTrackId = null;
        }
    }

    /// Follows the chosen track, which another player of the same media may have changed.
    private void updateSubtitles() {
        SubtitleTrack track = subtitleTrack();
        if (track == null || !ClientConfig.get().subtitles || track.id().equals(loadedTrackId)) {
            return;
        }
        loadedTrackId = track.id();
        subtitles = CompletableFuture.supplyAsync(() -> {
            try {
                return track.load();
            } catch (Exception e) {
                Rfilm.LOGGER.warn("Could not load subtitles {} of {}", track.id(), source.location(), e);
                throw new CompletionException(e);
            }
        }, MediaExecutors.IO);
    }

    public double aspect() {
        if (prepared != null && prepared.probe().width() > 0 && prepared.probe().height() > 0) {
            return prepared.probe().width() / (double) prepared.probe().height();
        }
        return 16.0 / 9.0;
    }

    /// Retry after the player provided a missing local file (or after a failure).
    public void retry() {
        closeDecoders();
        prepared = null;
        loadedTrackId = null;
        subtitles = CompletableFuture.completedFuture(Subtitles.EMPTY);
        status = Status.RESOLVING;
        error = null;
        preparing = prepare();
    }

    private CompletableFuture<Prepared> prepare() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return doPrepare();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, MediaExecutors.IO);
    }

    private static final class StatusException extends Exception {
        final Status status;

        StatusException(Status status) {
            super(status.name(), null, false, false);
            this.status = status;
        }
    }

    private Prepared doPrepare() throws Exception {
        Optional<Path> ff = BinaryLocator.find(BinaryLocator.Tool.FFMPEG);
        if (ff.isEmpty()) {
            throw new StatusException(Status.MISSING_FFMPEG);
        }
        ffmpeg = ff.get();
        String language = ClientConfig.get().subtitleLanguage;
        if (source.kind() == MediaSource.Kind.LOCAL) {
            Optional<Path> file = LocalFileIndex.lookup(source.location());
            if (file.isEmpty()) {
                throw new StatusException(Status.NEEDS_LOCAL_FILE);
            }
            MediaProbe probe = MediaProbe.probe(ffmpeg, file.get().toString(), "");
            List<Path> sidecars = Subtitles.findSidecars(file.get());
            Path sidecar = Subtitles.pickSidecar(file.get(), sidecars, language);
            return new Prepared(new MediaInput(file.get().toString(), null, ""), probe, sidecars.stream().map(SubtitleTrack::ofFile).toList(),
                sidecar == null ? null : SubtitleTrack.ofFile(sidecar));
        }
        YtDlpResolver.Resolved r;
        try {
            r = YtDlpResolver.resolve(source.location()).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof YtDlpResolver.MissingYtDlpException) {
                throw new StatusException(Status.MISSING_YTDLP);
            }
            throw e;
        }
        MediaInput input = new MediaInput(r.videoUrl(), r.audioUrl(), r.headers());
        // yt-dlp's stream info is enough for regular videos; anything else (images, plain files) is probed.
        MediaProbe probe = r.width() > 0 && r.height() > 0 && r.durationMs() > 0
            ? new MediaProbe(r.durationMs(), r.width(), r.height(), r.fps() > 0 ? r.fps() : 30.0, true, true)
            : MediaProbe.probe(ffmpeg, r.videoUrl(), r.headers());
        return new Prepared(input, probe, r.subtitles(), YtDlpResolver.pickSubtitle(r.subtitles(), language));
    }

    private void pollPreparation() {
        if (prepared != null || !preparing.isDone()) {
            return;
        }
        try {
            prepared = preparing.join();
            status = Status.READY;
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            while (cause.getCause() != null && !(cause instanceof StatusException)) {
                cause = cause.getCause();
            }
            if (cause instanceof StatusException se) {
                status = se.status;
            } else {
                status = Status.ERROR;
                error = Component.translatable("message.rfilm.playback_error");
                Rfilm.LOGGER.warn("Could not open media {}", source.location(), cause);
            }
        }
    }

    public void update(PlaybackState state, boolean wantVideo, boolean wantAudio, float gain) {
        pollPreparation();
        this.gain = gain;
        if (audio != null) {
            audio.setGain(gain);
        }
        if (prepared == null) {
            return;
        }
        updateSubtitles();

        boolean demandChanged = wantVideo != this.wantVideo || wantAudio != this.wantAudio;
        this.wantVideo = wantVideo;
        this.wantAudio = wantAudio;

        if (prepared.probe().isStill()) {
            // An image looks the same whatever the playback position: decode it once and keep it.
            if (state.status() == PlaybackState.Status.STOPPED) {
                closeDecoders();
            } else if (wantVideo && video == null && texture() == null) {
                start(state, 0L, true);
            }
            activeState = state;
            return;
        }

        boolean anchorChanged = activeState == null || !sameTimeline(activeState, state);
        long target = state.positionAt(clock.getAsLong());
        pollRefresh();
        if (forceRestart) {
            forceRestart = false;
            anchorChanged = true;
        }

        switch (state.status()) {
            case PLAYING -> {
                boolean looped = video != null && target + 1000 < video.startMs();
                // A missing audio stream alone is restarted by watchStreams, without touching the video.
                if (anchorChanged || demandChanged || looped || (wantVideo && video == null)) {
                    start(state, target, false);
                }
            }
            // Started as if playing, so that the decoders buffer: their clock stands still until the wait is over.
            case WAITING -> {
                if (anchorChanged || demandChanged || (wantVideo && video == null)) {
                    start(state, target, false);
                }
            }
            case PAUSED, ENDED -> {
                if (audio != null) {
                    audio.close();
                    audio = null;
                }
                if (anchorChanged || (wantVideo && video == null && !stillShown)) {
                    start(state, state.positionAt(clock.getAsLong()), true);
                }
            }
            case STOPPED -> closeDecoders();
        }
        // Keep following the newest anchor even when it was close enough not to restart the decoders.
        activeState = state;
        if (state.isPlayingOrWaiting()) {
            watchStreams(state, target);
        }
    }

    /// Whether this player is ready for a waiting screen to start, or will never be. It only becomes ready while
    /// [#update] is given a waiting state.
    public boolean isReadyToStart() {
        if (status != Status.READY) {
            return status != Status.RESOLVING;
        }
        if (prepared == null || prepared.probe().isStill()) {
            return prepared != null;
        }
        boolean videoReady = !wantVideo || !prepared.probe().hasVideo() || (video != null && video.hasDecoded());
        // Audio that can't be started now is retried later, with or without waiting for it.
        boolean audioReady = audio == null ? !wantAudio || !prepared.probe().hasAudio() || !OpenAlGuard.available() : audio.isPrerolled();
        return videoReady && audioReady;
    }

    /// Recovers from streams that stopped: a lost OpenAL context (audio device change) only needs a new audio stream;
    /// a refused or prematurely ended network stream needs fresh URLs.
    private void watchStreams(PlaybackState state, long target) {
        if (prepared == null) {
            return;
        }
        boolean network = prepared.input().isNetwork();
        long duration = prepared.probe().durationMs();
        boolean endedEarly = duration > 0 && target < duration - EARLY_END_MS;
        boolean streamFailed = false;
        if (audio != null) {
            if (audio.failedOnHttp() || (audio.isExhausted() && endedEarly)) {
                streamFailed = true;
            } else if (audio.isDead()) {
                audio.close();
                audio = null;
                audioRetryAtNanos = System.nanoTime() + AUDIO_RETRY_NANOS;
            }
        } else if (wantAudio && prepared.probe().hasAudio() && OpenAlGuard.available() && System.nanoTime() >= audioRetryAtNanos) {
            startAudio(state, target);
        }
        if (video != null && (video.failedOnHttp() || (video.isFinished() && endedEarly && !prepared.probe().isStill()))) {
            streamFailed = true;
        }
        if (streamFailed && network) {
            refreshStreams();
        }
    }

    private void refreshStreams() {
        if (refreshing != null || System.nanoTime() - lastRefreshNanos < REFRESH_INTERVAL_NANOS) {
            return;
        }
        lastRefreshNanos = System.nanoTime();
        String log = (audio != null ? audio.errorOutput() : "") + (video != null ? video.errorOutput() : "");
        Rfilm.LOGGER.info("Stream of {} stopped, resolving it again{}", source.location(), log.isBlank() ? "" : ": " + log.strip());
        YtDlpResolver.invalidate(source.location());
        refreshing = YtDlpResolver.resolve(source.location());
    }

    private void pollRefresh() {
        if (refreshing == null || !refreshing.isDone()) {
            return;
        }
        try {
            YtDlpResolver.Resolved r = refreshing.join();
            if (prepared != null) {
                prepared = new Prepared(new MediaInput(r.videoUrl(), r.audioUrl(), r.headers()), prepared.probe(), r.subtitles(),
                    YtDlpResolver.pickSubtitle(r.subtitles(), ClientConfig.get().subtitleLanguage));
                forceRestart = true;
            }
        } catch (Exception e) {
            Rfilm.LOGGER.warn("Could not resolve {} again", source.location(), e);
        }
        refreshing = null;
    }

    private static final long SAME_TIMELINE_TOLERANCE_MS = 150;

    /// Whether switching from `a` to `b` can keep the running decoders: same status and looping, and the
    /// position they describe differs by less than [#SAME_TIMELINE_TOLERANCE_MS]. The clock-driven frame
    /// selection and audio drift correction absorb such small differences without restarting (which is audible).
    /// The end of a wait keeps them too, as long as playback starts where the wait was: that's what they buffered.
    static boolean sameTimeline(PlaybackState a, PlaybackState b) {
        boolean waitEnded = a.status() == PlaybackState.Status.WAITING && b.status() == PlaybackState.Status.PLAYING;
        if ((a.status() != b.status() && !waitEnded) || a.loop() != b.loop() || !Objects.equals(a.source(), b.source())) {
            return false;
        }
        long difference = switch (a.status()) {
            case PLAYING -> (a.anchorOffsetMs() - a.anchorWallMs()) - (b.anchorOffsetMs() - b.anchorWallMs());
            case WAITING, PAUSED, ENDED -> a.anchorOffsetMs() - b.anchorOffsetMs();
            case STOPPED -> 0L;
        };
        return Math.abs(difference) < SAME_TIMELINE_TOLERANCE_MS;
    }

    public float loudness() {
        return audio == null ? 0.0F : audio.loudness();
    }

    private void start(PlaybackState state, long positionMs, boolean stillFrame) {
        closeDecoders();
        stillShown = false;
        if (prepared == null || ffmpeg == null) {
            return;
        }
        MediaProbe probe = prepared.probe();
        try {
            if (wantVideo && probe.hasVideo()) {
                Vector2i size = outputSize(probe);
                video = new VideoDecoder(ffmpeg, prepared.input(), positionMs, size.x, size.y, Math.min(probe.fps(), 60.0),
                    ClientConfig.get().hardwareDecoding, stillFrame ? 1 : 0);
            }
            if (!stillFrame && wantAudio && probe.hasAudio()) {
                startAudio(state, positionMs);
            }
        } catch (IOException e) {
            Rfilm.LOGGER.warn("Could not start ffmpeg", e);
            status = Status.ERROR;
            error = Component.translatable("message.rfilm.playback_error");
        }
        if (++restarts > 50 && prepared.input().isNetwork()) {
            // Stream URLs from yt-dlp expire; re-resolve occasionally when restarting often.
            restarts = 0;
            YtDlpResolver.invalidate(source.location());
        }
    }

    private void startAudio(PlaybackState state, long positionMs) {
        if (prepared == null || ffmpeg == null || !OpenAlGuard.available()) {
            return;
        }
        PlaybackState anchor = state;
        try {
            audio = new AudioStream(ffmpeg, prepared.input(), positionMs, () -> {
                PlaybackState current = activeState;
                return (current != null ? current : anchor).positionAt(clock.getAsLong());
            }, frozen);
            audio.setGain(gain);
        } catch (IOException e) {
            Rfilm.LOGGER.warn("Could not start ffmpeg for audio", e);
        }
    }

    static Vector2i outputSize(MediaProbe probe) {
        int w = probe.width() > 0 ? probe.width() : 1280;
        int h = probe.height() > 0 ? probe.height() : 720;
        int maxH = ClientConfig.get().maxVideoHeight;
        double scale = Math.min(1.0, Math.min(maxH / (double) h, 3840.0 / w));
        w = Math.max(2, (int) Math.round(w * scale) & ~1);
        h = Math.max(2, (int) Math.round(h * scale) & ~1);
        return new Vector2i(w, h);
    }

    public void uploadFrame() {
        if (video == null || activeState == null || prepared == null) {
            return;
        }
        VideoDecoder.Frame frame;
        if (activeState.status() == PlaybackState.Status.PLAYING && !prepared.probe().isStill()) {
            frame = video.frameAt(activeState.positionAt(clock.getAsLong()));
        } else {
            frame = stillShown ? null : video.nextFrame();
            if (frame != null) {
                stillShown = true;
            }
        }
        if (frame == null) {
            return;
        }
        if (texture == null || texture.width() != video.width() || texture.height() != video.height()) {
            if (texture != null) {
                texture.close();
            }
            texture = new VideoTexture(video.width(), video.height());
        }
        texture.upload(frame.pixels);
        video.release(frame);
    }

    private void closeDecoders() {
        if (video != null) {
            video.close();
            video = null;
        }
        if (audio != null) {
            audio.close();
            audio = null;
        }
    }

    @Override
    public void close() {
        closeDecoders();
        preparing.cancel(true);
        if (refreshing != null) {
            refreshing.cancel(true);
        }
        if (texture != null) {
            texture.close();
            texture = null;
        }
    }
}
