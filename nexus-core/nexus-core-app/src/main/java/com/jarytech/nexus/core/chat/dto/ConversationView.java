package com.jarytech.nexus.core.chat.dto;

import java.time.LocalDateTime;

/**
 * 会话视图。
 *
 * @param id 会话 ID
 * @param pluginId 插件 ID
 * @param title 标题
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record ConversationView(
        Long id,
        String pluginId,
        String title,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
