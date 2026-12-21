package com.saka.ai.agent;


import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectContextLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsSpecAndMemoryFromProjectRootAndWorkingDirectory() throws IOException {
        Path root = tempDir.toAbsolutePath().normalize();
        Files.createDirectories(root.resolve(".git"));
        Files.writeString(root.resolve("AGENTS.md"), "root memory");
        Path module = root.resolve("module");
        Files.createDirectories(module);
        Files.writeString(module.resolve("AGENTS.md"), "module memory");
        Files.createDirectories(root.resolve("specs"));
        Files.writeString(root.resolve("specs/current.md"), "# Spec\nDo it");

        ProjectContext context = ProjectContextLoader.load(module);

        assertEquals(root, context.projectRoot());
        assertEquals(List.of(root.resolve("AGENTS.md"), module.resolve("AGENTS.md")),
                context.memoryFiles());
        assertEquals(root.resolve("specs/current.md"), context.specFile());
        assertEquals(3, context.systemPrompts().size());
        assertTrue(context.systemPrompts().get(0).contains("saka-code"));

        String memoryPrompt = context.systemPrompts().get(1);
        assertTrue(memoryPrompt.contains("<!-- AGENTS.md -->"));
        assertTrue(memoryPrompt.contains("<!-- module/AGENTS.md -->"));
        assertTrue(memoryPrompt.indexOf("root memory") < memoryPrompt.indexOf("module memory"));

        assertTrue(context.systemPrompts().get(2).contains("Do it"));
        assertTrue(context.warnings().isEmpty());
        assertEquals(List.of(
                "已加载项目记忆: AGENTS.md, module/AGENTS.md",
                "已加载 Spec: specs/current.md（2 行）"), context.notices());
    }

    @Test
    void warnsWhenSpecAndMemoryAreMissing() {
        ProjectContext context = ProjectContextLoader.load(tempDir);

        assertEquals(1, context.systemPrompts().size());
        assertEquals(2, context.warnings().size());
        assertTrue(context.warnings().get(0).contains("AGENTS.md"));
        assertTrue(context.warnings().get(1).contains("specs/current.md"));
        assertTrue(context.notices().isEmpty());
        assertNull(context.specFile());
    }

    @Test
    void loadsMemoryLayerByLayerFromRootToWorkingDirectory() throws IOException {
        Path root = tempDir.toAbsolutePath().normalize();
        Files.createDirectories(root.resolve(".git"));
        Files.writeString(root.resolve("AGENTS.md"), "root memory");
        Path module = root.resolve("a/b");
        Path cwd = module.resolve("c");
        Files.createDirectories(cwd);
        Files.writeString(module.resolve("AGENTS.md"), "module memory");
        Files.writeString(cwd.resolve("AGENTS.md"), "cwd memory");

        ProjectContext context = ProjectContextLoader.load(cwd);

        assertEquals(List.of(root.resolve("AGENTS.md"), module.resolve("AGENTS.md"), cwd.resolve("AGENTS.md")),
                context.memoryFiles());
        String memoryPrompt = context.systemPrompts().get(1);
        assertTrue(memoryPrompt.indexOf("root memory") < memoryPrompt.indexOf("module memory"));
        assertTrue(memoryPrompt.indexOf("module memory") < memoryPrompt.indexOf("cwd memory"));
    }

    @Test
    void findsProjectRootByWalkingUp() throws IOException {
        Path root = tempDir.toAbsolutePath().normalize();
        Files.createDirectories(root.resolve(".git"));
        Path deep = root.resolve("a/b/c");
        Files.createDirectories(deep);

        assertEquals(root, ProjectContextLoader.findProjectRoot(deep));
    }

    @Test
    void fallsBackToWorkingDirectoryWithoutGitRoot() {
        assertEquals(tempDir.toAbsolutePath().normalize(),
                ProjectContextLoader.findProjectRoot(tempDir));
    }

    @Test
    void ignoresBlankAgentsFile() throws IOException {
        Path root = tempDir.toAbsolutePath().normalize();
        Files.writeString(root.resolve("AGENTS.md"), "   \n");
        Files.createDirectories(root.resolve("specs"));
        Files.writeString(root.resolve("specs/current.md"), "spec");

        ProjectContext context = ProjectContextLoader.load(root);

        assertTrue(context.memoryFiles().isEmpty());
        assertTrue(context.warnings().isEmpty());
        assertEquals(2, context.systemPrompts().size());
    }
}