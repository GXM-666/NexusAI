package com.jarytech.nexus.modelgateway.controller;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jarytech.nexus.common.error.ApiErrorResponse;
import com.jarytech.nexus.common.error.NexusErrorCode;
import com.jarytech.nexus.modelgateway.config.ModelGatewayProperties;
import com.jarytech.nexus.modelgateway.service.ModelCallLogRecord;
import com.jarytech.nexus.modelgateway.service.ModelCallLogService;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Anthropic Messages 兼容入口：将 Anthropic 协议转换为上游 OpenAI chat/completions。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestController
public class AnthropicMessagesController {

    private static final Logger LOG = LoggerFactory.getLogger(AnthropicMessagesController.class);

    private static final String STATUS_SUCCESS = "SUCCESS";

    private static final String STATUS_ERROR = "ERROR";

    private final ModelGatewayProperties properties;

    private final ModelCallLogService callLogService;

    private final ObjectMapper objectMapper;

    private final HttpClient httpClient;

    /**
     * 构造控制器。
     *
     * @param properties 模型网关配置
     * @param callLogService 调用日志服务
     * @param objectMapper JSON 序列化器
     * @param httpClient 上游 HttpClient
     */
    public AnthropicMessagesController(
            ModelGatewayProperties properties, ModelCallLogService callLogService,
            ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.callLogService = callLogService;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    /**
     * Anthropic Messages 入口（流式/非流式）。
     *
     * @param requestBody 请求体
     * @param traceIdHeader 链路 ID
     * @param tenantId 租户 ID
     * @param pluginId 插件 ID
     * @param servletResponse Servlet 响应
     * @return Anthropic Messages 响应
     */
    @PostMapping(path = "/llm/anthropic/v1/messages",
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.TEXT_EVENT_STREAM_VALUE})
    public ResponseEntity<StreamingResponseBody> messages(
            @RequestBody JsonNode requestBody,
            @RequestHeader(value = "X-Nexus-Trace-Id", required = false) String traceIdHeader,
            @RequestHeader(value = "X-Nexus-Tenant-Id", required = false) String tenantId,
            @RequestHeader(value = "X-Nexus-Plugin-Id", required = false) String pluginId,
            HttpServletResponse servletResponse) {
        if (!requestBody.isObject()) {
            throw new GatewayRequestException(NexusErrorCode.INVALID_ARGUMENT, "request body must be a JSON object");
        }
        boolean stream = requestBody.path("stream").asBoolean(false);
        String traceId = hasText(traceIdHeader) ? traceIdHeader : UUID.randomUUID().toString().replace("-", "");
        servletResponse.setHeader("X-Nexus-Trace-Id", traceId);
        String primaryModel = resolveModel(requestBody);
        ObjectNode openAiBody = toOpenAiRequest(requestBody, primaryModel);
        if (stream) {
            if (properties.isInjectStreamUsage()) {
                ObjectNode options = objectMapper.createObjectNode();
                options.put("include_usage", true);
                openAiBody.set("stream_options", options);
            }
            return streamMessages(openAiBody, primaryModel, requestBody.path("model").asText(primaryModel),
                    traceId, tenantId, pluginId, servletResponse);
        }
        return nonStreamMessages(openAiBody, primaryModel, requestBody.path("model").asText(primaryModel),
                traceId, tenantId, pluginId);
    }

