package com.saka.ai.tools;


import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;


public final class GrepTool implements Tool {

    public static final int MAX_MATCHES = 200;
    private static final int MAX_LINE_CHARS = 300;
    private static final long MAX_FILE_BYTES = 1_000_000;

    private final Path workingDirectory;

    public GrepTool(Path workingDirectory) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
    }

    @Override
    public String name() {
        return "grep";
    }

    @Override
    public String description() {
        return "Search file contents with a Java regular expression and return matching lines "
                + "as path:line:content. path defaults to the working directory. Skips .git, "
                + "target, node_modules and .idea, and files larger than 1 MB. "
                + "Returns at most " + MAX_MATCHES + " matches.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "pattern", Map.of("type", "string",
                                "description", "Java regular expression to find in each line"),
                        "path", Map.of("type", "string",
                                "description", "File or directory to search (default: working directory)")
                ),
                "required", List.of("pattern")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String patternText = ToolArguments.requireString(arguments, "pattern");
        Pattern pattern;
        try {
            pattern = Pattern.compile(patternText);
        } catch (PatternSyntaxException e) {
            throw new ToolException("Invalid regular expression \"" + patternText + "\": "
                    + e.getDescription());
        }

        String rawPath = ToolArguments.optionalString(arguments, "path");
        Path root = ToolPaths.resolve(workingDirectory, rawPath == null ? "." : rawPath);
        if (!Files.exists(root))
            throw new ToolException("Path not found: " + root);

        List<String> matches = new ArrayList<>();
        if (Files.isRegularFile(root)) {
            searchFile(root, pattern, matches);
        } else if (Files.isDirectory(root)) {
            try (Stream<Path> stream = Files.walk(root)) {
                Iterator<Path> files = stream
                        .filter(Files::isRegularFile)
                        .filter(file -> !ToolFiles.isSkipped(root, file))
                        .sorted()
                        .iterator();
                while (files.hasNext() && matches.size() < MAX_MATCHES)
                    searchFile(files.next(), pattern, matches);
            } catch (IOException e) {
                throw new ToolException("Failed to search " + root + ": " + e.getMessage(), e);
            }
        } else {
            throw new ToolException("Path is neither a file nor a directory: " + root);
        }

        if (matches.isEmpty())
            return ToolResult.ok("No matches for /" + patternText + "/ in "
                    + ToolFiles.displayPath(workingDirectory, root));

        StringBuilder output = new StringBuilder();
        output.append(matches.size()).append(" match(es) for /").append(patternText).append("/\n");
        for (String match : matches)
            output.append(match).append('\n');
        if (matches.size() >= MAX_MATCHES)
            output.append("... [reached the ").append(MAX_MATCHES)
                    .append("-match limit; narrow the path or pattern]\n");
        return ToolResult.ok(output.toString());
    }

    private void searchFile(Path file, Pattern pattern, List<String> matches) {
        try {
            if (Files.size(file) > MAX_FILE_BYTES)
                return;
        } catch (IOException e) {
            return;
        }

        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (!pattern.matcher(line).find())
                    continue;
                matches.add(ToolFiles.displayPath(workingDirectory, file)
                        + ":" + lineNumber + ":" + truncateLine(line));
                if (matches.size() >= MAX_MATCHES)
                    return;
            }
        } catch (IOException ignored) {}
    }

    private static String truncateLine(String line) {
        String trimmed = line.strip();
        return trimmed.length() <= MAX_LINE_CHARS
                ? trimmed
                : trimmed.substring(0, MAX_LINE_CHARS) + "…";
    }
}