package com.jarytech.nexus.common.jwt;

/**
 * JWT 签发或校验失败异常。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public class NexusJwtException extends RuntimeException {

    /**
     * 构造异常。
     *
     * @param message 错误信息
     */
    public NexusJwtException(String message) {
        super(message);
    }

    /**
     * 构造异常。
     *
     * @param message 错误信息
     * @param cause 根因
     */
    public NexusJwtException(String message, Throwable cause) {
        super(message, cause);
    }
}