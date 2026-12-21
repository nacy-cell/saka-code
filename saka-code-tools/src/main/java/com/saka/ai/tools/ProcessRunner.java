package com.saka.ai.tools;

import com.saka.ai.types.ToolException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

final class ProcessRunner {

    private static final int HEAD_CHARS = 3000;
    private static final int TAIL_CHARS = 5000;
    private static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

    record Result(boolean finished, int exitCode, String stdout, String stderr, Duration duration) {

        boolean succeeded() {
            return finished && exitCode == 0;
        }
    }

    static Result run(Path workingDirectory, List<String> tokens, Duration timeout) {
        if (!Files.isDirectory(workingDirectory))
            throw new ToolException("Working directory does not exist: " + workingDirectory);
        if (tokens == null || tokens.isEmpty())
            throw new ToolException("Command must not be empty");

        List<String> processCommand = WINDOWS
                ? List.of("cmd.exe", "/c", String.join(" ", tokens))
                : List.copyOf(tokens);

        long startedAt = System.nanoTime();
        Process process;
        try {
            process = new ProcessBuilder(processCommand)
                    .directory(workingDirectory.toFile())
                    .redirectErrorStream(false)
                    .start();
        } catch (IOException e) {
            throw new ToolException("Failed to start command: " + e.getMessage(), e);
        }

        AtomicReference<CapturedOutput> stdoutRef = new AtomicReference<>(CapturedOutput.empty());
        AtomicReference<CapturedOutput> stderrRef = new AtomicReference<>(CapturedOutput.empty());
        Thread stdoutThread = Thread.ofVirtual().name("process-stdout")
                .start(() -> stdoutRef.set(readStream(process.getInputStream())));
        Thread stderrThread = Thread.ofVirtual().name("process-stderr")
                .start(() -> stderrRef.set(readStream(process.getErrorStream())));

        boolean finished;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new ToolException("Interrupted while running command", e);
        }

        if (!finished) {
            process.destroyForcibly();
            try {
                process.waitFor(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        join(stdoutThread);
        join(stderrThread);

        Duration duration = Duration.ofNanos(System.nanoTime() - startedAt);
        int exitCode = finished ? process.exitValue() : -1;
        return new Result(finished, exitCode,
                stdoutRef.get().text(), stderrRef.get().text(), duration);
    }

    private static void join(Thread thread) {
        try {
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static CapturedOutput readStream(InputStream stream) {
        StringBuilder head = new StringBuilder();
        StringBuilder tail = new StringBuilder();
        long total = 0;
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                total += read;
                String chunk = new String(buffer, 0, read);
                if (head.length() < HEAD_CHARS) {
                    int take = Math.min(HEAD_CHARS - head.length(), chunk.length());
                    head.append(chunk, 0, take);
                    chunk = chunk.substring(take);
                }
                if (!chunk.isEmpty()) {
                    tail.append(chunk);
                    if (tail.length() > TAIL_CHARS)
                        tail.delete(0, tail.length() - TAIL_CHARS);
                }
            }
        } catch (IOException e) {
            return new CapturedOutput("[failed to read output: " + e.getMessage() + "]");
        }

        boolean truncated = total > (long) head.length() + tail.length();
        if (!truncated) {
            if (tail.isEmpty())
                return new CapturedOutput(head.toString());
            return new CapturedOutput(head + tail.toString());
        }
        long omitted = total - head.length() - tail.length();
        return new CapturedOutput(head + "\n...[" + omitted + " characters omitted]...\n" + tail);
    }

    private record CapturedOutput(String text) {
        static CapturedOutput empty() {
            return new CapturedOutput("");
        }
    }
}