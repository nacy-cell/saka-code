package com.saka.ai.model;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmConfigTest {

    @Test
    void sakaKeyUsesDeepSeekDefaults() {
        LlmConfig config = LlmConfig.from(Map.of("SAKA_API_KEY", "secret"));

        assertEquals("secret", config.apiKey());
        assertEquals("https://api.deepseek.com", config.baseUrl());
        assertEquals("deepseek-v4-flash", config.model());
        assertTrue(config.hasApiKey());
        assertEquals("https://api.deepseek.com/chat/completions", config.endpoint().toString());
    }

    @Test
    void ignoresNonSakaVariables() {
        LlmConfig config = LlmConfig.from(Map.of(
                "OPENAI_API_KEY", "openai-key",
                "DEEPSEEK_API_KEY", "deepseek-key",
                "OPENAI_BASE_URL", "https://api.openai.com/v1"
        ));

        assertFalse(config.hasApiKey());
        assertEquals("https://api.deepseek.com", config.baseUrl());
        assertEquals("deepseek-v4-flash", config.model());
    }

    @Test
    void blankBaseUrlFallsBackToDefault() {
        LlmConfig config = LlmConfig.from(Map.of(
                "SAKA_API_KEY", "secret",
                "SAKA_BASE_URL", "   "
        ));

        assertEquals("https://api.deepseek.com", config.baseUrl());
        assertEquals("https://api.deepseek.com/chat/completions", config.endpoint().toString());
    }

    @Test
    void slashOnlyBaseUrlFallsBackToDefault() {
        LlmConfig config = new LlmConfig("/", "secret", "model", null);

        assertEquals("https://api.deepseek.com", config.baseUrl());
    }

    @Test
    void explicitValuesWin() {
        LlmConfig config = LlmConfig.from(Map.of(
                "SAKA_API_KEY", "key",
                "SAKA_BASE_URL", "http://localhost:8080/v1/",
                "SAKA_MODEL", "my-model",
                "SAKA_TIMEOUT_SECONDS", "30"
        ));

        assertEquals("http://localhost:8080/v1", config.baseUrl());
        assertEquals("my-model", config.model());
        assertEquals(Duration.ofSeconds(30), config.timeout());
        assertEquals("http://localhost:8080/v1/chat/completions", config.endpoint().toString());
    }

    @Test
    void endpointMayAlreadyBeComplete() {
        LlmConfig config = new LlmConfig(
                "http://localhost:8080/v1/chat/completions", "key", "model", null);

        assertEquals("http://localhost:8080/v1/chat/completions", config.endpoint().toString());
        assertEquals(LlmConfig.DEFAULT_TIMEOUT, config.timeout());
    }

    @Test
    void missingKeyIsReportedWithDeepSeekDefaults() {
        LlmConfig config = LlmConfig.from(Map.of());

        assertFalse(config.hasApiKey());
        assertEquals("https://api.deepseek.com", config.baseUrl());
        assertEquals("deepseek-v4-flash", config.model());
    }
}