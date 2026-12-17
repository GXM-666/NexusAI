package com.jarytech.nexus.iam.dto;

/**
 * PermissionView 传输对象。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record PermissionView(
        long id,
        String code,
        String name,
        String pluginKey) {
}
