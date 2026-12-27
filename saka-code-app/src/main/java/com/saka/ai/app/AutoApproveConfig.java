package com.saka.ai.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

final class AutoApproveConfig {

    static final String FILE_NAME = "config.json";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    record Result(boolean autoApprove, String warning) {
    }

    static Result load(Path configFile, boolean cliFlag) {
        if (cliFlag)
            return new Result(true, null);
        if (configFile == null || !Files.isRegularFile(configFile))
            return new Result(false, null);
        try {
            JsonNode root = MAPPER.readTree(configFile.toFile());
            JsonNode node = root.has("autoApprove") ? root.get("autoApprove") : root.get("auto_approve");
            boolean enabled = node != null && node.asBoolean(false);
            return new Result(enabled, null);
        } catch (IOException e) {
            return new Result(false, "读取配置文件失败 " + configFile + ": " + e.getMessage());
        }
    }
}