package com.saka.ai.tools;

import com.saka.ai.types.ChangeApprover;
import com.saka.ai.types.DiffSink;
import com.saka.ai.types.FileDiff;
import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class EditMultipleTool implements Tool {

    private final Path workingDirectory;
    private final ChangeApprover approver;
    private final DiffSink sink;

    public EditMultipleTool(Path workingDirectory) {
        this(workingDirectory, ChangeApprover.AUTO, DiffSink.NONE);
    }

    public EditMultipleTool(Path workingDirectory, ChangeApprover approver, DiffSink sink) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
        this.approver = Objects.requireNonNull(approver, "approver");
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    @Override
    public String name() {
        return "edit_multiple";
    }

    @Override
    public String description() {
        return "Apply several exact text replacements in one call. edits is a non-empty list of "
                + "{path, old_text, new_text} objects applied in order; each old_text must match "
                + "uniquely in its file at that point. Returns the status of every edit "
                + "(applied, rejected or error). Each modified file is shown as a unified diff and "
                + "requires user approval before it is written.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> editSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "path", Map.of("type", "string", "description", "File path, relative or absolute"),
                        "old_text", Map.of("type", "string",
                                "description", "Exact existing text to replace; must occur exactly once"),
                        "new_text", Map.of("type", "string",
                                "description", "Replacement text (may be empty to delete)")
                ),
                "required", List.of("path", "old_text", "new_text"));
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "edits", Map.of(
                                "type", "array",
                                "description", "Edits applied in order",
                                "items", editSchema)
                ),
                "required", List.of("edits")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        Object rawEdits = arguments.get("edits");
        if (!(rawEdits instanceof List<?> edits) || edits.isEmpty())
            throw new ToolException(
                    "Argument \"edits\" must be a non-empty array of {path, old_text, new_text}");

        List<EditState> states = new ArrayList<>();
        int index = 1;
        for (Object raw : edits)
            states.add(parse(index++, raw));

        Map<Path, String> originals = new LinkedHashMap<>();
        Map<Path, String> current = new LinkedHashMap<>();
        Map<Path, List<EditState>> validByPath = new LinkedHashMap<>();

        for (EditState state : states) {
            if (state.error != null)
                continue;
            String content = current.get(state.path);
            if (content == null) {
                if (!Files.exists(state.path)) {
                    state.fail("file not found: " + state.path);
                    continue;
                }
                if (Files.isDirectory(state.path)) {
                    state.fail("path is a directory: " + state.path);
                    continue;
                }
                try {
                    content = EditSupport.readFile(state.path);
                } catch (ToolException e) {
                    state.fail(e.getMessage());
                    continue;
                }
                originals.put(state.path, content);
                current.put(state.path, content);
            }
            int occurrences = EditSupport.countOccurrences(content, state.oldText);
            if (occurrences == 0) {
                state.fail("old_text matched 0 times");
                continue;
            }
            if (occurrences > 1) {
                state.fail("old_text matched " + occurrences + " times; must be unique");
                continue;
            }
            current.put(state.path, EditSupport.replaceOnce(content, state.oldText, state.newText));
            state.status = "pending";
            validByPath.computeIfAbsent(state.path, path -> new ArrayList<>()).add(state);
        }

        List<Map<String, Object>> changes = new ArrayList<>();
        Map<Path, FileDiff> fileDiffs = new LinkedHashMap<>();
        boolean rejected = false;

        for (Map.Entry<Path, List<EditState>> entry : validByPath.entrySet()) {
            Path path = entry.getKey();
            List<EditState> statesForFile = entry.getValue();
            FileDiff diff = EditSupport.diff(workingDirectory, path,
                    originals.get(path), current.get(path));
            fileDiffs.put(path, diff);

            if (!EditSupport.askApproval(diff, approver)) {
                rejected = true;
                for (EditState state : statesForFile)
                    state.status = "rejected";
                changes.add(EditSupport.change(workingDirectory, path, diff, "rejected", null));
                continue;
            }
            Path diffPath = EditSupport.saveDiff(diff, sink);
            try {
                EditSupport.writeFile(path, current.get(path));
            } catch (ToolException e) {
                for (EditState state : statesForFile)
                    state.fail(e.getMessage());
                changes.add(EditSupport.change(workingDirectory, path, diff, "error", null));
                continue;
            }
            for (EditState state : statesForFile)
                state.status = "applied";
            changes.add(EditSupport.change(workingDirectory, path, diff, "applied", diffPath));
        }

        int applied = 0;
        int rejectedCount = 0;
        int failed = 0;
        for (EditState state : states) {
            switch (state.status) {
                case "applied" -> applied++;
                case "rejected" -> rejectedCount++;
                default -> failed++;
            }
        }

        StringBuilder content = new StringBuilder();
        content.append("edit_multiple: ").append(states.size()).append(" edit(s), ")
                .append(applied).append(" applied, ")
                .append(rejectedCount).append(" rejected, ")
                .append(failed).append(" failed\n");

        List<Map<String, Object>> editMetadata = new ArrayList<>();
        for (EditState state : states) {
            String pathText = state.path != null
                    ? EditSupport.displayPath(workingDirectory, state.path)
                    : state.pathDisplay;
            content.append('[').append(state.index).append("] ").append(state.status)
                    .append(": ").append(pathText);
            if ("applied".equals(state.status)) {
                FileDiff diff = fileDiffs.get(state.path);
                if (diff != null)
                    content.append(" (").append(diff.stats()).append(')');
            } else if (state.error != null && !state.error.isBlank()) {
                content.append(": ").append(state.error);
            }
            content.append('\n');

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("index", state.index);
            item.put("path", pathText);
            item.put("status", state.status);
            if (state.error != null)
                item.put("error", state.error);
            editMetadata.add(item);
        }

        Map<String, Object> metadata = EditSupport.metadata(changes, rejected);
        metadata.put("edits", List.copyOf(editMetadata));
        return applied == states.size()
                ? ToolResult.ok(content.toString(), metadata)
                : ToolResult.error(content.toString(), metadata);
    }

    private EditState parse(int index, Object raw) {
        EditState state = new EditState(index);
        if (!(raw instanceof Map<?, ?> map)) {
            state.fail("edit must be an object with path, old_text, new_text");
            return state;
        }
        Object pathValue = map.get("path");
        if (!(pathValue instanceof String pathText) || pathText.isBlank()) {
            state.fail("missing or blank \"path\"");
            return state;
        }
        state.pathDisplay = pathText.trim();
        try {
            state.path = ToolPaths.resolve(workingDirectory, pathText);
        } catch (ToolException e) {
            state.fail(e.getMessage());
            return state;
        }
        Object oldValue = map.get("old_text");
        if (!(oldValue instanceof String oldText) || oldText.isEmpty()) {
            state.fail("missing or empty \"old_text\"");
            return state;
        }
        state.oldText = oldText;
        Object newValue = map.get("new_text");
        if (!(newValue instanceof String newText)) {
            state.fail("missing \"new_text\"");
            return state;
        }
        state.newText = newText;
        return state;
    }

    private static final class EditState {
        private final int index;
        private Path path;
        private String pathDisplay = "?";
        private String oldText;
        private String newText;
        private String status = "pending";
        private String error;

        private EditState(int index) {
            this.index = index;
        }

        private void fail(String message) {
            this.status = "error";
            this.error = message;
        }
    }
}
