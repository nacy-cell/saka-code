package com.saka.ai.tools;

import com.saka.ai.types.*;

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
    private final ChangeApprover approver;
    private final DiffSink sink;

    public WriteFileTool(Path workingDirectory) {
        this(workingDirectory, ChangeApprover.AUTO, DiffSink.NONE);
    }

    public WriteFileTool(Path workingDirectory, ChangeApprover approver, DiffSink sink) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
        this.approver = Objects.requireNonNull(approver, "approver");
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    @Override
    public String name() {
        return "write_file";
    }

    @Override
    public String description() {
        return "Write a text file with the given content. Creates parent directories. "
                + "Overwrites the file if it already exists. Relative paths resolve against "
                + "the working directory. Before writing, the runtime shows a unified diff "
                + "and asks the user to approve the change.";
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
        if (Files.isDirectory(path))
            throw new ToolException("Path is a directory, not a file: " + path);
        boolean existed = Files.exists(path);
        String oldContent = existed ? EditSupport.readFile(path) : "";
        FileDiff diff = EditSupport.diff(workingDirectory, path, oldContent, content);
        if (!EditSupport.askApproval(diff, approver)) {
            Map<String, Object> change = EditSupport.change(workingDirectory, path, diff, "rejected", null);
            return ToolResult.error(
                    "Error: change to " + path + " rejected by user; file was not modified "
                            + "(" + diff.stats() + " lines).",
                    EditSupport.metadata(List.of(change), true));
        }

        Path diffPath = EditSupport.saveDiff(diff, sink);
        EditSupport.writeFile(path, content);

        long lineCount = content.isEmpty() ? 0 : content.lines().count();
        long byteCount = content.getBytes(StandardCharsets.UTF_8).length;
        Map<String, Object> change = EditSupport.change(workingDirectory, path, diff, "applied", diffPath);
        return ToolResult.ok((existed ? "Overwrote " : "Created ") + path
                        + " (" + lineCount + " lines, " + byteCount + " bytes, "
                        + diff.stats() + " lines)",
                EditSupport.metadata(List.of(change), false));
    }
}