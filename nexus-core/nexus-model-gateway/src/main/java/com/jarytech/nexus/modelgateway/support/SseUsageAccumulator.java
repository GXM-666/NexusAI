package com.jarytech.nexus.modelgateway.support;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 流式响应解析器：从 OpenAI 兼容 SSE 的 data 行中累计 usage。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public class SseUsageAccumulator {

    private static final Logger LOG = LoggerFactory.getLogger(SseUsageAccumulator.class);

    private static final String DATA_PREFIX = "data:";

    private static final String DONE_MARKER = "[DONE]";

    private final ObjectMapper objectMapper;

    private final ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream();

    private Integer promptTokens;

    private Integer completionTokens;

    /**
     * 构造解析器。
     *
     * @param objectMapper JSON 解析器
     */
    public SseUsageAccumulator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 喂入原始字节块（按换行切分，避免多字节字符跨块损坏）。
     *
     * @param bytes 字节数组
     * @param offset 起始偏移
     * @param length 长度
     */
    public void feed(byte[] bytes, int offset, int length) {
        for (int index = offset; index < offset + length; index++) {
            byte current = bytes[index];
            if (current == '\n') {
                processLine(lineBuffer.toString(StandardCharsets.UTF_8));
                lineBuffer.reset();
            } else {
                lineBuffer.write(current);
            }
        }
    }

    /**
     * 处理流结束时残留的行。
     */
    public void finish() {
        if (lineBuffer.size() > 0) {
            processLine(lineBuffer.toString(StandardCharsets.UTF_8));
            lineBuffer.reset();
        }
    }

    /**
     * 处理单行文本（便于单元测试）。
     *
     * @param line SSE 行
     */
    public void processLine(String line) {
        if (line == null) {
            return;
        }
        String trimmed = line.trim();
        if (!trimmed.startsWith(DATA_PREFIX)) {
            return;
        }
        String payload = trimmed.substring(DATA_PREFIX.length()).trim();
        if (payload.isEmpty() || DONE_MARKER.equals(payload)) {
            return;
        }
        try {
            JsonNode node = objectMapper.readTree(payload);
            JsonNode usageNode = node.path("usage");
            if (!usageNode.isObject() || usageNode.isEmpty()) {
                return;
            }
            if (usageNode.hasNonNull("prompt_tokens")) {
                promptTokens = usageNode.get("prompt_tokens").asInt();
            }
            if (usageNode.hasNonNull("completion_tokens")) {
                completionTokens = usageNode.get("completion_tokens").asInt();
            }
        } catch (Exception ex) {
            LOG.debug("Ignoring non-JSON SSE data line: {}", ex.getMessage());
        }
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }
}