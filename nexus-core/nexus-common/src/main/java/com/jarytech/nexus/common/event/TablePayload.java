package com.jarytech.nexus.common.event;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * table 事件负载：SQL 执行结果表格。
 *
 * @param columns 列名列表
 * @param rows 行数据
 * @param total 总行数（可选）
 * @param truncated 是否截断（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TablePayload(
        List<String> columns,
        List<Map<String, Object>> rows,
        Integer total,
        Boolean truncated) {

    public TablePayload {
        Objects.requireNonNull(columns, "columns must not be null");
        Objects.requireNonNull(rows, "rows must not be null");
        columns = List.copyOf(columns);
        rows = List.copyOf(rows);
    }
}