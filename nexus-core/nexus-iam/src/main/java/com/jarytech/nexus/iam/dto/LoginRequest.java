package com.jarytech.nexus.iam.dto;

/**
 * LoginRequest 传输对象。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record LoginRequest(
        String username,
        String password) {
}
