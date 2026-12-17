package com.jarytech.nexus.core.chat.dto;

import java.util.Map;

/**
 * 统一对话流式请求。
 *
 * @param conversationId 会话 ID（可选，缺省自动创建）
 * @param pluginId 插件 ID
 * @param query 用户问题
 * @param options 透传选项
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record ChatStreamRequest(Long conversationId, String pluginId, String query, Map<String, Object> options) {
}
