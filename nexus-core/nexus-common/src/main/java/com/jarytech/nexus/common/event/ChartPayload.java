package com.jarytech.nexus.common.event;

import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * chart 事件负载：ECharts 图表配置。
 *
 * @param type 图表类型
 * @param option ECharts option
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChartPayload(String type, Map<String, Object> option) {

    public ChartPayload {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(option, "option must not be null");
    }
}