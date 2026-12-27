package com.saka.ai.agent;

import com.saka.ai.model.ChatResponse;
import com.saka.ai.model.LlmClient;
import com.saka.ai.types.Message;
import com.saka.ai.types.ModelException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public final class DiffReviewer {

    public static final String SYSTEM_PROMPT = """
            你是审查子 Agent，职责仅为“对照 Spec 审查 diff”。不要提出实现方案，不要修改文件，
            只判断给出的 diff 是否在 Spec 允许范围内。

            审查规则：
            - 依据 Spec 全文、项目约定（若 Spec 或上下文提及）与 diff 内容判断。
            - diff 中任何超出 Spec 描述、接口契约或约束条件的修改都是越界。
            - 拿不准的修改判为越界，并说明原因。

            输出格式（只输出以下内容，不要附加解释）：
            - 合规：输出一行 `✓ 合规`
            - 越界：每行一条 `✗ 越界：{文件}:{行号} — {原因}`，可多条；尽量引用 diff 中的具体文件与行号。
            """;

    private final LlmClient llmClient;

    public DiffReviewer(LlmClient llmClient) {
        this.llmClient = Objects.requireNonNull(llmClient, "llmClient");
    }

    public ReviewResult review(String specText, List<Path> diffFiles) {
        if (diffFiles == null || diffFiles.isEmpty())
            return ReviewResult.parse("✓ 合规");

        StringBuilder user = new StringBuilder();
        user.append("Spec 全文：\n");
        user.append(specText == null || specText.isBlank()
                ? "(未找到 specs/current.md)" : specText.strip()).append("\n\n");
        user.append("Diff 文件路径：\n");
        for (Path file : diffFiles)
            user.append("- ").append(file.toAbsolutePath().normalize()).append('\n');
        user.append("\nDiff 内容：\n");
        for (Path file : diffFiles) {
            String content;
            try {
                content = Files.readString(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new ModelException("读取 diff 文件失败 " + file + ": " + e.getMessage(), e);
            }
            user.append("### ").append(file.toAbsolutePath().normalize()).append('\n');
            user.append(content.stripTrailing()).append("\n\n");
        }

        List<Message> messages = List.of(
                Message.system(SYSTEM_PROMPT),
                Message.user(user.toString()));
        ChatResponse response = llmClient.chat(messages, List.of());
        return ReviewResult.parse(response.content());
    }
}
