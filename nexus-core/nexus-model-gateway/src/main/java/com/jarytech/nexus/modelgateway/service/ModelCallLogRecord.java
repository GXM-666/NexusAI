package com.jarytech.nexus.modelgateway.service;

import java.math.BigDecimal;

/**
 * 一次模型调用日志的写入参数。
 *
 * @param traceId 全链路 traceId
 * @param tenantId 租户 ID
 * @param pluginId 插件 ID
 * @param modelName 上游模型名
 * @param promptTokens 输入 token 数（可为空）
 * @param completionTokens 输出 token 数（可为空）
 * @param latencyMs 耗时（毫秒）
 * @param status SUCCESS / ERROR
 * @param errorCode 统一错误码（失败时）
 * @param costEstimate 估算成本（P0 可为空）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record ModelCallLogRecord(
        String traceId,
        String tenantId,
        String pluginId,
        String modelName,
        Integer promptTokens,
        Integer completionTokens,
        Long latencyMs,
        String status,
        String errorCode,
        BigDecimal costEstimate) {
}