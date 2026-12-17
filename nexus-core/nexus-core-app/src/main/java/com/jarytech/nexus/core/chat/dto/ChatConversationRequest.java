package com.jarytech.nexus.core.chat.dto;

/**
 * 创建会话请求。
 *
 * @param pluginId 插件 ID（可选）
 * @param title 会话标题（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record ChatConversationRequest(String pluginId, String title) {
}
