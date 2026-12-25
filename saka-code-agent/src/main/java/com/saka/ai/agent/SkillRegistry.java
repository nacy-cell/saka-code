package com.saka.ai.agent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class SkillRegistry {

    public static final String SKILL_FILE = "SKILL.md";
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]*");

    private final Path skillsDirectory;

    public SkillRegistry(Path skillsDirectory) {
        this.skillsDirectory = Objects.requireNonNull(skillsDirectory, "skillsDirectory")
                .toAbsolutePath().normalize();
    }

    public Path skillsDirectory() {
        return skillsDirectory;
    }

    public Optional<Skill> find(String name) {
        if (name == null || !NAME.matcher(name).matches())
            return Optional.empty();
        Path directory = skillsDirectory.resolve(name).normalize();
        if (!directory.startsWith(skillsDirectory))
            return Optional.empty();
        Path file = directory.resolve(SKILL_FILE);
        if (!Files.isRegularFile(file))
            return Optional.empty();
        try {
            return Optional.of(new Skill(name, file, Files.readString(file, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    public List<String> names() {
        if (!Files.isDirectory(skillsDirectory))
            return List.of();
        try (Stream<Path> stream = Files.list(skillsDirectory)) {
            return stream.filter(Files::isDirectory)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> NAME.matcher(name).matches())
                    .filter(name -> Files.isRegularFile(skillsDirectory.resolve(name).resolve(SKILL_FILE)))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public Optional<String> expandCommand(String input) {
        if (input == null)
            return Optional.empty();
        String trimmed = input.strip();
        if (!trimmed.startsWith("/"))
            return Optional.empty();
        String commandLine = trimmed.substring(1);
        int split = 0;
        while (split < commandLine.length() && !Character.isWhitespace(commandLine.charAt(split)))
            split++;
        String name = commandLine.substring(0, split);
        String args = commandLine.substring(split).strip();
        Optional<Skill> skill = find(name);
        if (skill.isEmpty())
            return Optional.empty();

        StringBuilder message = new StringBuilder();
        message.append("请按 Skill `").append(name).append("` 的步骤完成请求");
        if (args.isEmpty())
            message.append("（未提供额外参数，请按 Skill 步骤新增一个 API 接口）");
        else message.append("：").append(args);

        message.append("\n\n--- Skill: ").append(name)
                .append(" (skills/").append(name).append('/').append(SKILL_FILE).append(") ---\n");
        message.append(skill.get().content().strip()).append('\n');
        message.append("--- End Skill ---");
        return Optional.of(message.toString());
    }
}
