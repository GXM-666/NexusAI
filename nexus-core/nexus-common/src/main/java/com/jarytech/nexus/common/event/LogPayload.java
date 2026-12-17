package com.jarytech.nexus.common.event;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * log 事件负载：执行明细日志。
 *
 * @param title 日志标题
 * @param detail 日志详情（可选）
 * @param node 所属节点（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LogPayload(String title, String detail, String node) {

    public LogPayload {
        Objects.requireNonNull(title, "title must not be null");
    }
}