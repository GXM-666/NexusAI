package com.jarytech.nexus.common.event;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * meta 事件负载：流开始必发，标识消息、会话、插件与链路。
 *
 * @param messageId 消息 ID
 * @param sessionId 平台会话 ID
 * @param pluginId 插件 ID
 * @param traceId 全链路 traceId
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MetaPayload(String messageId, String sessionId, String pluginId, String traceId) {

    public MetaPayload {
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(pluginId, "pluginId must not be null");
        Objects.requireNonNull(traceId, "traceId must not be null");
    }
}