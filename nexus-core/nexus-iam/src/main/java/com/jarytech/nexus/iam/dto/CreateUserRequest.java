package com.jarytech.nexus.iam.dto;

import java.util.List;

/**
 * CreateUserRequest 传输对象。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record CreateUserRequest(
        String username,
        String password,
        String nickname,
        List<String> roleCodes) {
}
