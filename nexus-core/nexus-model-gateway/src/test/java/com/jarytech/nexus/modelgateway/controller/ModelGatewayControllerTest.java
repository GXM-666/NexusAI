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
import com.jarytech.nexus.common.error.ApiErrorResponse;
import com.jarytech.nexus.modelgateway.config.ModelGatewayProperties;
import com.jarytech.nexus.modelgateway.service.ModelCallLogRecord;
import com.jarytech.nexus.modelgateway.service.ModelCallLogService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * 模型网关控制器单元测试（使用 JDK 内置 HttpServer 模拟上游）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
class ModelGatewayControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private HttpServer upstreamServer;

    private final AtomicReference<JsonNode> lastUpstreamRequest = new AtomicReference<>();

    private final List<ModelCallLogRecord> capturedLogs = new ArrayList<>();

    private ModelGatewayController controller;

    @BeforeEach
    void setUp() throws IOException {
        upstreamServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstreamServer.createContext("/chat/completions", this::handleUpstream);
        upstreamServer.start();
        int port = upstreamServer.getAddress().getPort();

        ModelGatewayProperties properties = new ModelGatewayProperties();
        properties.setPluginKeys(List.of("plugin-key"));
        properties.setInjectStreamUsage(true);
        properties.getUpstream().setBaseUrl("http://127.0.0.1:" + port);
        properties.getUpstream().setApiKey("upstream-secret");
        properties.getUpstream().setModel("upstream-model");
        properties.getUpstream().setTimeoutSeconds(5);
        properties.getUpstream().setConnectTimeoutSeconds(2);

        ModelCallLogService logService = new ModelCallLogService(null) {
            @Override
            public void record(ModelCallLogRecord record) {
                capturedLogs.add(record);
            }
        };
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        controller = new ModelGatewayController(properties, logService, objectMapper, httpClient);
    }

    @AfterEach
    void tearDown() {
        if (upstreamServer != null) {
            upstreamServer.stop(0);
        }
    }

    private void handleUpstream(HttpExchange exchange) throws IOException {
        try (exchange) {
            byte[] requestBytes = exchange.getRequestBody().readAllBytes();
            JsonNode requestJson = objectMapper.readTree(requestBytes);
            lastUpstreamRequest.set(requestJson);
            boolean stream = requestJson.path("stream").asBoolean(false);
            if (stream) {
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream out = exchange.getResponseBody()) {
                    write(out, "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\n\n");
                    write(out, "data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}\n\n");
                    write(out, "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":13,\"completion_tokens\":21}}\n\n");
                    write(out, "data: [DONE]\n\n");
                }
            } else {
                String response = "{\"id\":\"cmpl-1\",\"object\":\"chat.completion\",\"model\":\"upstream-model\","
                        + "\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}],"
                        + "\"usage\":{\"prompt_tokens\":11,\"completion_tokens\":7,\"total_tokens\":18}}";
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
        }
    }

    private void write(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private ObjectNode requestBody(boolean stream) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", "client-model");
        body.put("stream", stream);
        body.putArray("messages").addObject().put("role", "user").put("content", "hi");
        return body;
    }

    private String bodyText(ResponseEntity<?> response) throws IOException {
        MockHttpServletResponse outputResponse = new MockHttpServletResponse();
        Object body = response.getBody();
        if (body instanceof StreamingResponseBody streamingBody) {
            streamingBody.writeTo(outputResponse.getOutputStream());
        } else if (body != null) {
            outputResponse.getWriter().write(body.toString());
        }
        return new String(outputResponse.getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    void testNonStreamCallIsProxiedAndLogged() throws Exception {
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();

        ResponseEntity<?> response = controller.chatCompletions(
                requestBody(false), "trace-non-stream", "tenant-1", "mock-adapter", servletResponse);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(bodyText(response)).contains("cmpl-1");
        assertThat(servletResponse.getHeader("X-Nexus-Trace-Id")).isEqualTo("trace-non-stream");

        JsonNode upstreamRequest = lastUpstreamRequest.get();
        assertThat(upstreamRequest.path("model").asText()).isEqualTo("upstream-model");

        assertThat(capturedLogs).hasSize(1);
        ModelCallLogRecord record = capturedLogs.get(0);
        assertThat(record.traceId()).isEqualTo("trace-non-stream");
        assertThat(record.tenantId()).isEqualTo("tenant-1");
        assertThat(record.pluginId()).isEqualTo("mock-adapter");
        assertThat(record.modelName()).isEqualTo("upstream-model");
        assertThat(record.promptTokens()).isEqualTo(11);
        assertThat(record.completionTokens()).isEqualTo(7);
        assertThat(record.status()).isEqualTo("SUCCESS");
        assertThat(record.errorCode()).isNull();
        assertThat(record.latencyMs()).isNotNull();
    }

    @Test
    void testStreamCallIsProxiedAndTokensAreLoggedFromUsageChunk() throws Exception {
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();

        ResponseEntity<?> response = controller.chatCompletions(
                requestBody(true), "trace-stream", "tenant-1", "mock-adapter", servletResponse);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.TEXT_EVENT_STREAM);
        assertThat(response.getBody()).isInstanceOf(StreamingResponseBody.class);

        String sseBody = bodyText(response);
        assertThat(sseBody).contains("\"content\":\"你好\"");
        assertThat(sseBody).contains("[DONE]");

        JsonNode upstreamRequest = lastUpstreamRequest.get();
        assertThat(upstreamRequest.path("model").asText()).isEqualTo("upstream-model");
        assertThat(upstreamRequest.path("stream_options").path("include_usage").asBoolean()).isTrue();

        assertThat(capturedLogs).hasSize(1);
        ModelCallLogRecord record = capturedLogs.get(0);
        assertThat(record.traceId()).isEqualTo("trace-stream");
        assertThat(record.promptTokens()).isEqualTo(13);
        assertThat(record.completionTokens()).isEqualTo(21);
        assertThat(record.status()).isEqualTo("SUCCESS");
    }

    @Test
    void testRequestWithoutModelIsRejectedWhenUpstreamModelIsNotConfigured() {
        ModelGatewayProperties noModelProps = new ModelGatewayProperties();
        noModelProps.getUpstream().setBaseUrl("http://127.0.0.1:1");
        ModelGatewayController localController = new ModelGatewayController(
                noModelProps, new ModelCallLogService(null) {
                    @Override
                    public void record(ModelCallLogRecord record) {
                        capturedLogs.add(record);
                    }
                }, objectMapper, HttpClient.newHttpClient());
        ObjectNode body = objectMapper.createObjectNode();
        body.putArray("messages");
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> localController.chatCompletions(
                body, "t", null, null, servletResponse))
                .isInstanceOf(GatewayRequestException.class)
                .hasMessageContaining("model is required");
    }

    @Test
    void testUpstreamHttpErrorIsReturnedAndLoggedAsError() throws Exception {
        upstreamServer.removeContext("/chat/completions");
        upstreamServer.createContext("/chat/completions", exchange -> {
            try (exchange) {
                byte[] bytes = "{\"error\":{\"message\":\"invalid api key\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(401, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
        });

        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        ResponseEntity<?> response = controller.chatCompletions(
                requestBody(false), "trace-error", "tenant-1", "mock-adapter", servletResponse);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(bodyText(response)).contains("invalid api key");
        assertThat(capturedLogs).hasSize(1);
        assertThat(capturedLogs.get(0).status()).isEqualTo("ERROR");
        assertThat(capturedLogs.get(0).errorCode()).isEqualTo("MODEL_ERROR");
    }

    @Test
    void testInvalidRequestBodyTypeIsRejected() {
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        JsonNode arrayBody = objectMapper.createArrayNode();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.chatCompletions(
                arrayBody, "t", null, null, servletResponse))
                .isInstanceOf(GatewayRequestException.class)
                .hasMessageContaining("JSON object");
    }

    @Test
    void testModelsEndpointReturnsConfiguredModel() {
        java.util.Map<String, Object> models = controller.listModels();
        assertThat(models.get("object")).isEqualTo("list");
        assertThat(models.get("data").toString()).contains("upstream-model");
    }

    @Test
    void testErrorResponseUsesUnifiedShape() {
        ResponseEntity<ApiErrorResponse> response = ResponseEntity.status(502)
                .body(new ApiErrorResponse("MODEL_ERROR", "upstream failed", null));
        assertThat(response.getBody().code()).isEqualTo("MODEL_ERROR");
    }
}