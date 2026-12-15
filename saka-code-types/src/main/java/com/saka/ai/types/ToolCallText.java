package com.saka.ai.types;

import java.util.Map;

public final class ToolCallText {

    public static String summary(ToolCall call) {
        Map<String, Object> args = call.arguments();
        return switch (call.name()) {
            case "read_file" -> "Read(" + stringArg(args, "path") + ")";
            case "write_file" -> "Write(" + stringArg(args, "path") + ")";
            case "run_shell" -> "Shell(" + stringArg(args, "command") + ")";
            default -> call.name();
        };
    }

    private static String stringArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? "?" : String.valueOf(value);
    }
}