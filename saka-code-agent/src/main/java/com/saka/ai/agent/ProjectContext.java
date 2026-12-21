package com.saka.ai.agent;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public record ProjectContext(Path projectRoot,
                             List<Path> memoryFiles,
                             Path specFile,
                             List<String> systemPrompts,
                             List<String> notices,
                             List<String> warnings) {

    public ProjectContext {
        Objects.requireNonNull(projectRoot, "projectRoot");
        memoryFiles = List.copyOf(memoryFiles);
        systemPrompts = List.copyOf(systemPrompts);
        notices = List.copyOf(notices);
        warnings = List.copyOf(warnings);
        if (systemPrompts.isEmpty())
            throw new IllegalArgumentException("systemPrompts must not be empty");
    }
}