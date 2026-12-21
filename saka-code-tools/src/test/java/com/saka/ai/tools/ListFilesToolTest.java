package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ListFilesToolTest {

    @TempDir
    Path tempDir;

    @Test
    void listsFilesByRecursiveGlobAndSkipsBuildDirectories() throws IOException {
        write("src/main/java/App.java");
        write("src/test/java/AppTest.java");
        write("target/Generated.java");

        ToolResult result = new ListFilesTool(tempDir).execute(Map.of("pattern", "**/*.java"));

        assertFalse(result.error());
        assertTrue(result.content().contains("src/main/java/App.java"));
        assertTrue(result.content().contains("src/test/java/AppTest.java"));
        assertFalse(result.content().contains("target"));
    }

    @Test
    void matchesBareFileNameGlobs() throws IOException {
        write("README.md");
        write("docs/guide.md");
        write("src/App.java");

        ToolResult result = new ListFilesTool(tempDir).execute(Map.of("pattern", "*.md"));

        assertFalse(result.error());
        assertTrue(result.content().contains("README.md"));
        assertTrue(result.content().contains("docs/guide.md"));
        assertFalse(result.content().contains("App.java"));
    }

    @Test
    void matchesTopLevelFilesWithRecursiveGlob() throws IOException {
        write("Root.java");
        write("src/Nested.java");

        ToolResult result = new ListFilesTool(tempDir).execute(Map.of("pattern", "**/*.java"));

        assertFalse(result.error());
        assertTrue(result.content().contains("Root.java"));
        assertTrue(result.content().contains("src/Nested.java"));
    }

    @Test
    void returnsOkWhenNothingMatches() throws IOException {
        write("src/App.java");

        ToolResult result = new ListFilesTool(tempDir).execute(Map.of("pattern", "**/*.kt"));

        assertFalse(result.error());
        assertTrue(result.content().contains("No files match"));
    }

    @Test
    void rejectsInvalidGlob() {
        assertThrows(ToolException.class,
                () -> new ListFilesTool(tempDir).execute(Map.of("pattern", "**/[")));
    }

    private void write(String relativePath) throws IOException {
        Path file = tempDir.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "content\n");
    }
}