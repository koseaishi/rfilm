package dev.rfilm.client.media;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;

/// Drains a process's error output on a daemon thread, keeping its last few lines for diagnostics.
final class StderrTail {
    private static final int LINES = 6;
    private final ArrayDeque<String> lines = new ArrayDeque<>();

    private StderrTail() {
    }

    static StderrTail attach(Process process, String threadName) {
        StderrTail tail = new StderrTail();
        Thread thread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    tail.add(line);
                }
            } catch (IOException ignored) {
                // The process is gone.
            }
        }, threadName);
        thread.setDaemon(true);
        thread.start();
        return tail;
    }

    private synchronized void add(String line) {
        if (lines.size() == LINES) {
            lines.pollFirst();
        }
        lines.addLast(line);
    }

    synchronized String text() {
        return String.join("\n", lines);
    }

    /// Whether the output says an HTTP request was refused (such as an expired or limited stream URL).
    synchronized boolean showsHttpError() {
        for (String line : lines) {
            if (line.contains("Server returned") || line.contains("HTTP error")) {
                return true;
            }
        }
        return false;
    }
}
