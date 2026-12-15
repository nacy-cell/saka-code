package com.saka.ai.types;

import java.util.Objects;

public record ToolResult(String content, boolean error) {

    public ToolResult {
        content = Objects.requireNonNullElse(content, "");
    }

    public static ToolResult ok(String content) {
        return new ToolResult(content, false);
    }

    public static ToolResult error(String content) {
        return new ToolResult(content, true);
    }
}