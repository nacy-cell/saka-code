package com.saka.ai.types;

import java.util.Map;

public final class ToolCallText {

    public static String summary(ToolCall call) {
        Map<String, Object> args = call.arguments();
        return switch (call.name()) {
            case "read_file" -> "Read(" + stringArg(args, "path") + ")";
            case "write_file" -> "Write(" + stringArg(args, "path") + ")";
            case "replace_text" -> "Edit(" + stringArg(args, "path") + ")";
            case "edit_multiple" -> "Edit(" + editCount(args) + ")";
            case "run_shell" -> "Shell(" + stringArg(args, "command") + ")";
            case "run_test" -> "Test(" + testCommand(args) + ")";
            case "grep" -> "Grep(" + grepTarget(args) + ")";
            case "list_files" -> "ListFiles(" + stringArg(args, "pattern") + ")";
            case "report_spec_mismatch" -> "SpecMismatch(" + stringArg(args, "location") + ")";
            default -> call.name();
        };
    }

    private static String editCount(Map<String, Object> args) {
        Object edits = args.get("edits");
        int count = edits instanceof java.util.List<?> list ? list.size() : 0;
        return count + (count == 1 ? " edit" : " edits");
    }

    private static String testCommand(Map<String, Object> args) {
        String testClass = stringArgOrNull(args, "test_class");
        return testClass == null ? "mvn test" : "mvn test -Dtest=" + testClass;
    }

    private static String grepTarget(Map<String, Object> args) {
        String pattern = stringArg(args, "pattern");
        String path = stringArgOrNull(args, "path");
        return path == null ? pattern : pattern + ", " + path;
    }

    private static String stringArg(Map<String, Object> args, String key) {
        String value = stringArgOrNull(args, key);
        return value == null ? "?" : value;
    }

    private static String stringArgOrNull(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null)
            return null;
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }
}