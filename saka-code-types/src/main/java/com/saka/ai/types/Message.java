package com.saka.ai.types;

import java.util.List;
import java.util.Objects;

public record Message(Role role, String content, List<ToolCall> toolCalls, String toolCallId) {

    public Message {
        Objects.requireNonNull(role, "role");
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public static Message system(String content) {
        return new Message(Role.SYSTEM, content, null, null);
    }

    public static Message user(String content) {
        return new Message(Role.USER, content, null, null);
    }

    public static Message assistant(String content) {
        return new Message(Role.ASSISTANT, content, null, null);
    }

    public static Message assistant(String content, List<ToolCall> toolCalls) {
        return new Message(Role.ASSISTANT, content, toolCalls, null);
    }

    public static Message tool(String toolCallId, String content) {
        return new Message(Role.TOOL, content, null, Objects.requireNonNull(toolCallId, "toolCallId"));
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}