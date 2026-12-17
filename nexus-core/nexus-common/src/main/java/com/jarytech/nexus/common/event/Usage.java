package com.jarytech.nexus.common.event;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 模型 token 用量。
 *
 * @param promptTokens 输入 token 数（可选）
 * @param completionTokens 输出 token 数（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Usage(Integer promptTokens, Integer completionTokens) {
}