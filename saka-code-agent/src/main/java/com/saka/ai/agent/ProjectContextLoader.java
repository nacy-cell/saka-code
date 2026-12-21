package com.saka.ai.agent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

public final class ProjectContextLoader {

    public static final String AGENTS_FILE = "AGENTS.md";
    public static final String SPEC_FILE = "specs/current.md";

    public static ProjectContext load(Path workingDirectory) {
        Path cwd = workingDirectory.toAbsolutePath().normalize();
        Path projectRoot = findProjectRoot(cwd);

        List<String> prompts = new ArrayList<>();
        prompts.add(SystemPrompt.build(cwd));
        List<String> notices = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        List<Path> memoryFiles = new ArrayList<>();
        StringBuilder memory = new StringBuilder();
        boolean memoryFound = false;
        for (Path directory : memoryDirectories(projectRoot, cwd)) {
            Path file = directory.resolve(AGENTS_FILE);
            if (!Files.isRegularFile(file))
                continue;
            memoryFound = true;
            String text = readText(file, warnings);
            if (text == null || text.isBlank())
                continue;
            memoryFiles.add(file);
            if (!memory.isEmpty())
                memory.append("\n\n");
            memory.append("<!-- ").append(displayPath(projectRoot, file)).append(" -->\n");
            memory.append(text.strip());
        }

        if (!memory.isEmpty()) {
            prompts.add("""
                    以下是被开发项目的项目记忆（AGENTS.md），记录构建命令、包结构与约定。请遵循其中的约束：

                    """ + memory);
            notices.add("已加载项目记忆: " + memoryFiles.stream()
                    .map(file -> displayPath(projectRoot, file))
                    .collect(Collectors.joining(", ")));
        } else if (!memoryFound) {
            warnings.add("未找到 AGENTS.md，已跳过项目记忆注入。");
        }

        Path specFile = projectRoot.resolve(SPEC_FILE);
        String specText = null;
        if (Files.isRegularFile(specFile)) {
            specText = readText(specFile, warnings);
            if (specText != null && specText.isBlank()) {
                warnings.add(SPEC_FILE + " 为空，已跳过 Spec 注入。");
                specText = null;
            }
        } else {
            warnings.add("未找到 " + SPEC_FILE + "，已跳过 Spec 注入。");
        }

        if (specText != null) {
            prompts.add("""
                    以下是当前任务的 Spec（specs/current.md）。请严格按 Spec 完成当前任务，不要执行 Spec 之外的行为：

                    """ + specText.strip());
            notices.add("已加载 Spec: " + displayPath(projectRoot, specFile)
                    + "（" + specText.lines().count() + " 行）");
        } else {
            specFile = null;
        }

        return new ProjectContext(projectRoot, memoryFiles, specFile, prompts, notices, warnings);
    }

    static Path findProjectRoot(Path start) {
        Path current = start.toAbsolutePath().normalize();
        while (current != null) {
            if (Files.exists(current.resolve(".git")))
                return current;
            current = current.getParent();
        }
        return start.toAbsolutePath().normalize();
    }

    private static List<Path> memoryDirectories(Path projectRoot, Path cwd) {
        List<Path> directories = new ArrayList<>();
        Path current = cwd;
        while (current != null && !current.equals(projectRoot)) {
            directories.add(current);
            current = current.getParent();
        }
        if (current == null) {
            directories.clear();
            directories.add(cwd);
        }
        directories.add(projectRoot);
        Collections.reverse(directories);
        return directories;
    }

    private static String readText(Path file, List<String> warnings) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            warnings.add("读取 " + file + " 失败: " + e.getMessage());
            return null;
        }
    }

    private static String displayPath(Path base, Path file) {
        try {
            return base.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            return file.toString().replace('\\', '/');
        }
    }
}