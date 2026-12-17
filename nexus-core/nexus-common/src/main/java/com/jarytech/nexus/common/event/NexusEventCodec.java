package com.jarytech.nexus.common.event;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarytech.nexus.common.error.NexusErrorCode;

/**
 * 统一对话事件协议的 SSE 编解码与顺序校验。
 *
 * <p>SSE 帧格式：{@code event: <type>\ndata: <json>\n\n}；以冒号开头的注释行（心跳）
 * 在解码时忽略。</p>
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public final class NexusEventCodec {

    private static final Pattern REQUIRED_PROPERTY_PATTERN =
            Pattern.compile("'([^']+)' is a required property");

    private final ObjectMapper objectMapper;

    /**
     * 构造编解码器。
     */
    public NexusEventCodec() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
    }

    /**
     * 将事件编码为 SSE 帧。
     *
     * @param event 事件类型
     * @param payload 负载对象
     * @return SSE 帧字符串
     */
    public String encode(NexusEvent event, Object payload) {
        if (event == null) {
            throw new IllegalArgumentException("event must not be null");
        }
        if (payload == null) {
            throw new IllegalArgumentException("payload must not be null");
        }
        try {
            String json = objectMapper.writeValueAsString(payload);
            return "event: " + event.type() + "\ndata: " + json + "\n\n";
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to encode payload for event " + event.type(), ex);
        }
    }

    /**
     * 解码单帧 SSE；注释帧/空帧返回 null。
     *
     * @param frame SSE 帧文本
     * @return 解码结果或 null
     */
    public NexusEventFrame decodeFrame(String frame) {
        if (frame == null) {
            return null;
        }
        String eventName = null;
        List<String> dataLines = new ArrayList<>();
        for (String rawLine : frame.replace("\r\n", "\n").replace("\r", "\n").split("\n", -1)) {
            if (rawLine.isEmpty() || rawLine.startsWith(":")) {
                continue;
            }
            int separator = rawLine.indexOf(':');
            String field = separator < 0 ? rawLine : rawLine.substring(0, separator);
            String value = separator < 0 ? "" : rawLine.substring(separator + 1);
            if (value.startsWith(" ")) {
                value = value.substring(1);
            }
            if ("event".equals(field)) {
                eventName = value;
            } else if ("data".equals(field)) {
                dataLines.add(value);
            }
        }
        if (eventName == null && dataLines.isEmpty()) {
            return null;
        }
        if (eventName == null) {
            throw new IllegalArgumentException("SSE frame is missing the event name");
        }
        if (dataLines.isEmpty()) {
            throw new IllegalArgumentException("SSE event '" + eventName + "' is missing data");
        }
        NexusEvent event = NexusEvent.fromType(eventName);
        String json = String.join("\n", dataLines);
        Object payload = decodePayload(event, json);
        return new NexusEventFrame(event, payload);
    }

    /**
     * 解码完整 SSE 文本。
     *
     * @param sseText SSE 文本
     * @return 事件帧列表（忽略注释与空块）
     */
    public List<NexusEventFrame> decodeStream(String sseText) {
        List<NexusEventFrame> frames = new ArrayList<>();
        if (sseText == null || sseText.isBlank()) {
            return frames;
        }
        String normalized = sseText.replace("\r\n", "\n").replace("\r", "\n");
        for (String block : normalized.split("\n\n", -1)) {
            if (block.isBlank()) {
                continue;
            }
            NexusEventFrame frame = decodeFrame(block);
            if (frame != null) {
                frames.add(frame);
            }
        }
        return frames;
    }

    /**
     * 校验事件流顺序约束：meta 开头且唯一，done/error 结尾且唯一，error 使用平台错误码。
     *
     * @param frames 事件帧列表
     * @throws NexusEventSequenceException 违反约束时抛出
     */
    public void validateSequence(List<NexusEventFrame> frames) {
        if (frames == null || frames.isEmpty()) {
            throw new NexusEventSequenceException(
                    "event stream is empty; must start with meta and end with done or error");
        }
        if (frames.get(0).event() != NexusEvent.META) {
            throw new NexusEventSequenceException(
                    "first event must be meta, got " + frames.get(0).event().type());
        }
        for (int index = 1; index < frames.size(); index++) {
            if (frames.get(index).event() == NexusEvent.META) {
                throw new NexusEventSequenceException("meta must appear exactly once and only as the first event");
            }
        }
        int lastIndex = frames.size() - 1;
        for (int index = 0; index <= lastIndex; index++) {
            if (frames.get(index).event().isTerminal() && index != lastIndex) {
                throw new NexusEventSequenceException(
                        "done/error is terminal: no events may follow it and only one may appear");
            }
        }
        NexusEvent lastEvent = frames.get(lastIndex).event();
        if (!lastEvent.isTerminal()) {
            throw new NexusEventSequenceException("event stream must end with done or error");
        }
        if (lastEvent == NexusEvent.ERROR) {
            ErrorPayload errorPayload = (ErrorPayload) frames.get(lastIndex).data();
            if (!NexusErrorCode.isValidCode(errorPayload.code())) {
                throw new NexusEventSequenceException(
                        "error.code must be a platform error code, got '" + errorPayload.code() + "'");
            }
        }
    }

    private Object decodePayload(NexusEvent event, String json) {
        Class<?> payloadClass = payloadClassOf(event);
        try {
            return objectMapper.readValue(json, payloadClass);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException(
                    "Invalid payload for event '" + event.type() + "': " + extractMessage(ex), ex);
        }
    }

    private Class<?> payloadClassOf(NexusEvent event) {
        return switch (event) {
            case META -> MetaPayload.class;
            case PROGRESS -> ProgressPayload.class;
            case TEXT -> TextPayload.class;
            case SQL -> SqlPayload.class;
            case TABLE -> TablePayload.class;
            case CHART -> ChartPayload.class;
            case CITATION -> CitationPayload.class;
            case LOG -> LogPayload.class;
            case DONE -> DonePayload.class;
            case ERROR -> ErrorPayload.class;
        };
    }

    private String extractMessage(JsonProcessingException ex) {
        Matcher matcher = REQUIRED_PROPERTY_PATTERN.matcher(ex.getOriginalMessage());
        return matcher.find() ? matcher.group(1) + " is a required property" : ex.getOriginalMessage();
    }
}