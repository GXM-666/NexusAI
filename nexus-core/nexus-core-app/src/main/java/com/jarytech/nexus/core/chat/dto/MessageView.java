package com.jarytech.nexus.core.chat.dto;

import java.time.LocalDateTime;

/**
 * 消息视图（事件与结果摘要为已解析 JSON）。
 *
 * @param id 消息 ID
 * @param role 角色
 * @param content 答案文本
 * @param events 统一事件流
 * @param resultSummary 结果摘要
 * @param sqlText SQL
 * @param elapsedMs 耗时
 * @param traceId 链路 ID
 * @param feedback 反馈
 * @param createdAt 创建时间
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record MessageView(
        Long id,
        String role,
        String content,
        Object events,
        Object resultSummary,
        String sqlText,
        Long elapsedMs,
        String traceId,
        String feedback,
        LocalDateTime createdAt) {
}
