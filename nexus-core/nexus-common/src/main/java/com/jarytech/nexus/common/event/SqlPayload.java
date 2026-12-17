package com.jarytech.nexus.common.event;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * sql 事件负载：生成的 SQL 及阶段。
 *
 * @param sql SQL 文本
 * @param stage 生成阶段
 * @param dialect SQL 方言（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SqlPayload(String sql, SqlStage stage, String dialect) {

    public SqlPayload {
        Objects.requireNonNull(sql, "sql must not be null");
        Objects.requireNonNull(stage, "stage must not be null");
    }
}