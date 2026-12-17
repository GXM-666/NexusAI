package com.jarytech.nexus.common.error;

import java.util.Arrays;

/**
 * 平台统一错误码（契约文档 docs/02-插件契约规范.md 第 6 节）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public enum NexusErrorCode {
    UNAUTHORIZED("UNAUTHORIZED", 401),
    FORBIDDEN("FORBIDDEN", 403),
    PLUGIN_NOT_FOUND("PLUGIN_NOT_FOUND", 404),
    PLUGIN_UNAVAILABLE("PLUGIN_UNAVAILABLE", 503),
    PLUGIN_TIMEOUT("PLUGIN_TIMEOUT", 504),
    PLUGIN_ERROR("PLUGIN_ERROR", 502),
    INVALID_ARGUMENT("INVALID_ARGUMENT", 400),
    MODEL_ERROR("MODEL_ERROR", 502),
    RATE_LIMITED("RATE_LIMITED", 429),
    INTERNAL_ERROR("INTERNAL_ERROR", 500);

    private final String code;
    private final int httpStatus;

    NexusErrorCode(String code, int httpStatus) {
        this.code = code;
        this.httpStatus = httpStatus;
    }

    /**
     * 获取错误码字符串。
     *
     * @return 错误码
     */
    public String code() {
        return code;
    }

    /**
     * 获取默认 HTTP 状态码。
     *
     * @return HTTP 状态码
     */
    public int httpStatus() {
        return httpStatus;
    }

    /**
     * 判断错误码字符串是否为平台统一错误码。
     *
     * @param code 错误码字符串
     * @return true 表示合法
     */
    public static boolean isValidCode(String code) {
        return Arrays.stream(values()).anyMatch(item -> item.code.equals(code));
    }

    /**
     * 根据错误码字符串解析枚举。
     *
     * @param code 错误码字符串
     * @return 错误码枚举
     * @throws IllegalArgumentException 当错误码不受支持时抛出
     */
    public static NexusErrorCode fromCode(String code) {
        return Arrays.stream(values())
                .filter(item -> item.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown Nexus error code: " + code));
    }
}