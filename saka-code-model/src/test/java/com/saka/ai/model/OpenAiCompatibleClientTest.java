package com.saka.ai.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saka.ai.types.Message;
import com.saka.ai.types.ModelException;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolSpec;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAiCompatibleClientTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private HttpServer server;
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private volatile int responseStatus = 200;
    private volatile String responseBody = "";

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", this::handle);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
        byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(responseStatus, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private OpenAiCompatibleClient client() {
        LlmConfig config = new LlmConfig(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                "test-key",
                "test-model",
                null);
        return new OpenAiCompatibleClient(config);
    }

    @Test
    void parsesToolCallResponseAndSendsOpenAiPayload() throws Exception {
        responseBody = """
                {"choices":[{"message":{"role":"assistant","content":null,
                "tool_calls":[{"id":"call_2","type":"function","function":{
                "name":"write_file","arguments":"{\\"path\\":\\"HelloWorld.java\\",\\"content\\":\\"class HelloWorld {}\\"}"}}]},
                "finish_reason":"tool_calls"}]}
                """;

        List<Message> messages = List.of(
                Message.system("system prompt"),
                Message.user("create a file"),
                Message.assistant(null, List.of(new ToolCall("call_1", "read_file", Map.of("path", "pom.xml")))),
                Message.tool("call_1", "pom contents"));
        List<ToolSpec> tools = List.of(new ToolSpec(
                "write_file",
                "Write a file",
                Map.of("type", "object", "properties", Map.of("path", Map.of("type", "string")))));

        ChatResponse response = client().chat(messages, tools);

        assertEquals(1, response.toolCalls().size());
        ToolCall call = response.toolCalls().get(0);
        assertEquals("call_2", call.id());
        assertEquals("write_file", call.name());
        assertEquals("HelloWorld.java", call.arguments().get("path"));
        assertEquals("class HelloWorld {}", call.arguments().get("content"));
        assertNull(response.content());

        JsonNode payload = MAPPER.readTree(requestBody.get());
        assertEquals("test-model", payload.path("model").asText());
        assertEquals(false, payload.path("stream").asBoolean());
        assertEquals("Bearer test-key", authorization.get());
        assertEquals(4, payload.path("messages").size());
        assertEquals("system", payload.path("messages").get(0).path("role").asText());
        assertEquals("assistant", payload.path("messages").get(2).path("role").asText());
        String arguments = payload.path("messages").get(2)
                .path("tool_calls").get(0).path("function").path("arguments").asText();
        assertEquals("pom.xml", MAPPER.readTree(arguments).path("path").asText());
        assertEquals("call_1", payload.path("messages").get(3).path("tool_call_id").asText());
        assertEquals("function", payload.path("tools").get(0).path("type").asText());
        assertEquals("write_file", payload.path("tools").get(0).path("function").path("name").asText());
        assertEquals("object", payload.path("tools").get(0)
                .path("function").path("parameters").path("type").asText());
    }

    @Test
    void parsesTextContentAndContentParts() {
        responseBody = """
                {"choices":[{"message":{"role":"assistant","content":"done"}}]}
                """;
        ChatResponse response = client().chat(List.of(Message.user("hi")), List.of());
        assertEquals("done", response.content());
        assertTrue(response.toolCalls().isEmpty());

        responseBody = """
                {"choices":[{"message":{"role":"assistant",
                "content":[{"type":"text","text":"hello "},{"type":"text","text":"world"}]}}]}
                """;
        response = client().chat(List.of(Message.user("hi")), List.of());
        assertEquals("hello world", response.content());
    }

    @Test
    void acceptsArgumentsAsObject() {
        responseBody = """
                {"choices":[{"message":{"role":"assistant","content":null,
                "tool_calls":[{"id":"call_1","type":"function","function":{
                "name":"read_file","arguments":{"path":"README.md"}}}]}}]}
                """;

        ChatResponse response = client().chat(List.of(Message.user("read")), List.of());

        assertEquals("README.md", response.toolCalls().get(0).arguments().get("path"));
    }

    @Test
    void reportsHttpError() {
        responseStatus = 401;
        responseBody = "{\"error\":\"invalid api key\"}";

        ModelException exception = assertThrows(ModelException.class,
                () -> client().chat(List.of(Message.user("hi")), List.of()));

        assertEquals(401, exception.statusCode());
        assertTrue(exception.getMessage().contains("401"));
        assertTrue(exception.getMessage().contains("invalid api key"));
    }

    @Test
    void rejectsMalformedResponse() {
        responseBody = "{\"unexpected\":true}";

        assertThrows(ModelException.class,
                () -> client().chat(List.of(Message.user("hi")), List.of()));
    }
}