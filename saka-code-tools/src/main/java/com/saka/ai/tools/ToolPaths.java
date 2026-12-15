package com.saka.ai.tools;

import com.saka.ai.types.ToolException;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

final class ToolPaths {

    static Path resolve(Path workingDirectory, String path) {
        try {
            Path candidate = Path.of(path);
            Path resolved = candidate.isAbsolute() ? candidate : workingDirectory.resolve(candidate);
            return resolved.normalize().toAbsolutePath();
        } catch (InvalidPathException e) {
            throw new ToolException("Invalid path: " + path);
        }
    }
}