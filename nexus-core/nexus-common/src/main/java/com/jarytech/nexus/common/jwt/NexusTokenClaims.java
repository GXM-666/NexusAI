package com.jarytech.nexus.common.jwt;

/**
 * 解析后的 JWT 声明。
 *
 * @param userId 用户 ID
 * @param tenantId 租户 ID
 * @param username 登录名
 * @param tokenType access / refresh
 * @param expiresAtEpochSeconds 过期时间（秒）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record NexusTokenClaims(
        long userId,
        long tenantId,
        String username,
        String tokenType,
        long expiresAtEpochSeconds) {

    public static final String TYPE_ACCESS = "access";

    public static final String TYPE_REFRESH = "refresh";
}