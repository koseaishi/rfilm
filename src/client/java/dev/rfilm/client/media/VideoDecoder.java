package dev.rfilm.client.media;

import dev.rfilm.Rfilm;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;

/// Decodes video with an ffmpeg child process into RGBA frames.
///
/// ffmpeg is asked to decode on the GPU (`-hwaccel auto`: D3D11VA/DXVA2, VAAPI/VDPAU/CUDA or VideoToolbox,
/// falling back to software when unavailable), then scales to the output size with a bicubic filter and converts to
/// RGBA. Frames are resampled to a constant rate so frame `i` is shown at `startMs + i * 1000 / fps`. A
/// bounded queue applies back-pressure on the pipe so ffmpeg runs only slightly ahead of playback.
public final class VideoDecoder implements AutoCloseable {
    public static final class Frame {
        public final ByteBuffer pixels;
        public long ptsMs;

        Frame(ByteBuffer pixels) {
            this.pixels = pixels;
        }
    }

    private static final int QUEUE_SIZE = 6;

    private final int width;
    private final int height;
    private final double fps;
    private final long startMs;
    private final int frameBytes;
    private final BlockingQueue<Frame> ready = new ArrayBlockingQueue<>(QUEUE_SIZE);
    private final ConcurrentLinkedQueue<Frame> pool = new ConcurrentLinkedQueue<>();
    private final List<ByteBuffer> allocated = new ArrayList<>();
    private final Process process;
    private final Thread reader;
    private volatile boolean closed;
    private volatile boolean ended;

    private final StderrTail stderr;

    /// Whether ffmpeg reported a refused HTTP request (such as an expired or limited stream URL).
    public boolean failedOnHttp() {
        return stderr.showsHttpError();
    }

    /// ffmpeg's last error output, for the log.
    public String errorOutput() {
        return stderr.text();
    }

    public VideoDecoder(Path ffmpeg, MediaInput input, long startMs, int width, int height, double fps, boolean hwaccel, int maxFrames) throws IOException {
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.startMs = startMs;
        this.frameBytes = width * height * 4;
        for (int i = 0; i < QUEUE_SIZE + 2; i++) {
            ByteBuffer buffer = MemoryUtil.memAlloc(frameBytes);
            allocated.add(buffer);
            pool.add(new Frame(buffer));
        }
        List<String> cmd = new ArrayList<>(List.of(ffmpeg.toString(), "-hide_banner", "-loglevel", "error", "-nostdin"));
        if (hwaccel) {
            cmd.add("-hwaccel");
            cmd.add("auto");
        }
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
        cmd.add(input.video());
        cmd.addAll(List.of("-map", "0:v:0", "-an", "-sn"));
        if (maxFrames > 0) {
            cmd.add("-frames:v");
            cmd.add(Integer.toString(maxFrames));
        }
        cmd.add("-vf");
        cmd.add(String.format(Locale.ROOT, "fps=%.4f,scale=%d:%d:flags=bicubic,format=rgba", fps, width, height));
        cmd.addAll(List.of("-f", "rawvideo", "-pix_fmt", "rgba", "pipe:1"));
        this.process = new ProcessBuilder(cmd).start();
        this.stderr = StderrTail.attach(process, "rfilm-video-log");
        this.reader = new Thread(this::readLoop, "rfilm-video-decoder");
        this.reader.setDaemon(true);
        this.reader.start();
    }

    private void readLoop() {
        byte[] chunk = new byte[1 << 16];
        long index = 0;
        try (InputStream in = process.getInputStream()) {
            while (!closed) {
                Frame frame = pool.poll();
                while (frame == null && !closed) {
                    Thread.sleep(2);
                    frame = pool.poll();
                }
                if (closed) {
                    break;
                }
                ByteBuffer buf = frame.pixels;
                buf.clear();
                int remaining = frameBytes;
                while (remaining > 0) {
                    int n = in.read(chunk, 0, Math.min(chunk.length, remaining));
                    if (n < 0) {
                        pool.add(frame);
                        ended = true;
                        return;
                    }
                    buf.put(chunk, 0, n);
                    remaining -= n;
                }
                buf.flip();
                frame.ptsMs = startMs + Math.round(index * 1000.0 / fps);
                index++;
                ready.put(frame);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            if (!closed) {
                Rfilm.LOGGER.debug("Video decoder pipe closed", e);
            }
        } finally {
            ended = true;
        }
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public long startMs() {
        return startMs;
    }

    /// True once ffmpeg has produced its last frame and every frame was consumed.
    public boolean isFinished() {
        return ended && ready.isEmpty();
    }

    /// Returns the latest frame whose time is at or before `targetMs`, discarding older ones, or null if no
    /// new frame is due. The caller must [#release] the frame after uploading it.
    public @Nullable Frame frameAt(long targetMs) {
        Frame best = null;
        while (true) {
            Frame next = ready.peek();
            if (next == null || next.ptsMs > targetMs) {
                break;
            }
            ready.poll();
            if (best != null) {
                release(best);
            }
            best = next;
        }
        return best;
    }

    /// Returns the next decoded frame regardless of its time (for still images while paused).
    public @Nullable Frame nextFrame() {
        return ready.poll();
    }

    public void release(Frame frame) {
        if (!closed) {
            pool.add(frame);
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        process.destroyForcibly();
        reader.interrupt();
        try {
            reader.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        ready.clear();
        pool.clear();
        if (!reader.isAlive()) {
            allocated.forEach(MemoryUtil::memFree);
        } else {
            Rfilm.LOGGER.warn("Video decoder thread did not stop; leaking {} frame buffers", allocated.size());
        }
        allocated.clear();
    }
}
