package com.jarytech.nexus.modelgateway.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jarytech.nexus.modelgateway.config.ModelGatewayProperties;
import com.jarytech.nexus.modelgateway.service.ModelCallLogRecord;
import com.jarytech.nexus.modelgateway.service.ModelCallLogService;
import com.sun.net.httpserver.HttpServer;

/**
 * Anthropic Messages 兼容入口单元测试。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
class AnthropicMessagesControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicReference<JsonNode> lastRequest = new AtomicReference<>();
    private final List<ModelCallLogRecord> logs = new ArrayList<>();
    private HttpServer upstream;
    private AnthropicMessagesController controller;

    @BeforeEach
    void setUp() throws IOException {
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/chat/completions", exchange -> {
            try (exchange) {
                lastRequest.set(objectMapper.readTree(exchange.getRequestBody().readAllBytes()));
                boolean stream = lastRequest.get().path("stream").asBoolean(false);
                if (stream) {
                    exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                    exchange.sendResponseHeaders(200, 0);
                    try (OutputStream out = exchange.getResponseBody()) {
                        write(out, "data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n");
                        write(out, "data: {\"choices\":[{\"delta\":{\"content\":\"好\"},\"finish_reason\":\"stop\"}]}\n\n");
                        write(out, "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":4,\"completion_tokens\":6}}\n\n");
                        write(out, "data: [DONE]\n\n");
                    }
                } else {
                    byte[] bytes = ("{\"choices\":[{\"message\":{\"content\":\"答复\"},\"finish_reason\":\"stop\"}],"
                            + "\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":5}}")
                            .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                }
            }
        });
        upstream.start();
        int port = upstream.getAddress().getPort();
        ModelGatewayProperties properties = new ModelGatewayProperties();
        properties.setInjectStreamUsage(true);
        properties.getUpstream().setBaseUrl("http://127.0.0.1:" + port);
        properties.getUpstream().setModel("upstream-anthropic-model");
        properties.getUpstream().setTimeoutSeconds(5);
        ModelCallLogService logService = new ModelCallLogService(null) {
            @Override
            public void record(ModelCallLogRecord record) {
                logs.add(record);
            }
        };
        controller = new AnthropicMessagesController(properties, logService, objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
    }

    @AfterEach
    void tearDown() {
        upstream.stop(0);
    }

    private void write(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private ObjectNode anthropicBody(boolean stream) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", "client-model");
        body.put("max_tokens", 256);
        body.put("stream", stream);
        body.put("system", "你是助手");
        body.putArray("messages").addObject().put("role", "user").put("content", "你好");
        return body;
    }

    private String bodyText(ResponseEntity<?> response) throws IOException {
        MockHttpServletResponse out = new MockHttpServletResponse();
        ((StreamingResponseBody) response.getBody()).writeTo(out.getOutputStream());
        return new String(out.getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    void testNonStreamAnthropicConversion() throws Exception {
        ResponseEntity<?> response = controller.messages(
                anthropicBody(false), "trace-a-ns", "t1", "ask-data", new MockHttpServletResponse());
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        JsonNode body = objectMapper.readTree(bodyText(response));
        assertThat(body.path("type").asText()).isEqualTo("message");
        assertThat(body.path("role").asText()).isEqualTo("assistant");
        assertThat(body.path("content").path(0).path("text").asText()).isEqualTo("答复");
        assertThat(body.path("usage").path("input_tokens").asInt()).isEqualTo(3);
        assertThat(body.path("usage").path("output_tokens").asInt()).isEqualTo(5);

        JsonNode sent = lastRequest.get();
        assertThat(sent.path("model").asText()).isEqualTo("upstream-anthropic-model");
        assertThat(sent.path("messages").path(0).path("role").asText()).isEqualTo("system");
        assertThat(sent.path("messages").path(1).path("content").asText()).isEqualTo("你好");
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).promptTokens()).isEqualTo(3);
    }

    @Test
    void testStreamAnthropicConversion() throws Exception {
        ResponseEntity<?> response = controller.messages(
                anthropicBody(true), "trace-a-st", "t1", "ask-data", new MockHttpServletResponse());
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.TEXT_EVENT_STREAM);
        String sse = bodyText(response);
        assertThat(sse).contains("event: message_start").contains("event: content_block_start")
                .contains("event: content_block_delta").contains("\"text\":\"你\"")
                .contains("\"text\":\"好\"").contains("event: content_block_stop")
                .contains("event: message_delta").contains("\"output_tokens\":6")
                .contains("event: message_stop");
        assertThat(lastRequest.get().path("stream").asBoolean()).isTrue();
        assertThat(lastRequest.get().path("stream_options").path("include_usage").asBoolean()).isTrue();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).completionTokens()).isEqualTo(6);
        assertThat(logs.get(0).status()).isEqualTo("SUCCESS");
    }

    @Test
    void testFallbackUpstreamUsedWhenPrimaryFails() throws Exception {
        ModelGatewayProperties properties = new ModelGatewayProperties();
        properties.getUpstream().setBaseUrl("http://127.0.0.1:1");
        properties.getUpstream().setTimeoutSeconds(1);
        properties.getUpstream().setModel("primary-model");
        properties.setFallback(new ModelGatewayProperties.Upstream());
        properties.getFallback().setBaseUrl("http://127.0.0.1:" + upstream.getAddress().getPort());
        properties.getFallback().setModel("fallback-model");
        AnthropicMessagesController fallbackController = new AnthropicMessagesController(
                properties, new ModelCallLogService(null) {
                    @Override
                    public void record(ModelCallLogRecord record) {
                        logs.add(record);
                    }
                }, objectMapper, HttpClient.newHttpClient());
        ResponseEntity<?> response = fallbackController.messages(
                anthropicBody(false), "trace-fb", "t1", "ask-data", new MockHttpServletResponse());
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(lastRequest.get().path("model").asText()).isEqualTo("fallback-model");
        assertThat(logs.get(0).modelName()).isEqualTo("fallback-model");
        assertThat(logs.get(0).status()).isEqualTo("SUCCESS");
    }
}