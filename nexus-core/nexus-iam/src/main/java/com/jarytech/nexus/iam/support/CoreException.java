package com.jarytech.nexus.iam.support;

import com.jarytech.nexus.common.error.NexusErrorCode;

/**
 * 核心服务业务异常（映射为统一错误响应）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public class CoreException extends RuntimeException {

    private final NexusErrorCode errorCode;

    private final String detail;

    public CoreException(NexusErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public CoreException(NexusErrorCode errorCode, String message, String detail) {
        super(message);
        this.errorCode = errorCode;
        this.detail = detail;
    }

    public NexusErrorCode getErrorCode() {
        return errorCode;
    }

    public String getDetail() {
        return detail;
    }
}
