package com.jarytech.nexus.iam.support;

import java.util.Set;

/**
 * 当前请求的用户主体（由网关透传头解析并加载权限）。
 *
 * @param userId 用户 ID
 * @param tenantId 租户 ID
 * @param username 登录名
 * @param nickname 昵称
 * @param roles 角色编码集合
 * @param permissions 权限点编码集合
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record NexusPrincipal(
        long userId,
        long tenantId,
        String username,
        String nickname,
        Set<String> roles,
        Set<String> permissions) {

    public static final String ADMIN_ROLE = "ADMIN";

    public boolean isAdmin() {
        return roles.contains(ADMIN_ROLE);
    }

    public boolean hasPermission(String code) {
        return isAdmin() || permissions.contains(code);
    }

    public boolean hasAnyPermission(Set<String> codes) {
        if (isAdmin()) {
            return true;
        }
        return codes.stream().anyMatch(permissions::contains);
    }
}
