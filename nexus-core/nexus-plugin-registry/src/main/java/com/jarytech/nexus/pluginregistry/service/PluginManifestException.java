package com.jarytech.nexus.pluginregistry.service;

/**
 * manifest 解析或校验失败异常。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public class PluginManifestException extends RuntimeException {

    /**
     * 构造异常。
     *
     * @param message 错误信息
     */
    public PluginManifestException(String message) {
        super(message);
    }

    /**
     * 构造异常。
     *
     * @param message 错误信息
     * @param cause 根因
     */
    public PluginManifestException(String message, Throwable cause) {
        super(message, cause);
    }
}