package com.saka.ai.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.saka.ai.types.Message;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolResult;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;


public final class JsonlSessionLogger implements SessionLogger {

    private static final DateTimeFormatter FILE_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    private static final int MAX_NAME_ATTEMPTS = 100;

    private final Path path;
    private final BufferedWriter writer;
    private final ObjectMapper mapper = new ObjectMapper();
    private long nextSeq = 1;
    private boolean closed;

    private JsonlSessionLogger(Path path, BufferedWriter writer) {
        this.path = path;
        this.writer = writer;
    }

    public static JsonlSessionLogger open(Path sessionsDir) {
        try {
            Files.createDirectories(sessionsDir);
            String baseName = FILE_TIMESTAMP.format(LocalDateTime.now());
            for (int attempt = 0; attempt < MAX_NAME_ATTEMPTS; attempt++) {
                String name = attempt == 0 ? baseName : baseName + "-" + attempt;
                Path candidate = sessionsDir.resolve(name + ".jsonl");
                try {
                    BufferedWriter writer = Files.newBufferedWriter(candidate, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                    return new JsonlSessionLogger(candidate, writer);
                } catch (FileAlreadyExistsException ignored) {
                    // try the next suffix
                }
            }
            throw new IOException("Could not allocate a unique session file name");
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create session log in " + sessionsDir, e);
        }
    }

    @Override
    public Path path() {
        return path;
    }

    @Override
    public synchronized void logMessage(Message message) {
        switch (message.role()) {
            case SYSTEM, USER -> write(newLine(message.role().wireName())
                    .put("content", nullToEmpty(message.content())));
            case ASSISTANT -> {
                boolean wroteLine = false;
                if (message.content() != null && !message.content().isEmpty()) {
                    write(newLine("assistant").put("content", message.content()));
                    wroteLine = true;
                }
                for (ToolCall call : message.toolCalls()) {
                    ObjectNode line = newLine("assistant");
                    ObjectNode callNode = line.putObject("tool_call");
                    callNode.put("id", call.id());
                    callNode.put("name", call.name());
                    callNode.set("args", mapper.valueToTree(call.arguments()));
                    write(line);
                    wroteLine = true;
                }
                if (!wroteLine)
                    write(newLine("assistant").put("content", ""));
            }
            case TOOL -> write(newLine("tool")
                    .put("tool_call_id", message.toolCallId())
                    .put("tool_result", nullToEmpty(message.content())));
        }
    }

    @Override
    public synchronized void logToolResult(ToolCall call, ToolResult result) {
        ObjectNode line = newLine("tool");
        line.put("tool_call_id", call.id());
        line.put("tool", call.name());
        line.put("is_error", result.error());
        line.put("tool_result", nullToEmpty(result.content()));
        if (!result.metadata().isEmpty())
            line.set("metadata", mapper.valueToTree(result.metadata()));
        write(line);
    }

    private ObjectNode newLine(String role) {
        ObjectNode line = mapper.createObjectNode();
        line.put("seq", nextSeq++);
        line.put("ts", OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        line.put("role", role);
        return line;
    }

    private void write(ObjectNode line) {
        if (closed)
            throw new IllegalStateException("Session log is closed: " + path);
        try {
            writer.write(mapper.writeValueAsString(line));
            writer.newLine();
            writer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write session log " + path, e);
        }
    }

    @Override
    public synchronized void close() {
        if (closed)
            return;
        closed = true;
        try {
            writer.close();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to close session log " + path, e);
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}