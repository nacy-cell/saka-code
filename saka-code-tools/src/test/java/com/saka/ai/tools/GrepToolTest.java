package com.saka.ai.tools;

import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrepToolTest {

    @TempDir
    Path tempDir;

    @Test
    void findsMatchesWithLineNumbers() throws IOException {
        Path file = tempDir.resolve("src/main/java/Service.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "class Service {\n    // TODO: fix\n}\n");

        ToolResult result = new GrepTool(tempDir).execute(Map.of("pattern", "TODO"));

        assertFalse(result.error());
        assertTrue(result.content().contains("src/main/java/Service.java:2:"));
        assertTrue(result.content().contains("TODO: fix"));
    }

    @Test
    void scopesSearchToTheGivenPath() throws IOException {
        Path src = tempDir.resolve("src/App.java");
        Files.createDirectories(src.getParent());
        Files.writeString(src, "needle in src\n");
        Path docs = tempDir.resolve("docs/notes.md");
        Files.createDirectories(docs.getParent());
        Files.writeString(docs, "needle in docs\n");

        ToolResult result = new GrepTool(tempDir).execute(
                Map.of("pattern", "needle", "path", "src"));

        assertFalse(result.error());
        assertTrue(result.content().contains("src/App.java:1:"));
        assertFalse(result.content().contains("docs/notes.md"));
    }

    @Test
    void skipsBuildAndVcsDirectories() throws IOException {
        Path target = tempDir.resolve("target/Generated.java");
        Files.createDirectories(target.getParent());
        Files.writeString(target, "needle\n");
        Path source = tempDir.resolve("src/App.java");
        Files.createDirectories(source.getParent());
        Files.writeString(source, "needle\n");
    }
}