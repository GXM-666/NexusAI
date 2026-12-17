package com.jarytech.nexus.common.event;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * error 事件负载：流程异常（终止事件）。
 *
 * @param code 平台统一错误码
 * @param message 错误信息
 * @param detail 原始错误详情（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorPayload(String code, String message, String detail) {

    public ErrorPayload {
        Objects.requireNonNull(code, "code must not be null");
        Objects.requireNonNull(message, "message must not be null");
    }
}