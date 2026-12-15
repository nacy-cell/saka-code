package com.saka.ai.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolCallText;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class SessionReplayer {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int RESULT_PREVIEW_LINES = 8;
    private static final int RESULT_PREVIEW_CHARS = 1200;

    public static void replay(Path file, PrintWriter out) throws IOException {
        out.println("── session: " + file.toAbsolutePath() + " ──");
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String rawLine;
            while ((rawLine = reader.readLine()) != null) {
                if (rawLine.isBlank())
                    continue;
                render(MAPPER.readTree(rawLine), out);
            }
        }
        out.flush();
    }

    private static void render(JsonNode line, PrintWriter out) {
        String role = line.path("role").asText("");
        JsonNode toolCall = line.get("tool_call");
        if (toolCall != null && toolCall.isObject()) {
            out.println("› " + describeToolCall(toolCall));
            return;
        }
        if ("tool".equals(role)) {
            String result = line.path("tool_result").asText("");
            String tool = line.path("tool").asText("tool");
            boolean error = line.path("is_error").asBoolean(false);
            out.println((error ? "  ✗ " : "  ← ") + tool + ": " + preview(result));
            return;
        }

        String content = line.path("content").asText("");
        switch (role) {
            case "user" -> out.println("> " + content);
            case "assistant" -> {
                if (!content.isEmpty())
                    out.println("⏺ " + content);
            }
            case "system" -> out.println("[system] " + preview(content));
            default -> out.println("[" + role + "] " + preview(content));
        }
    }

    private static String describeToolCall(JsonNode toolCall) {
        String name = toolCall.path("name").asText("?");
        JsonNode argsNode = toolCall.path("args");
        Map<String, Object> args = MAPPER.convertValue(argsNode, MAPPER.getTypeFactory()
                .constructMapType(Map.class, String.class, Object.class));
        return ToolCallText.summary(new ToolCall(
                toolCall.path("id").asText("?"), name, args));
    }

    private static String preview(String text) {
        if (text == null || text.isEmpty())
            return "";
        String trimmed = text.strip();
        if (trimmed.length() > RESULT_PREVIEW_CHARS)
            trimmed = trimmed.substring(0, RESULT_PREVIEW_CHARS) + "...";
        String[] lines = trimmed.split("\\R", -1);
        if (lines.length <= RESULT_PREVIEW_LINES)
            return trimmed;
        StringBuilder preview = new StringBuilder();
        for (int i = 0; i < RESULT_PREVIEW_LINES; i++) {
            if (i > 0)
                preview.append("\n  ");
            preview.append(lines[i]);
        }
        preview.append("\n  ... (").append(lines.length).append(" lines total)");
        return preview.toString();
    }
}