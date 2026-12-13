package dev.rfilm.client.media;

import dev.rfilm.Rfilm;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/// Plays the audio of a media input: an ffmpeg process decodes it to 48 kHz stereo PCM, which is streamed through an
/// OpenAL source. The source is listener-relative so the stereo image is kept as is; distance falloff is applied
/// through the gain.
///
/// The stream follows the synced clock (`targetMs`):
///
/// - Start (and recovery after an underrun) is sample accurate: audio before the target is discarded, a few
///   buffers are queued, and the source starts exactly when the target reaches the first queued sample.
/// - While playing, the played position is compared with the target and small differences (sound card clock drift,
///   clock estimate adjustments) are corrected smoothly by playing very slightly faster or slower. Only large
///   differences cause a hard resync. Samples are never cut or padded mid-stream, which would be audible.
/// - While `frozen` (singleplayer game paused) the source is paused.
///
/// All OpenAL calls go through [OpenAlGuard], so the game can destroy its context at any time.
public final class AudioStream implements AutoCloseable {
    public static final int SAMPLE_RATE = 48_000;
    private static final int CHANNELS = 2;
    private static final int BYTES_PER_FRAME = CHANNELS * 2;
    private static final int BUFFER_MS = 40;
    private static final int BUFFER_FRAMES = SAMPLE_RATE * BUFFER_MS / 1000;
    private static final int BUFFER_COUNT = 8;
    /// Head start given to pre-rolling, so the buffers are filled before the target reaches them.
    private static final long PREROLL_MS = 120;
    /// Differences below this are left alone.
    private static final double DEAD_ZONE_MS = 12;
    /// Differences above this are fixed by a hard resync instead of a speed change.
    private static final double HARD_RESYNC_MS = 300;
    /// Maximum speed change for smooth correction (2 %: inaudible for speech and music).
    private static final double MAX_PITCH_DEVIATION = 0.02;
    /// Gains above 1 are allowed (large speakers up close).
    public static final float MAX_GAIN = 4.0F;

    private final Process process;
    private final Thread feeder;
    private final long startMs;
    private final LongSupplier targetMs;
    private final BooleanSupplier frozen;
    private final int alGeneration = OpenAlGuard.generation();
    private final StderrTail stderr;
    private volatile float gain;
    private volatile float loudness;
    private volatile boolean closed;
    private volatile boolean dead;
    private volatile boolean exhausted;

    // Feeder thread state.
    private int source;
    private final int[] buffers = new int[BUFFER_COUNT];
    private final List<Integer> free = new ArrayList<>();
    private final ArrayDeque<int[]> queued = new ArrayDeque<>(); // {buffer, frames}
    private final Map<Integer, Float> bufferLoudness = new HashMap<>();
    private long readFrames;      // frames consumed from ffmpeg (queued or discarded)
    private long queueHeadFrame;  // media frame of the first sample in the OpenAL queue
    private boolean eof;
    private double smoothedDrift;

