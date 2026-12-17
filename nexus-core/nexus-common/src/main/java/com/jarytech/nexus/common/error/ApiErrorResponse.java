package com.jarytech.nexus.common.error;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 平台统一错误响应体。
 *
 * @param code 统一错误码
 * @param message 错误信息
 * @param detail 错误详情（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(String code, String message, String detail) {

    public ApiErrorResponse {
        Objects.requireNonNull(code, "code must not be null");
        Objects.requireNonNull(message, "message must not be null");
    }

    /**
     * 根据统一错误码构造响应体。
     *
     * @param errorCode 错误码枚举
     * @param message 错误信息
     * @return 错误响应体
     */
    public static ApiErrorResponse of(NexusErrorCode errorCode, String message) {
        return new ApiErrorResponse(errorCode.code(), message, null);
    }
}