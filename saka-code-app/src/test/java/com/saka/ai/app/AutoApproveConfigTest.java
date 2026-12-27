package com.saka.ai.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoApproveConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void cliFlagEnablesAutoApprove() {
        AutoApproveConfig.Result result = AutoApproveConfig.load(
                tempDir.resolve("missing.json"), true);

        assertTrue(result.autoApprove());
        assertNull(result.warning());
    }

    @Test
    void missingConfigFileKeepsInteractiveApproval() {
        AutoApproveConfig.Result result = AutoApproveConfig.load(
                tempDir.resolve("missing.json"), false);

        assertFalse(result.autoApprove());
        assertNull(result.warning());
    }

    @Test
    void configFileEnablesAutoApprove() throws IOException {
        Path config = tempDir.resolve("config.json");
        Files.writeString(config, "{\"autoApprove\": true}");

        AutoApproveConfig.Result result = AutoApproveConfig.load(config, false);

        assertTrue(result.autoApprove());
        assertNull(result.warning());
    }

    @Test
    void configFileAcceptsSnakeCaseAndExplicitFalse() throws IOException {
        Path snake = tempDir.resolve("snake.json");
        Files.writeString(snake, "{\"auto_approve\": true}");
        assertTrue(AutoApproveConfig.load(snake, false).autoApprove());

        Path disabled = tempDir.resolve("disabled.json");
        Files.writeString(disabled, "{\"autoApprove\": false}");
        assertFalse(AutoApproveConfig.load(disabled, false).autoApprove());
    }

    @Test
    void malformedConfigWarnsAndKeepsInteractiveApproval() throws IOException {
        Path config = tempDir.resolve("broken.json");
        Files.writeString(config, "{not json");

        AutoApproveConfig.Result result = AutoApproveConfig.load(config, false);

        assertFalse(result.autoApprove());
        assertNotNull(result.warning());
    }
}
