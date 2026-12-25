package com.saka.ai.session;


import com.saka.ai.types.DiffSink;
import com.saka.ai.types.FileDiff;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Objects;

public final class SessionDiffStore implements DiffSink {

    private static final int MAX_NAME_CHARS = 100;
    private final Path directory;
    private int nextSeq = 1;

    public SessionDiffStore(Path directory) {
        this.directory = Objects.requireNonNull(directory, "directory")
                .toAbsolutePath().normalize();
    }

    public static SessionDiffStore forSession(Path sessionLogFile) {
        Path absolute = sessionLogFile.toAbsolutePath().normalize();
        Path sessionsDir = absolute.getParent();
        String fileName = absolute.getFileName().toString();
        String sessionId = fileName.endsWith(".jsonl")
                ? fileName.substring(0, fileName.length() - ".jsonl".length())
                : fileName;
        Path agentHome = sessionsDir != null && sessionsDir.getParent() != null
                ? sessionsDir.getParent()
                : Path.of("").toAbsolutePath().normalize();
        return new SessionDiffStore(agentHome.resolve("logs").resolve(sessionId).resolve("diffs"));
    }

    public Path directory() {
        return directory;
    }

    @Override
    public synchronized Path save(FileDiff diff) {
        Objects.requireNonNull(diff, "diff");
        try {
            Files.createDirectories(directory);
            Path file = allocatePath(diff.path());
            Files.writeString(file, diff.unifiedDiff(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return file.toAbsolutePath().normalize();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to save diff to " + directory, e);
        }
    }

    private Path allocatePath(String diffPath) {
        String base = sanitize(diffPath);
        while (true) {
            String name = String.format(Locale.ROOT, "%03d-%s.diff", nextSeq++, base);
            Path candidate = directory.resolve(name);
            if (!Files.exists(candidate))
                return candidate;
        }
    }

    static String sanitize(String path) {
        String raw = path == null || path.isBlank() ? "diff" : path;
        String safe = raw.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.length() > MAX_NAME_CHARS)
            safe = safe.substring(safe.length() - MAX_NAME_CHARS);
        return safe.isBlank() ? "diff" : safe;
    }
}
