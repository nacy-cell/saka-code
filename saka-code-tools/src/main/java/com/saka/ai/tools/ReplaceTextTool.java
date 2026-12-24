package com.saka.ai.tools;

import com.saka.ai.types.ChangeApprover;
import com.saka.ai.types.DiffSink;
import com.saka.ai.types.FileDiff;
import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class ReplaceTextTool implements Tool {

    private final Path workingDirectory;
    private final ChangeApprover approver;
    private final DiffSink sink;

    public ReplaceTextTool(Path workingDirectory) {
        this(workingDirectory, ChangeApprover.AUTO, DiffSink.NONE);
    }

    public ReplaceTextTool(Path workingDirectory, ChangeApprover approver, DiffSink sink) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
        this.approver = Objects.requireNonNull(approver, "approver");
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    @Override
    public String name() {
        return "replace_text";
    }

    @Override
    public String description() {
        return "Replace exactly one occurrence of old_text with new_text in an existing file. "
                + "old_text must match uniquely; zero or multiple matches fail with the "
                + "occurrence count. Prefer this over write_file for small edits. Before writing, "
                + "the runtime shows a unified diff and asks the user to approve the change.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "path", Map.of("type", "string", "description", "File path, relative or absolute"),
                        "old_text", Map.of("type", "string",
                                "description", "Exact existing text to replace; must occur exactly once"),
                        "new_text", Map.of("type", "string",
                                "description", "Replacement text (may be empty to delete)")
                ),
                "required", List.of("path", "old_text", "new_text")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String rawPath = ToolArguments.requireString(arguments, "path");
        String oldText = ToolArguments.requireStringAllowingEmpty(arguments, "old_text");
        String newText = ToolArguments.requireStringAllowingEmpty(arguments, "new_text");
        if (oldText.isEmpty())
            throw new ToolException("Argument \"old_text\" must not be empty");

        Path path = ToolPaths.resolve(workingDirectory, rawPath);
        if (!Files.exists(path))
            throw new ToolException("File not found: " + path);
        if (Files.isDirectory(path))
            throw new ToolException("Path is a directory, not a file: " + path);

        String oldContent = EditSupport.readFile(path);
        String displayPath = EditSupport.displayPath(workingDirectory, path);
        int occurrences = EditSupport.countOccurrences(oldContent, oldText);
        if (occurrences == 0)
            throw new ToolException("old_text not found in " + displayPath
                    + " (0 occurrences); read the file and provide the exact existing text.");
        if (occurrences > 1)
            throw new ToolException("old_text matched " + occurrences + " times in " + displayPath
                    + "; it must match exactly once. Add more surrounding context to make it unique.");

        String newContent = EditSupport.replaceOnce(oldContent, oldText, newText);
        FileDiff diff = EditSupport.diff(workingDirectory, path, oldContent, newContent);
        if (!EditSupport.askApproval(diff, approver)) {
            Map<String, Object> change = EditSupport.change(workingDirectory, path, diff, "rejected", null);
            return ToolResult.error(
                    "Error: change to " + path + " rejected by user; file was not modified "
                            + "(" + diff.stats() + " lines).",
                    EditSupport.metadata(List.of(change), true));
        }

        Path diffPath = EditSupport.saveDiff(diff, sink);
        EditSupport.writeFile(path, newContent);

        Map<String, Object> change = EditSupport.change(workingDirectory, path, diff, "applied", diffPath);
        return ToolResult.ok("Replaced 1 occurrence in " + path
                        + " (" + diff.stats() + " lines)",
                EditSupport.metadata(List.of(change), false));
    }
}
