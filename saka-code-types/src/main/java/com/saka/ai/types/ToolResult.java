package com.saka.ai.types;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public record ToolResult(String content, boolean error, Map<String, Object> metadata) {

    public ToolResult {
        content = Objects.requireNonNullElse(content, "");
        metadata = metadata == null || metadata.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
    }

    public ToolResult(String content, boolean error) {
        this(content, error, Map.of());
    }

    public static ToolResult ok(String content) {
        return new ToolResult(content, false);
    }

    public static ToolResult ok(String content, Map<String, Object> metadata) {
        return new ToolResult(content, false, metadata);
    }

    public static ToolResult error(String content) {
        return new ToolResult(content, true);
    }

    public static ToolResult error(String content, Map<String, Object> metadata) {
        return new ToolResult(content, true, metadata);
    }
}