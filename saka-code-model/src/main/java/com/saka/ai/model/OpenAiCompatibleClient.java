package com.saka.ai.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.saka.ai.types.Message;
import com.saka.ai.types.ModelException;
import com.saka.ai.types.Role;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolSpec;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


public final class OpenAiCompatibleClient implements LlmClient {

    private static final int MAX_ERROR_BODY = 800;
    private static final TypeReference<Map<String, Object>> ARGUMENTS_TYPE = new TypeReference<>() {
    };

    private final LlmConfig config;
    private final ObjectMapper mapper;
    private final HttpClient http;

    public OpenAiCompatibleClient(LlmConfig config) {
        this(config, new ObjectMapper());
    }

    OpenAiCompatibleClient(LlmConfig config, ObjectMapper mapper) {
        this.config = config;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolSpec> tools) {
        String requestBody;
        try {
            requestBody = mapper.writeValueAsString(buildPayload(messages, tools));
        } catch (JsonProcessingException e) {
            throw new ModelException("无法构建模型请求: " + e.getOriginalMessage(), e);
        }

        HttpRequest request = HttpRequest.newBuilder(config.endpoint())
                .timeout(config.timeout())
                .header("Authorization", "Bearer " + config.apiKey())
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelException("模型请求被中断", e);
        } catch (IOException e) {
            throw new ModelException("模型请求失败: " + e.getMessage(), e);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new ModelException(
                    "模型接口返回 HTTP " + response.statusCode() + ": " + truncate(response.body(), MAX_ERROR_BODY),
                    response.statusCode());
        }
        return parseResponse(response.body());
    }

    private ObjectNode buildPayload(List<Message> messages, List<ToolSpec> tools) throws JsonProcessingException {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", config.model());
        root.put("stream", false);
        ArrayNode messageArray = root.putArray("messages");
        for (Message message : messages)
            messageArray.add(toWireMessage(message));

        if (tools != null && !tools.isEmpty()) {
            ArrayNode toolArray = root.putArray("tools");
            for (ToolSpec spec : tools) {
                ObjectNode toolNode = toolArray.addObject();
                toolNode.put("type", "function");
                ObjectNode function = toolNode.putObject("function");
                function.put("name", spec.name());
                function.put("description", spec.description());
                function.set("parameters", mapper.valueToTree(spec.parameters()));
            }
            root.put("tool_choice", "auto");
        }
        return root;
    }

    private ObjectNode toWireMessage(Message message) throws JsonProcessingException {
        ObjectNode node = mapper.createObjectNode();
        node.put("role", message.role().wireName());

        switch (message.role()) {
            case SYSTEM, USER -> node.put("content", nullToEmpty(message.content()));
            case ASSISTANT -> {
                if (message.content() == null)
                    node.putNull("content");
                else node.put("content", message.content());
                if (message.hasToolCalls()) {
                    ArrayNode calls = node.putArray("tool_calls");
                    for (ToolCall call : message.toolCalls()) {
                        ObjectNode callNode = calls.addObject();
                        callNode.put("id", call.id());
                        callNode.put("type", "function");
                        ObjectNode function = callNode.putObject("function");
                        function.put("name", call.name());
                        function.put("arguments", mapper.writeValueAsString(call.arguments()));
                    }
                }
            }
            case TOOL -> {
                node.put("tool_call_id", message.toolCallId());
                node.put("content", nullToEmpty(message.content()));
            }
        }
        return node;
    }

    private ChatResponse parseResponse(String body) {
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new ModelException("无法解析模型响应: " + truncate(body, MAX_ERROR_BODY), e);
        }

        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty())
            throw new ModelException("模型响应缺少 choices: " + truncate(body, MAX_ERROR_BODY));

        JsonNode message = choices.get(0).path("message");
        if (message.isMissingNode() || !message.isObject())
            throw new ModelException("模型响应缺少 message: " + truncate(body, MAX_ERROR_BODY));

        String content = extractContent(message.get("content"));
        List<ToolCall> toolCalls = extractToolCalls(message.get("tool_calls"));
        return new ChatResponse(content, toolCalls);
    }

    private static String extractContent(JsonNode contentNode) {
        if (contentNode == null || contentNode.isNull() || contentNode.isMissingNode())
            return null;
        if (contentNode.isTextual())
            return contentNode.asText();
        if (contentNode.isArray()) {
            StringBuilder text = new StringBuilder();
            for (JsonNode part : contentNode) {
                if (part.isTextual())
                    text.append(part.asText());
                else if (part.hasNonNull("text"))
                    text.append(part.path("text").asText());
            }
            return text.isEmpty() ? null : text.toString();
        }
        return contentNode.asText();
    }

    private List<ToolCall> extractToolCalls(JsonNode toolCallsNode) {
        if (toolCallsNode == null || !toolCallsNode.isArray())
            return List.of();

        List<ToolCall> calls = new ArrayList<>();
        int index = 0;
        for (JsonNode rawCall : toolCallsNode) {
            String id = textOrNull(rawCall.get("id"));
            if (id == null)
                id = "call_" + index;
            JsonNode function = rawCall.path("function");
            String name = textOrNull(function.get("name"));
            if (name == null)
                throw new ModelException("模型返回的工具调用缺少名称: " + truncate(rawCall.toString(), MAX_ERROR_BODY));
            Map<String, Object> arguments = parseArguments(function.get("arguments"));
            calls.add(new ToolCall(id, name, arguments));
            index++;
        }
        return calls;
    }

    private Map<String, Object> parseArguments(JsonNode argumentsNode) {
        if (argumentsNode == null || argumentsNode.isNull() || argumentsNode.isMissingNode())
            return Map.of();
        if (argumentsNode.isObject())
            return mapper.convertValue(argumentsNode, ARGUMENTS_TYPE);

        if (argumentsNode.isTextual()) {
            String raw = argumentsNode.asText().trim();
            if (raw.isEmpty())
                return Map.of();
            try {
                JsonNode parsed = mapper.readTree(raw);
                if (!parsed.isObject())
                    throw new ModelException("工具参数不是 JSON 对象: " + truncate(raw, 300));
                return mapper.convertValue(parsed, ARGUMENTS_TYPE);
            } catch (JsonProcessingException e) {
                throw new ModelException("无法解析工具参数: " + truncate(raw, 300), e);
            }
        }
        throw new ModelException("工具参数格式非法: " + truncate(argumentsNode.toString(), 300));
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode())
            return null;
        String text = node.asText();
        return text == null || text.isBlank() ? null : text;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String value, int maxChars) {
        if (value == null)
            return "";
        if (value.length() <= maxChars)
            return value;
        return value.substring(0, maxChars) + "...";
    }
}