    public AudioStream(Path ffmpeg, MediaInput input, long startMs, LongSupplier targetMs, BooleanSupplier frozen) throws IOException {
        this.startMs = startMs;
        this.targetMs = targetMs;
        this.frozen = frozen;
        List<String> cmd = new ArrayList<>(List.of(ffmpeg.toString(), "-hide_banner", "-loglevel", "error", "-nostdin"));
        if (!input.headers().isEmpty()) {
            cmd.add("-headers");
            cmd.add(input.headers());
        }
        if (input.isNetwork()) {
            cmd.addAll(List.of("-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "5"));
        }
        if (startMs > 0) {
            cmd.add("-ss");
            cmd.add(String.format(Locale.ROOT, "%.3f", startMs / 1000.0));
        }
        cmd.add("-i");
        cmd.add(input.audioOrVideo());
        cmd.addAll(List.of("-map", "0:a:0?", "-vn", "-sn", "-ac", "2", "-ar", Integer.toString(SAMPLE_RATE), "-f", "s16le", "pipe:1"));
        this.process = new ProcessBuilder(cmd).start();
        this.stderr = StderrTail.attach(process, "rfilm-audio-log");
        this.feeder = new Thread(this::run, "rfilm-audio");
        this.feeder.setDaemon(true);
        this.feeder.start();
    }

    public void setGain(float gain) {
        this.gain = gain;
    }

    /// RMS level (0..1, before gain) of the audio being played right now.
    public float loudness() {
        return loudness;
    }

    /// Whether the stream stopped for good (OpenAL context lost or an error); a new stream is needed for sound.
    public boolean isDead() {
        return dead;
    }

    /// Whether ffmpeg delivered everything it is going to and all of it has been played.
    public boolean isExhausted() {
        return exhausted;
    }

    /// Whether ffmpeg reported a refused HTTP request (such as an expired or limited stream URL).
    public boolean failedOnHttp() {
        return stderr.showsHttpError();
    }

    /// ffmpeg's last error output, for the log.
    public String errorOutput() {
        return stderr.text();
    }

    private static long framesToMs(long frames) {
        return frames * 1000L / SAMPLE_RATE;
    }

    private static long msToFrames(long ms) {
        return ms * SAMPLE_RATE / 1000L;
    }

    private <T> T al(java.util.function.Supplier<T> calls) {
        return OpenAlGuard.call(alGeneration, calls);
    }

    private void al(Runnable calls) {
        OpenAlGuard.run(alGeneration, calls);
    }

    private void run() {
        ByteBuffer pcm = MemoryUtil.memAlloc(BUFFER_FRAMES * BYTES_PER_FRAME).order(ByteOrder.LITTLE_ENDIAN);
        byte[] chunk = new byte[BUFFER_FRAMES * BYTES_PER_FRAME];
        boolean contextLost = false;
        try (InputStream in = process.getInputStream()) {
            boolean created = al(() -> {
                source = AL10.alGenSources();
                AL10.alGenBuffers(buffers);
                if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                    return false;
                }
                AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
                AL10.alSource3f(source, AL10.AL_POSITION, 0, 0, 0);
                AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0);
                AL10.alSourcef(source, AL10.AL_MAX_GAIN, MAX_GAIN);
                return true;
            });
            if (!created) {
                Rfilm.LOGGER.warn("Could not create an OpenAL source for media audio");
                return;
            }
            for (int b : buffers) {
                free.add(b);
            }

            preroll(in, chunk, pcm);
            boolean pausedForFreeze = false;
            while (!closed) {
                if (frozen.getAsBoolean()) {
                    if (!pausedForFreeze) {
                        al(() -> {
                            if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) {
                                AL10.alSourcePause(source);
                            }
                        });
                        pausedForFreeze = true;
                    }
                    loudness = 0;
                    Thread.sleep(10);
                    continue;
                }
                if (pausedForFreeze) {
                    pausedForFreeze = false;
                    al(() -> AL10.alSourcePlay(source));
                }

                int state = al(() -> {
                    AL10.alSourcef(source, AL10.AL_GAIN, gain);
                    unqueueProcessed();
                    return AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
                });
                if (state != AL10.AL_PLAYING) {
                    if (eof && queued.isEmpty()) {
                        loudness = 0;
                        exhausted = true;
                        Thread.sleep(20);
                        continue;
                    }
                    // Underrun: start again in sync.
                    al(this::resetQueue);
                    preroll(in, chunk, pcm);
                    continue;
                }

                correctDrift();
                Integer current = al(() -> AL10.alGetSourcei(source, AL10.AL_BUFFER));
                loudness = bufferLoudness.getOrDefault(current, 0.0F);

                if (!free.isEmpty() && !eof) {
                    queueChunk(in, chunk, pcm);
                } else {
                    Thread.sleep(5);
                }
            }
        } catch (OpenAlGuard.ContextLost e) {
            // The game destroyed the context (quit or audio device change); its sources went with it.
            contextLost = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            if (!closed) {
                Rfilm.LOGGER.debug("Audio pipe closed", e);
            }
        } catch (Throwable t) {
            Rfilm.LOGGER.warn("Media audio stopped", t);
        } finally {
            dead = true;
            loudness = 0;
            if (source != 0 && !contextLost) {
                try {
                    al(() -> {
                        AL10.alSourceStop(source);
                        AL10.alSourcei(source, AL10.AL_BUFFER, 0);
                        AL10.alDeleteSources(source);
                        AL10.alDeleteBuffers(buffers);
                    });
                } catch (OpenAlGuard.ContextLost ignored) {
                    // Already gone with the context.
                }
            }
            MemoryUtil.memFree(pcm);
        }
    }

    /// Played media position compared to the target, smoothed; adjusts the playback speed or resyncs.
    private void correctDrift() throws InterruptedException {
        int sampleOffset = al(() -> AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET));
        long played = startMs + framesToMs(queueHeadFrame + sampleOffset);
        double drift = played - targetMs.getAsLong();
        smoothedDrift = smoothedDrift * 0.9 + drift * 0.1;
        if (Math.abs(drift) > HARD_RESYNC_MS) {
            if (drift > 0) {
                // Ahead (the clock estimate moved back): hold until the target catches up.
                al(() -> AL10.alSourcePause(source));
                long until = System.nanoTime() + (long) (drift * 1_000_000L);
                while (!closed && System.nanoTime() < until) {
                    Thread.sleep(2);
                }
                al(() -> AL10.alSourcePlay(source));
            } else {
                // Behind: drop the queue and pre-roll at the target again (discarding what is skipped).
                al(() -> {
                    AL10.alSourceStop(source);
                    unqueueProcessed();
                    resetQueue();
                });
            }
            smoothedDrift = 0;
            al(() -> AL10.alSourcef(source, AL10.AL_PITCH, 1.0F));
            return;
        }
        double pitch = 1.0;
        if (Math.abs(smoothedDrift) > DEAD_ZONE_MS) {
            // Remove the difference over roughly two seconds.
            pitch = 1.0 - Math.clamp(smoothedDrift / 2000.0, -MAX_PITCH_DEVIATION, MAX_PITCH_DEVIATION);
        }
        float p = (float) pitch;
        al(() -> AL10.alSourcef(source, AL10.AL_PITCH, p));
    }

    /// Fills the (stopped, empty) source so that playback starts exactly at the target: audio before the start point is
    /// discarded, the buffers are queued, and the source is started when the target reaches the first queued sample.
    private void preroll(InputStream in, byte[] chunk, ByteBuffer pcm) throws IOException, InterruptedException {
        while (!closed) {
            long startPoint = targetMs.getAsLong() + PREROLL_MS;
            long startFrame = msToFrames(startPoint - startMs);
            if (readFrames < startFrame) {
                long skipped = skip(in, chunk, (startFrame - readFrames) * BYTES_PER_FRAME) / BYTES_PER_FRAME;
                readFrames += skipped;
                if (readFrames < startFrame) {
                    eof = true;
                    return;
                }
            }
            queueHeadFrame = readFrames;
            while (!free.isEmpty() && !eof && !closed) {
                queueChunk(in, chunk, pcm);
            }
            if (queued.isEmpty()) {
                return;
            }

            long headMs = startMs + framesToMs(queueHeadFrame);
            while (!closed && (frozen.getAsBoolean() || targetMs.getAsLong() < headMs)) {
                Thread.sleep(1);
            }
            long late = targetMs.getAsLong() - headMs;
            long queuedFrames = 0;
            for (int[] q : queued) {
                queuedFrames += q[1];
            }
            if (msToFrames(late) >= queuedFrames - BUFFER_FRAMES && !eof) {
                // Filling took longer than the head start: drop it all and try again from further ahead.
                al(this::resetQueue);
                continue;
            }
            smoothedDrift = 0;
            al(() -> {
                if (late > 2) {
                    AL10.alSourcei(source, AL11.AL_SAMPLE_OFFSET, (int) msToFrames(late));
                }
                AL10.alSourcef(source, AL10.AL_PITCH, 1.0F);
                AL10.alSourcePlay(source);
            });
            return;
        }
    }

    /// Reads one chunk from ffmpeg (without holding the OpenAL lock) and queues it.
    private void queueChunk(InputStream in, byte[] chunk, ByteBuffer pcm) throws IOException {
        int bytes = in.readNBytes(chunk, 0, chunk.length);
        int frames = bytes / BYTES_PER_FRAME;
        if (frames <= 0) {
            eof = true;
            return;
        }
        if (bytes < chunk.length) {
            eof = true;
        }
        pcm.clear();
        pcm.put(chunk, 0, frames * BYTES_PER_FRAME);
        pcm.flip();
        int b = free.remove(free.size() - 1);
        al(() -> {
            AL10.alBufferData(b, AL10.AL_FORMAT_STEREO16, pcm, SAMPLE_RATE);
            AL10.alSourceQueueBuffers(source, b);
        });
        queued.addLast(new int[]{b, frames});
        bufferLoudness.put(b, rms(pcm, frames));
        readFrames += frames;
    }

    private static float rms(ByteBuffer pcm, int frames) {
        double sum = 0;
        int samples = frames * CHANNELS;
        for (int i = 0; i < samples; i++) {
            double s = pcm.getShort(i * 2) / 32768.0;
            sum += s * s;
        }
        return samples == 0 ? 0 : (float) Math.sqrt(sum / samples);
    }

    /// OpenAL calls: only from inside [#al].
    private void unqueueProcessed() {
        int processed = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED);
        while (processed-- > 0 && !queued.isEmpty()) {
            int b = AL10.alSourceUnqueueBuffers(source);
            int[] head = queued.pollFirst();
            queueHeadFrame += head[1];
            free.add(b);
        }
    }

    /// Stops the source and returns every buffer (OpenAL calls: only from inside [#al]); the next queued audio continues from what ffmpeg delivers next.
    private void resetQueue() {
        AL10.alSourceStop(source);
        unqueueProcessed();
        queued.clear();
        queueHeadFrame = readFrames;
    }

    private static long skip(InputStream in, byte[] scratch, long bytes) throws IOException {
        long done = 0;
        while (done < bytes) {
            int n = in.read(scratch, 0, (int) Math.min(scratch.length, bytes - done));
            if (n < 0) {
                break;
            }
            done += n;
        }
        return done;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        process.destroyForcibly();
        feeder.interrupt();
        // Not waiting for long: the thread only finishes its current step and deletes its source.
        try {
            feeder.join(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
