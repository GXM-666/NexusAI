package com.jarytech.nexus.modelgateway.controller;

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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jarytech.nexus.common.error.ApiErrorResponse;
import com.jarytech.nexus.common.error.NexusErrorCode;
import com.jarytech.nexus.modelgateway.config.ModelGatewayProperties;
import com.jarytech.nexus.modelgateway.service.ModelCallLogRecord;
import com.jarytech.nexus.modelgateway.service.ModelCallLogService;
import com.jarytech.nexus.modelgateway.support.SseUsageAccumulator;

import jakarta.servlet.http.HttpServletResponse;

/**
 * 模型网关 OpenAI 兼容入口。
 *
 * <p>提供 {@code POST /llm/v1/chat/completions}（流式/非流式透传）与 {@code GET /llm/v1/models}。
 * 单一上游路由：配置 {@code nexus.model-gateway.upstream.model} 时覆盖请求中的 model，
 * 否则透传请求中的 model。</p>
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestController
public class ModelGatewayController {

    private static final Logger LOG = LoggerFactory.getLogger(ModelGatewayController.class);

    private static final String HEADER_TRACE_ID = "X-Nexus-Trace-Id";

    private static final String HEADER_TENANT_ID = "X-Nexus-Tenant-Id";

    private static final String HEADER_PLUGIN_ID = "X-Nexus-Plugin-Id";

    private static final String STATUS_SUCCESS = "SUCCESS";

    private static final String STATUS_ERROR = "ERROR";

    private static final String SSE_ERROR_TEMPLATE =
            "data: {\"error\":{\"code\":\"MODEL_ERROR\",\"message\":\"%s\"}}\n\n";

    private final ModelGatewayProperties properties;

    private final ModelCallLogService callLogService;

    private final ObjectMapper objectMapper;

    private final HttpClient httpClient;

    /**
     * 构造控制器。
     *
     * @param properties 模型网关配置
     * @param callLogService 调用日志服务
     * @param objectMapper JSON 解析器
     * @param httpClient 上游 HttpClient
     */
    public ModelGatewayController(
            ModelGatewayProperties properties,
            ModelCallLogService callLogService,
            ObjectMapper objectMapper,
            HttpClient httpClient) {
        this.properties = properties;
        this.callLogService = callLogService;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    /**
     * OpenAI 兼容 chat completions 入口（流式/非流式）。
     *
     * @param requestBody 请求体
     * @param traceIdHeader 链路 ID（可选）
     * @param tenantId 租户 ID（可选）
     * @param pluginId 插件 ID（可选）
     * @param servletResponse Servlet 响应
     * @return 上游响应透传或统一错误
     */
    @PostMapping(path = "/llm/v1/chat/completions", produces = {MediaType.APPLICATION_JSON_VALUE,
            MediaType.TEXT_EVENT_STREAM_VALUE})
    public ResponseEntity<StreamingResponseBody> chatCompletions(
            @RequestBody JsonNode requestBody,
            @RequestHeader(value = HEADER_TRACE_ID, required = false) String traceIdHeader,
            @RequestHeader(value = HEADER_TENANT_ID, required = false) String tenantId,
            @RequestHeader(value = HEADER_PLUGIN_ID, required = false) String pluginId,
            HttpServletResponse servletResponse) {
        if (!requestBody.isObject()) {
            throw new GatewayRequestException(NexusErrorCode.INVALID_ARGUMENT, "request body must be a JSON object");
        }
        boolean stream = requestBody.path("stream").asBoolean(false);
        String upstreamModel = resolveUpstreamModel(requestBody);
        ObjectNode upstreamBody = requestBody.deepCopy();
        upstreamBody.put("model", upstreamModel);
        if (stream && properties.isInjectStreamUsage()) {
            ensureIncludeUsage(upstreamBody);
        }

        String traceId = resolveTraceId(traceIdHeader);
        servletResponse.setHeader(HEADER_TRACE_ID, traceId);
        if (stream) {
            return streamChatCompletions(upstreamBody, upstreamModel, traceId, tenantId, pluginId, servletResponse);
        }
        return nonStreamChatCompletions(upstreamBody, upstreamModel, traceId, tenantId, pluginId);
    }

    /**
     * OpenAI 兼容模型列表。
     *
     * @return 模型列表
     */
    @GetMapping("/llm/v1/models")
    public Map<String, Object> listModels() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("object", "list");
        String configuredModel = properties.getUpstream().getModel();
        if (configuredModel == null || configuredModel.isBlank()) {
            response.put("data", List.of());
            return response;
        }
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("id", configuredModel);
        model.put("object", "model");
        model.put("owned_by", "nexus-model-gateway");
        response.put("data", List.of(model));
        return response;
    }

    private ResponseEntity<StreamingResponseBody> nonStreamChatCompletions(
            ObjectNode upstreamBody,
            String upstreamModel,
            String traceId,
            String tenantId,
            String pluginId) {
        long startNanos = System.nanoTime();
        String[] modelHolder = {upstreamModel};
        try {
            HttpResponse<String> upstream = sendNonStreamWithFallback(upstreamBody, upstreamModel, modelHolder);
            String usedModel = modelHolder[0];
            long latencyMs = elapsedMs(startNanos);
            if (isSuccess(upstream.statusCode())) {
                JsonNode responseNode = readJsonQuietly(upstream.body());
                Integer promptTokens = readToken(responseNode, "prompt_tokens");
                Integer completionTokens = readToken(responseNode, "completion_tokens");
                recordLog(traceId, tenantId, pluginId, usedModel, promptTokens, completionTokens,
                        latencyMs, STATUS_SUCCESS, null);
            } else {
                LOG.warn("Upstream returned non-2xx traceId={} model={} status={}",
                        traceId, usedModel, upstream.statusCode());
                recordLog(traceId, tenantId, pluginId, usedModel, null, null,
                        latencyMs, STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
            }
            return jsonStreamResponse(upstream.statusCode(), upstream.body());
        } catch (HttpTimeoutException ex) {
            LOG.warn("Upstream timeout traceId={} model={}: {}", traceId, upstreamModel, ex.getMessage());
            recordLog(traceId, tenantId, pluginId, upstreamModel, null, null,
                    elapsedMs(startNanos), STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
            return errorResponse(HttpStatus.BAD_GATEWAY, "upstream model request timed out");
        } catch (IOException ex) {
            LOG.warn("Upstream IO failure traceId={} model={}: {}", traceId, upstreamModel, ex.getMessage());
            recordLog(traceId, tenantId, pluginId, upstreamModel, null, null,
                    elapsedMs(startNanos), STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
            return errorResponse(HttpStatus.BAD_GATEWAY, "upstream model request failed: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            recordLog(traceId, tenantId, pluginId, upstreamModel, null, null,
                    elapsedMs(startNanos), STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
            return errorResponse(HttpStatus.BAD_GATEWAY, "upstream model request interrupted");
        }
    }

    private ResponseEntity<StreamingResponseBody> streamChatCompletions(
            ObjectNode upstreamBody,
            String upstreamModel,
            String traceId,
            String tenantId,
            String pluginId,
            HttpServletResponse servletResponse) {
        long startNanos = System.nanoTime();
        HttpResponse<InputStream> upstream;
        String[] modelHolder = {upstreamModel};
        try {
            upstream = sendStreamWithFallback(upstreamBody, upstreamModel, modelHolder);
        } catch (HttpTimeoutException ex) {
            LOG.warn("Upstream stream timeout traceId={} model={}: {}", traceId, upstreamModel, ex.getMessage());
            recordLog(traceId, tenantId, pluginId, upstreamModel, null, null,
                    elapsedMs(startNanos), STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
            return errorResponse(HttpStatus.BAD_GATEWAY, "upstream model request timed out");
        } catch (IOException ex) {
            LOG.warn("Upstream stream IO failure traceId={} model={}: {}", traceId, upstreamModel, ex.getMessage());
            recordLog(traceId, tenantId, pluginId, upstreamModel, null, null,
                    elapsedMs(startNanos), STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
            return errorResponse(HttpStatus.BAD_GATEWAY, "upstream model request failed: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            recordLog(traceId, tenantId, pluginId, upstreamModel, null, null,
                    elapsedMs(startNanos), STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
            return errorResponse(HttpStatus.BAD_GATEWAY, "upstream model request interrupted");
        }

        String usedModel = modelHolder[0];
        if (!isSuccess(upstream.statusCode())) {
            try (InputStream errorBody = upstream.body()) {
                String errorText = new String(errorBody.readAllBytes(), StandardCharsets.UTF_8);
                LOG.warn("Upstream stream returned non-2xx traceId={} model={} status={}",
                        traceId, usedModel, upstream.statusCode());
                recordLog(traceId, tenantId, pluginId, usedModel, null, null,
                        elapsedMs(startNanos), STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
                return jsonStreamResponse(upstream.statusCode(), errorText);
            } catch (IOException ex) {
                LOG.warn("Failed reading upstream error body traceId={}: {}", traceId, ex.getMessage());
                recordLog(traceId, tenantId, pluginId, usedModel, null, null,
                        elapsedMs(startNanos), STATUS_ERROR, NexusErrorCode.MODEL_ERROR.code());
                return errorResponse(HttpStatus.BAD_GATEWAY, "upstream model request failed");
            }
        }

        StreamingResponseBody streamBody = outputStream -> pipeUpstreamStream(
                upstream.body(), outputStream, startNanos, traceId, tenantId, pluginId, usedModel);
        servletResponse.setHeader("X-Accel-Buffering", "no");
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .cacheControl(CacheControl.noCache())
                .body(streamBody);
    }

    private void pipeUpstreamStream(
            InputStream upstreamBody,
            OutputStream outputStream,
            long startNanos,
            String traceId,
            String tenantId,
            String pluginId,
            String upstreamModel) {
        SseUsageAccumulator usageAccumulator = new SseUsageAccumulator(objectMapper);
        boolean success = true;
        try (InputStream inputStream = upstreamBody) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                usageAccumulator.feed(buffer, 0, read);
                outputStream.write(buffer, 0, read);
                outputStream.flush();
            }
            usageAccumulator.finish();
        } catch (IOException ex) {
            success = false;
            LOG.warn("Upstream stream interrupted traceId={} model={}: {}", traceId, upstreamModel, ex.getMessage());
            writeStreamError(outputStream, "upstream stream interrupted");
        } finally {
            recordLog(traceId, tenantId, pluginId, upstreamModel,
                    usageAccumulator.getPromptTokens(), usageAccumulator.getCompletionTokens(),
                    elapsedMs(startNanos), success ? STATUS_SUCCESS : STATUS_ERROR,
                    success ? null : NexusErrorCode.MODEL_ERROR.code());
        }
    }

    private void writeStreamError(OutputStream outputStream, String message) {
        try {
            String payload = String.format(SSE_ERROR_TEMPLATE, message.replace("\"", "'"));
            outputStream.write(payload.getBytes(StandardCharsets.UTF_8));
            outputStream.flush();
        } catch (IOException ignored) {
            LOG.debug("Unable to write stream error to client");
        }
    }

    private ArrayList<ModelGatewayProperties.Upstream> candidateUpstreams() {
        ArrayList<ModelGatewayProperties.Upstream> list = new ArrayList<>();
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

    private HttpResponse<String> sendNonStreamWithFallback(
            ObjectNode baseBody, String primaryModel, String[] modelHolder)
            throws IOException, InterruptedException {
        Exception lastError = null;
        ArrayList<ModelGatewayProperties.Upstream> candidates = candidateUpstreams();
        for (int index = 0; index < candidates.size(); index++) {
            ModelGatewayProperties.Upstream candidate = candidates.get(index);
            boolean lastCandidate = index == candidates.size() - 1;
            String model = hasText(candidate.getModel()) ? candidate.getModel() : primaryModel;
            modelHolder[0] = model;
            ObjectNode body = baseBody.deepCopy();
            body.put("model", model);
            try {
                HttpResponse<String> response = httpClient.send(
                        buildUpstreamRequest(body, candidate), HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() >= 500 && !lastCandidate) {
                    LOG.warn("Upstream {} returned {}; trying fallback", model, response.statusCode());
                    continue;
                }
                return response;
            } catch (IOException ex) {
                lastError = ex;
                if (lastCandidate) {
                    throw ex;
                }
                LOG.warn("Upstream {} failed ({}); trying fallback", model, ex.getMessage());
            }
        }
        throw new IOException("all upstreams failed", lastError);
    }

    private HttpResponse<InputStream> sendStreamWithFallback(
            ObjectNode baseBody, String primaryModel, String[] modelHolder)
            throws IOException, InterruptedException {
        Exception lastError = null;
        ArrayList<ModelGatewayProperties.Upstream> candidates = candidateUpstreams();
        for (int index = 0; index < candidates.size(); index++) {
            ModelGatewayProperties.Upstream candidate = candidates.get(index);
            boolean lastCandidate = index == candidates.size() - 1;
            String model = hasText(candidate.getModel()) ? candidate.getModel() : primaryModel;
            modelHolder[0] = model;
            ObjectNode body = baseBody.deepCopy();
            body.put("model", model);
            try {
                HttpResponse<InputStream> response = httpClient.send(
                        buildUpstreamRequest(body, candidate), HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() >= 500 && !lastCandidate) {
                    try (InputStream ignored = response.body()) {
                        LOG.warn("Upstream {} returned {}; trying fallback", model, response.statusCode());
                    }
                    continue;
                }
                return response;
            } catch (IOException ex) {
                lastError = ex;
                if (lastCandidate) {
                    throw ex;
                }
                LOG.warn("Upstream {} failed ({}); trying fallback", model, ex.getMessage());
            }
        }
        throw new IOException("all upstreams failed", lastError);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private HttpRequest buildUpstreamRequest(ObjectNode upstreamBody, ModelGatewayProperties.Upstream upstream) {
        String baseUrl = upstream.getBaseUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new GatewayRequestException(NexusErrorCode.MODEL_ERROR, "upstream baseUrl is not configured");
        }
        String normalizedBaseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(normalizedBaseUrl + "/chat/completions"))
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE + "," + MediaType.APPLICATION_JSON_VALUE);
        if (upstream.getApiKey() != null && !upstream.getApiKey().isBlank()) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + upstream.getApiKey());
        }
        if (upstream.getTimeoutSeconds() > 0) {
            builder.timeout(Duration.ofSeconds(upstream.getTimeoutSeconds()));
        }
        try {
            byte[] bodyBytes = objectMapper.writeValueAsBytes(upstreamBody);
            return builder.POST(HttpRequest.BodyPublishers.ofByteArray(bodyBytes)).build();
        } catch (IOException ex) {
            throw new GatewayRequestException(NexusErrorCode.INVALID_ARGUMENT,
                    "failed to serialize request body", ex.getMessage());
        }
    }

    private String resolveUpstreamModel(JsonNode requestBody) {
        String configuredModel = properties.getUpstream().getModel();
        if (configuredModel != null && !configuredModel.isBlank()) {
            return configuredModel;
        }
        JsonNode modelNode = requestBody.get("model");
        if (modelNode == null || !modelNode.isTextual() || modelNode.asText().isBlank()) {
            throw new GatewayRequestException(NexusErrorCode.INVALID_ARGUMENT,
                    "model is required when upstream model is not configured");
        }
        return modelNode.asText();
    }

    private void ensureIncludeUsage(ObjectNode upstreamBody) {
        JsonNode existing = upstreamBody.get("stream_options");
        ObjectNode streamOptions;
        if (existing != null && existing.isObject()) {
            streamOptions = (ObjectNode) existing;
        } else {
            streamOptions = objectMapper.createObjectNode();
            upstreamBody.set("stream_options", streamOptions);
        }
        streamOptions.put("include_usage", true);
    }

    private JsonNode readJsonQuietly(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (Exception ex) {
            LOG.debug("Upstream response is not valid JSON: {}", ex.getMessage());
            return objectMapper.createObjectNode();
        }
    }

    private Integer readToken(JsonNode responseNode, String field) {
        JsonNode usage = responseNode.path("usage");
        if (!usage.isObject()) {
            return null;
        }
        JsonNode value = usage.get(field);
        return value != null && value.isNumber() ? value.asInt() : null;
    }

    private ResponseEntity<StreamingResponseBody> jsonStreamResponse(int statusCode, String body) {
        byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        StreamingResponseBody streamBody = outputStream -> {
            outputStream.write(bytes);
            outputStream.flush();
        };
        return ResponseEntity.status(statusCode)
                .contentType(MediaType.APPLICATION_JSON)
                .body(streamBody);
    }

    private ResponseEntity<StreamingResponseBody> errorResponse(HttpStatus status, String message) {
        ApiErrorResponse errorBody = new ApiErrorResponse(NexusErrorCode.MODEL_ERROR.code(), message, null);
        byte[] serialized;
        try {
            serialized = objectMapper.writeValueAsBytes(errorBody);
        } catch (IOException ex) {
            serialized = "{\"code\":\"MODEL_ERROR\"}".getBytes(StandardCharsets.UTF_8);
        }
        final byte[] bytes = serialized;
        StreamingResponseBody streamBody = outputStream -> {
            outputStream.write(bytes);
            outputStream.flush();
        };
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(streamBody);
    }

    private void recordLog(
            String traceId,
            String tenantId,
            String pluginId,
            String modelName,
            Integer promptTokens,
            Integer completionTokens,
            long latencyMs,
            String status,
            String errorCode) {
        callLogService.record(new ModelCallLogRecord(
                traceId, tenantId, pluginId, modelName, promptTokens, completionTokens,
                latencyMs, status, errorCode, null));
    }

    private String resolveTraceId(String traceIdHeader) {
        if (traceIdHeader != null && !traceIdHeader.isBlank()) {
            return traceIdHeader;
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    private long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private boolean isSuccess(int statusCode) {
        return statusCode >= 200 && statusCode < 300;
    }
}