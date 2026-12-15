package com.saka.ai.model;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

public record LlmConfig(String baseUrl, String apiKey, String model, Duration timeout) {

    public static final String DEFAULT_BASE_URL = "https://api.deepseek.com";
    public static final String DEFAULT_MODEL = "deepseek-v4-flash";
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(180);

    public LlmConfig {
        baseUrl = normalizeBaseUrl(baseUrl);
        apiKey = apiKey == null ? "" : apiKey.trim();
        model = requireNonBlank(model, "model");
        timeout = timeout == null || timeout.isZero() || timeout.isNegative() ? DEFAULT_TIMEOUT : timeout;
    }

    public static LlmConfig fromEnvironment() {
        return from(System.getenv());
    }

    public static LlmConfig from(Map<String, String> env) {
        String apiKey = trimToNull(env.get("SAKA_API_KEY"));
        String baseUrl = env.get("SAKA_BASE_URL");
        String model = trimToNull(env.get("SAKA_MODEL"));
        if (model == null)
            model = DEFAULT_MODEL;
        Duration timeout = parseTimeout(env.get("SAKA_TIMEOUT_SECONDS"));
        return new LlmConfig(baseUrl, apiKey, model, timeout);
    }

    public boolean hasApiKey() {
        return !apiKey.isBlank();
    }

    public URI endpoint() {
        String endpoint = baseUrl.endsWith("/chat/completions")
                ? baseUrl
                : baseUrl + "/chat/completions";
        return URI.create(endpoint);
    }

    private static Duration parseTimeout(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null)
            return DEFAULT_TIMEOUT;
        try {
            long seconds = Long.parseLong(trimmed);
            return seconds > 0 ? Duration.ofSeconds(seconds) : DEFAULT_TIMEOUT;
        } catch (NumberFormatException ignored) {
            return DEFAULT_TIMEOUT;
        }
    }

    private static String requireNonBlank(String value, String name) {
        String trimmed = trimToNull(value);
        if (trimmed == null)
            throw new IllegalArgumentException(name + " must not be blank");
        return trimmed;
    }

    private static String normalizeBaseUrl(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null)
            return DEFAULT_BASE_URL;
        String result = trimmed;
        while (result.endsWith("/"))
            result = result.substring(0, result.length() - 1);
        return result.isEmpty() ? DEFAULT_BASE_URL : result;
    }

    private static String trimToNull(String value) {
        if (value == null)
            return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

}