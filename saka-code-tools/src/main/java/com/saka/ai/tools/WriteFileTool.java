package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class WriteFileTool implements Tool {

    private final Path workingDirectory;

    public WriteFileTool(Path workingDirectory) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
    }

    @Override
    public String name() {
        return "write_file";
    }

    @Override
    public String description() {
        return "Write a text file with the given content. Creates parent directories. "
                + "Overwrites the file if it already exists. Relative paths resolve against "
                + "the working directory.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "path", Map.of("type", "string", "description", "File path, relative or absolute"),
                        "content", Map.of("type", "string", "description", "Full file content (UTF-8)")
                ),
                "required", List.of("path", "content")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String rawPath = ToolArguments.requireString(arguments, "path");
        String content = ToolArguments.requireStringAllowingEmpty(arguments, "content");

        Path path = ToolPaths.resolve(workingDirectory, rawPath);
        boolean existed = Files.exists(path);
        try {
            Path parent = path.getParent();
            if (parent != null)
                Files.createDirectories(parent);
            Files.writeString(path, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
        } catch (IOException e) {
            throw new ToolException("Failed to write " + path + ": " + e.getMessage(), e);
        }

        long lineCount = content.isEmpty() ? 0 : content.lines().count();
        long byteCount = content.getBytes(StandardCharsets.UTF_8).length;
        return ToolResult.ok((existed ? "Overwrote " : "Created ") + path
                + " (" + lineCount + " lines, " + byteCount + " bytes)");
    }
}