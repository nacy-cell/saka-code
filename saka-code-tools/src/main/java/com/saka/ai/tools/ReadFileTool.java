package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


public final class ReadFileTool implements Tool {

    public static final int DEFAULT_LIMIT = 2000;
    public static final int MAX_LIMIT = 5000;

    private final Path workingDirectory;

    public ReadFileTool(Path workingDirectory) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
    }

    @Override
    public String name() {
        return "read_file";
    }

    @Override
    public String description() {
        return "Read a text file. Returns the content with 1-based line numbers. "
                + "Relative paths resolve against the working directory. "
                + "Use offset and limit to page through large files.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "path", Map.of("type", "string", "description", "File path, relative or absolute"),
                        "offset", Map.of("type", "integer",
                                "description", "1-based line number to start reading at (default 1)"),
                        "limit", Map.of("type", "integer",
                                "description", "Maximum number of lines to return (default "
                                        + DEFAULT_LIMIT + ", max " + MAX_LIMIT + ")")
                ),
                "required", List.of("path")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String rawPath = ToolArguments.requireString(arguments, "path");
        Path path = ToolPaths.resolve(workingDirectory, rawPath);

        if (!Files.exists(path))
            throw new ToolException("File not found: " + path);

        if (Files.isDirectory(path))
            throw new ToolException("Path is a directory, not a file: " + path);

        int offset = ToolArguments.optionalInt(arguments, "offset", 1, 1);
        int limit = Math.min(ToolArguments.optionalInt(arguments, "limit", DEFAULT_LIMIT, 1), MAX_LIMIT);

        List<String> selected = new ArrayList<>();
        long linesSeen = 0;
        boolean truncated = false;
        try (Stream<String> lines = Files.lines(path, StandardCharsets.UTF_8)) {
            Iterator<String> iterator = lines.iterator();
            while (iterator.hasNext()) {
                String line = iterator.next();
                linesSeen++;
                if (linesSeen < offset)
                    continue;
                if (selected.size() >= limit) {
                    truncated = true;
                    break;
                }
                selected.add(line);
            }
        } catch (UncheckedIOException e) {
            throw new ToolException("Failed to read " + path + ": " + e.getCause().getMessage(), e);
        } catch (IOException e) {
            throw new ToolException("Failed to read " + path + ": " + e.getMessage(), e);
        }

        if (selected.isEmpty()) {
            if (linesSeen == 0)
                return ToolResult.ok("(file is empty: " + path + ")");
            return ToolResult.ok("(offset " + offset + " is beyond the end: " + path
                    + " has " + linesSeen + " lines)");
        }

        StringBuilder output = new StringBuilder();
        for (int i = 0; i < selected.size(); i++)
            output.append(String.format(Locale.ROOT, "%6d\t%s\n", offset + i, selected.get(i)));

        if (truncated)
            output.append("\n[truncated at ").append(limit).append(" lines; use offset=")
                    .append(offset + selected.size()).append(" to continue]");

        return ToolResult.ok(output.toString());
    }
}