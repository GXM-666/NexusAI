package com.jarytech.nexus.iam.dto;

import java.util.List;

/**
 * UserView 传输对象。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record UserView(
        long id,
        String username,
        String nickname,
        long tenantId,
        List<String> roles,
        List<String> permissions) {
}