    private ResponseEntity<StreamingResponseBody> nonStreamMessages(
            ObjectNode openAiBody, String primaryModel, String responseModel,
            String traceId, String tenantId, String pluginId) {
        long startNanos = System.nanoTime();
        Exception lastError = null;
        for (ModelGatewayProperties.Upstream candidate : candidateUpstreams()) {
            String model = hasText(candidate.getModel()) ? candidate.getModel() : primaryModel;
            ObjectNode body = openAiBody.deepCopy();
            body.put("model", model);
            try {
                HttpRequest request = buildRequest(body, candidate, false);
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                if (isSuccess(response.statusCode())) {
                    JsonNode node = objectMapper.readTree(response.body());
                    String content = node.path("choices").path(0).path("message").path("content").asText("");
                    Integer promptTokens = readToken(node, "prompt_tokens");
                    Integer completionTokens = readToken(node, "completion_tokens");
                    recordLog(traceId, tenantId, pluginId, model, promptTokens, completionTokens,
                            elapsed(startNanos), STATUS_SUCCESS, null);
                    ObjectNode result = buildAnthropicMessage(responseModel, content, node, promptTokens, completionTokens);
                    return jsonResponse(200, result);
                }
                if (response.statusCode() >= 500) {
                    lastError = new IOException("upstream returned HTTP " + response.statusCode());
                    continue;
                }
                recordLog(traceId, tenantId, pluginId, model, null, null, elapsed(startNanos),
                        STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
                return jsonResponse(response.statusCode(), objectMapper.readTree(response.body()));
            } catch (IOException | InterruptedException ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                lastError = ex;
                LOG.warn("Anthropic upstream {} failed: {}", model, ex.getMessage());
            }
        }
        String message = lastError == null ? "upstream model request failed" : lastError.getMessage();
        recordLog(traceId, tenantId, pluginId, primaryModel, null, null, elapsed(startNanos),
                STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
        return errorResponse(HttpStatus.BAD_GATEWAY, message);
    }

    private ResponseEntity<StreamingResponseBody> streamMessages(
            ObjectNode openAiBody, String primaryModel, String responseModel,
            String traceId, String tenantId, String pluginId, HttpServletResponse servletResponse) {
        long startNanos = System.nanoTime();
        Exception lastError = null;
        for (ModelGatewayProperties.Upstream candidate : candidateUpstreams()) {
            String model = hasText(candidate.getModel()) ? candidate.getModel() : primaryModel;
            ObjectNode body = openAiBody.deepCopy();
            body.put("model", model);
            try {
                HttpRequest request = buildRequest(body, candidate, true);
                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() >= 500) {
                    try (InputStream ignored = response.body()) {
                        lastError = new IOException("upstream returned HTTP " + response.statusCode());
                    }
                    continue;
                }
                if (!isSuccess(response.statusCode())) {
                    try (InputStream errorStream = response.body()) {
                        String errorText = new String(errorStream.readAllBytes(), StandardCharsets.UTF_8);
                        recordLog(traceId, tenantId, pluginId, model, null, null, elapsed(startNanos),
                                STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
                        return jsonStreamResponse(response.statusCode(), errorText);
                    }
                }
                String messageId = "msg_" + UUID.randomUUID().toString().replace("-", "");
                StreamingResponseBody streamBody = outputStream -> relayAnthropicStream(
                        response.body(), outputStream, messageId, responseModel, model, traceId, tenantId, pluginId,
                        startNanos);
                servletResponse.setHeader("X-Accel-Buffering", "no");
                return ResponseEntity.ok()
                        .contentType(MediaType.TEXT_EVENT_STREAM)
                        .cacheControl(CacheControl.noCache())
                        .body(streamBody);
            } catch (HttpTimeoutException ex) {
                lastError = ex;
                LOG.warn("Anthropic upstream {} timeout: {}", model, ex.getMessage());
            } catch (IOException | InterruptedException ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                lastError = ex;
                LOG.warn("Anthropic upstream {} failed: {}", model, ex.getMessage());
            }
        }
        String message = lastError == null ? "upstream model request failed" : lastError.getMessage();
        recordLog(traceId, tenantId, pluginId, primaryModel, null, null, elapsed(startNanos),
                STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
        return errorResponse(HttpStatus.BAD_GATEWAY, message);
    }

    private void relayAnthropicStream(
            InputStream inputStream, OutputStream outputStream, String messageId, String responseModel,
            String model, String traceId, String tenantId, String pluginId, long startNanos) {
        Integer promptTokens = null;
        Integer completionTokens = null;
        String finishReason = "end_turn";
        boolean success = true;
        try (InputStream in = inputStream) {
            writeSse(outputStream, "message_start", anthropicMessageStart(messageId, responseModel));
            writeSse(outputStream, "content_block_start", mapOf(
                    "type", "content_block_start", "index", 0,
                    "content_block", mapOf("type", "text", "text", "")));
            ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                for (int index = 0; index < read; index++) {
                    byte current = buffer[index];
                    if (current == '\n') {
                        String line = lineBuffer.toString(StandardCharsets.UTF_8).trim();
                        lineBuffer.reset();
                        if (!line.startsWith("data:")) {
                            continue;
                        }
                        String payload = line.substring(5).trim();
                        if (payload.isEmpty() || "[DONE]".equals(payload)) {
                            continue;
                        }
                        JsonNode chunk;
                        try {
                            chunk = objectMapper.readTree(payload);
                        } catch (Exception ex) {
                            continue;
                        }
                        JsonNode usage = chunk.path("usage");
                        if (usage.isObject()) {
                            if (usage.hasNonNull("prompt_tokens")) {
                                promptTokens = usage.get("prompt_tokens").asInt();
                            }
                            if (usage.hasNonNull("completion_tokens")) {
                                completionTokens = usage.get("completion_tokens").asInt();
                            }
                        }
                        JsonNode choice = chunk.path("choices").path(0);
                        JsonNode delta = choice.path("delta").path("content");
                        if (delta.isTextual() && !delta.asText().isEmpty()) {
                            writeSse(outputStream, "content_block_delta", mapOf(
                                    "type", "content_block_delta", "index", 0,
                                    "delta", mapOf("type", "text_delta", "text", delta.asText())));
                        }
                        if (choice.hasNonNull("finish_reason")) {
                            finishReason = mapStopReason(choice.get("finish_reason").asText());
                        }
                    } else if (current != '\r') {
                        lineBuffer.write(current);
                    }
                }
            }
            writeSse(outputStream, "content_block_stop", mapOf("type", "content_block_stop", "index", 0));
            Map<String, Object> deltaMap = new LinkedHashMap<>();
            deltaMap.put("type", "message_delta");
            deltaMap.put("delta", mapOf("stop_reason", finishReason, "stop_sequence", null));
            deltaMap.put("usage", mapOf("output_tokens", completionTokens == null ? 0 : completionTokens));
            writeSse(outputStream, "message_delta", deltaMap);
            writeSse(outputStream, "message_stop", mapOf("type", "message_stop"));
        } catch (IOException ex) {
            success = false;
            LOG.warn("Anthropic stream interrupted traceId={} model={}: {}", traceId, model, ex.getMessage());
            writeSseQuietly(outputStream, "error", mapOf("type", "error",
                    "error", mapOf("type", "api_error", "message", "upstream stream interrupted")));
        } finally {
            recordLog(traceId, tenantId, pluginId, model, promptTokens, completionTokens,
                    elapsed(startNanos), success ? STATUS_SUCCESS : STATUS_ERROR,
                    success ? null : NexusErrorCode.MODEL_ERROR.code());
        }
    }

    private Map<String, Object> anthropicMessageStart(String messageId, String responseModel) {
        return mapOf("type", "message_start", "message", mapOf(
                "id", messageId, "type", "message", "role", "assistant", "model", responseModel,
                "content", List.of(), "stop_reason", null, "stop_sequence", null,
                "usage", mapOf("input_tokens", 0, "output_tokens", 0)));
    }

    private ObjectNode buildAnthropicMessage(
            String responseModel, String content, JsonNode openAiNode, Integer promptTokens, Integer completionTokens) {
        ObjectNode result = objectMapper.createObjectNode();
        result.put("id", "msg_" + UUID.randomUUID().toString().replace("-", ""));
        result.put("type", "message");
        result.put("role", "assistant");
        result.put("model", responseModel);
        ArrayNode contentArray = result.putArray("content");
        ObjectNode block = contentArray.addObject();
        block.put("type", "text");
        block.put("text", content);
        String finishReason = openAiNode.path("choices").path(0).path("finish_reason").asText("stop");
        result.put("stop_reason", mapStopReason(finishReason));
        result.putNull("stop_sequence");
        ObjectNode usage = result.putObject("usage");
        usage.put("input_tokens", promptTokens == null ? 0 : promptTokens);
        usage.put("output_tokens", completionTokens == null ? 0 : completionTokens);
        return result;
    }

    private ObjectNode toOpenAiRequest(JsonNode anthropicBody, String primaryModel) {
        ObjectNode openAi = objectMapper.createObjectNode();
        openAi.put("model", primaryModel);
        ArrayNode messages = openAi.putArray("messages");
        String system = extractText(anthropicBody.get("system"));
        if (hasText(system)) {
            ObjectNode systemMessage = messages.addObject();
            systemMessage.put("role", "system");
            systemMessage.put("content", system);
        }
        JsonNode inputMessages = anthropicBody.path("messages");
        if (inputMessages.isArray()) {
            for (JsonNode message : inputMessages) {
                String role = message.path("role").asText("user");
                String content = extractText(message.get("content"));
                if (content == null) {
                    continue;
                }
                ObjectNode item = messages.addObject();
                item.put("role", role);
                item.put("content", content);
            }
        }
        if (anthropicBody.hasNonNull("max_tokens")) {
            openAi.set("max_tokens", anthropicBody.get("max_tokens"));
        }
        if (anthropicBody.hasNonNull("temperature")) {
            openAi.set("temperature", anthropicBody.get("temperature"));
        }
        if (anthropicBody.hasNonNull("top_p")) {
            openAi.set("top_p", anthropicBody.get("top_p"));
        }
        if (anthropicBody.has("stop_sequences")) {
            openAi.set("stop", anthropicBody.get("stop_sequences"));
        }
        openAi.put("stream", anthropicBody.path("stream").asBoolean(false));
        return openAi;
    }

    private String extractText(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isArray()) {
            StringBuilder builder = new StringBuilder();
            for (JsonNode block : node) {
                if (block.isTextual()) {
                    builder.append(block.asText());
                } else if ("text".equals(block.path("type").asText())) {
                    builder.append(block.path("text").asText(""));
                }
            }
            return builder.toString();
        }
        if (node.isObject() && "text".equals(node.path("type").asText())) {
            return node.path("text").asText("");
        }
        return null;
    }

    private String resolveModel(JsonNode requestBody) {
        if (hasText(properties.getUpstream().getModel())) {
            return properties.getUpstream().getModel();
        }
        String model = requestBody.path("model").asText("");
        if (!hasText(model)) {
            throw new GatewayRequestException(NexusErrorCode.INVALID_ARGUMENT,
                    "model is required when upstream model is not configured");
        }
        return model;
    }

    private List<ModelGatewayProperties.Upstream> candidateUpstreams() {
        List<ModelGatewayProperties.Upstream> list = new ArrayList<>();
        if (hasText(properties.getUpstream().getBaseUrl())) {
            list.add(properties.getUpstream());
        }
        if (properties.getFallback() != null && hasText(properties.getFallback().getBaseUrl())) {
            list.add(properties.getFallback());
        }
        if (list.isEmpty()) {
            throw new GatewayRequestException(NexusErrorCode.MODEL_ERROR, "upstream baseUrl is not configured");
        }
        return list;
    }

    private HttpRequest buildRequest(
            ObjectNode body, ModelGatewayProperties.Upstream upstream, boolean stream) throws IOException {
        String baseUrl = upstream.getBaseUrl();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/chat/completions"))
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .header(HttpHeaders.ACCEPT, stream ? MediaType.TEXT_EVENT_STREAM_VALUE : MediaType.APPLICATION_JSON_VALUE);
        if (hasText(upstream.getApiKey())) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + upstream.getApiKey());
        }
        if (upstream.getTimeoutSeconds() > 0) {
            builder.timeout(Duration.ofSeconds(upstream.getTimeoutSeconds()));
        }
        return builder.POST(HttpRequest.BodyPublishers.ofByteArray(objectMapper.writeValueAsBytes(body))).build();
    }

    private void writeSse(OutputStream outputStream, String event, Object data) throws IOException {
        String json = objectMapper.writeValueAsString(data);
        outputStream.write(("event: " + event + "\ndata: " + json + "\n\n").getBytes(StandardCharsets.UTF_8));
        outputStream.flush();
    }

    private void writeSseQuietly(OutputStream outputStream, String event, Object data) {
        try {
            writeSse(outputStream, event, data);
        } catch (IOException ignored) {
            LOG.debug("Unable to write Anthropic error event");
        }
    }

    private ResponseEntity<StreamingResponseBody> jsonResponse(int statusCode, Object body) {
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (IOException ex) {
            bytes = "{}".getBytes(StandardCharsets.UTF_8);
        }
        return jsonStreamResponse(statusCode, new String(bytes, StandardCharsets.UTF_8));
    }

    private ResponseEntity<StreamingResponseBody> jsonStreamResponse(int statusCode, String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.status(statusCode)
                .contentType(MediaType.APPLICATION_JSON)
                .body(outputStream -> {
                    outputStream.write(bytes);
                    outputStream.flush();
                });
    }

    private ResponseEntity<StreamingResponseBody> errorResponse(HttpStatus status, String message) {
        byte[] serialized;
        try {
            serialized = objectMapper.writeValueAsBytes(
                    new ApiErrorResponse(NexusErrorCode.MODEL_ERROR.code(), message, null));
        } catch (IOException ex) {
            serialized = "{\"code\":\"MODEL_ERROR\"}".getBytes(StandardCharsets.UTF_8);
        }
        final byte[] bytes = serialized;
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(outputStream -> {
                    outputStream.write(bytes);
                    outputStream.flush();
                });
    }

    private void recordLog(
            String traceId, String tenantId, String pluginId, String modelName,
            Integer promptTokens, Integer completionTokens, long latencyMs, String status, String errorCode) {
        callLogService.record(new ModelCallLogRecord(traceId, tenantId, pluginId, modelName,
                promptTokens, completionTokens, latencyMs, status, errorCode, null));
    }

    private Integer readToken(JsonNode node, String field) {
        JsonNode value = node.path("usage").get(field);
        return value != null && value.isNumber() ? value.asInt() : null;
    }

    private String mapStopReason(String finishReason) {
        if ("length".equals(finishReason)) {
            return "max_tokens";
        }
        if ("tool_calls".equals(finishReason)) {
            return "tool_use";
        }
        return "end_turn";
    }

    private Map<String, Object> mapOf(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index + 1 < pairs.length; index += 2) {
            map.put(String.valueOf(pairs[index]), pairs[index + 1]);
        }
        return map;
    }

    private boolean isSuccess(int statusCode) {
        return statusCode >= 200 && statusCode < 300;
    }

    private long elapsed(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}