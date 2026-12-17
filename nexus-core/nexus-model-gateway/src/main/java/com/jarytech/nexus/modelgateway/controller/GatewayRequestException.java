package com.jarytech.nexus.modelgateway.controller;

import com.jarytech.nexus.common.error.NexusErrorCode;

/**
 * 网关请求处理异常（映射为统一错误响应）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public class GatewayRequestException extends RuntimeException {

    private final NexusErrorCode errorCode;

    private final String detail;

    /**
     * 构造异常。
     *
     * @param errorCode 统一错误码
     * @param message 错误信息
     * @param detail 错误详情（可为空）
     */
    public GatewayRequestException(NexusErrorCode errorCode, String message, String detail) {
        super(message);
        this.errorCode = errorCode;
        this.detail = detail;
    }

    /**
     * 构造异常（无详情）。
     *
     * @param errorCode 统一错误码
     * @param message 错误信息
     */
    public GatewayRequestException(NexusErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public NexusErrorCode getErrorCode() {
        return errorCode;
    }

    public String getDetail() {
        return detail;
    }
}