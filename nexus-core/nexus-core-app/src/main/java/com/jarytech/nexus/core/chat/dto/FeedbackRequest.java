package com.jarytech.nexus.core.chat.dto;

/**
 * 消息反馈请求。
 *
 * @param feedback up / down
 * @param comment 反馈说明（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record FeedbackRequest(String feedback, String comment) {
}
