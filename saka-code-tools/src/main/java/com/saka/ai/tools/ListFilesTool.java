package com.saka.ai.tools;


import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


public final class ListFilesTool implements Tool {

    public static final int MAX_RESULTS = 500;

    private final Path workingDirectory;

    public ListFilesTool(Path workingDirectory) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
    }

    @Override
    public String name() {
        return "list_files";
    }

    @Override
    public String description() {
        return "List files whose relative path or file name matches a glob pattern, "
                + "for example \"**/*.java\" or \"pom.xml\". Returns paths relative to the "
                + "working directory. Skips .git, target, node_modules and .idea, "
                + "and returns at most " + MAX_RESULTS + " files.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "pattern", Map.of("type", "string",
                                "description", "Glob pattern, e.g. \"**/*.java\" or \"*.md\"")
                ),
                "required", List.of("pattern")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String patternText = ToolArguments.requireString(arguments, "pattern");
        PathMatcher matcher;
        PathMatcher topLevelMatcher;
        try {
            matcher = FileSystems.getDefault().getPathMatcher("glob:" + patternText);
            String topLevelPattern = patternText;
            while (topLevelPattern.startsWith("**/") && topLevelPattern.length() > 3)
                topLevelPattern = topLevelPattern.substring(3);
            topLevelMatcher = topLevelPattern.equals(patternText)
                    ? null : FileSystems.getDefault().getPathMatcher("glob:" + topLevelPattern);
        } catch (IllegalArgumentException e) {
            throw new ToolException("Invalid glob pattern \"" + patternText + "\": "
                    + e.getMessage());
        }

        Path root = workingDirectory.toAbsolutePath().normalize();
        if (!Files.isDirectory(root))
            throw new ToolException("Working directory does not exist: " + root);

        List<String> files = new ArrayList<>();
        boolean truncated;
        try (Stream<Path> stream = Files.walk(root)) {
            Iterator<Path> matches = stream
                    .filter(Files::isRegularFile)
                    .filter(file -> !ToolFiles.isSkipped(root, file))
                    .map(root::relativize)
                    .filter(path -> matches(matcher, topLevelMatcher, path))
                    .sorted()
                    .iterator();
            while (matches.hasNext() && files.size() < MAX_RESULTS)
                files.add(matches.next().toString().replace('\\', '/'));
            truncated = matches.hasNext();
        } catch (IOException e) {
            throw new ToolException("Failed to list files under " + root + ": " + e.getMessage(), e);
        }

        if (files.isEmpty())
            return ToolResult.ok("No files match \"" + patternText + "\" under " + root);

        StringBuilder output = new StringBuilder();
        output.append(files.size()).append(" file(s) matching \"").append(patternText).append("\":\n");
        for (String file : files)
            output.append(file).append('\n');
        if (truncated)
            output.append("... [reached the ").append(MAX_RESULTS)
                    .append("-file limit; narrow the pattern]\n");
        return ToolResult.ok(output.toString());
    }

    private static boolean matches(PathMatcher matcher, PathMatcher topLevelMatcher, Path path) {
        if (matcher.matches(path) || matcher.matches(path.getFileName()))
            return true;
        return topLevelMatcher != null
                && (topLevelMatcher.matches(path) || topLevelMatcher.matches(path.getFileName()));
    }
}