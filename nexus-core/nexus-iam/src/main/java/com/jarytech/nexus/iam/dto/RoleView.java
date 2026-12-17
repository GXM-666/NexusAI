package com.jarytech.nexus.iam.dto;

import java.util.List;

/**
 * RoleView 传输对象。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record RoleView(
        long id,
        String code,
        String name,
        String description,
        List<String> permissions) {
}
