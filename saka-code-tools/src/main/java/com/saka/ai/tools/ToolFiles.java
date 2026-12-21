package com.saka.ai.tools;

import java.nio.file.Path;
import java.util.Set;

final class ToolFiles {

    static final Set<String> SKIPPED_DIRECTORIES =
            Set.of(".git", ".idea", ".mvn", "target", "node_modules");

    static boolean isSkipped(Path root, Path file) {
        Path relative;
        try {
            relative = root.toAbsolutePath().normalize()
                    .relativize(file.toAbsolutePath().normalize());
        } catch (IllegalArgumentException e) {
            return false;
        }
        for (Path part : relative)
            if (SKIPPED_DIRECTORIES.contains(part.toString()))
                return true;
        return false;
    }

    static String displayPath(Path workingDirectory, Path path) {
        Path base = workingDirectory.toAbsolutePath().normalize();
        Path absolute = path.toAbsolutePath().normalize();
        try {
            if (absolute.startsWith(base))
                return base.relativize(absolute).toString().replace('\\', '/');
        } catch (IllegalArgumentException ignored) {
            // different filesystem roots: fall through to the absolute path
        }
        return absolute.toString().replace('\\', '/');
    }
}