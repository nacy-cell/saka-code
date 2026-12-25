package com.saka.ai.agent;

import java.nio.file.Path;
import java.util.Objects;

public record Skill(String name, Path file, String content) {

    public Skill {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(file, "file");
        content = Objects.requireNonNullElse(content, "");
    }
}
