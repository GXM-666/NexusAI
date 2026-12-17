package com.jarytech.nexus.common.event;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * text 事件负载：答案增量文本。
 *
 * @param delta 增量文本
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TextPayload(String delta) {

    public TextPayload {
        Objects.requireNonNull(delta, "delta must not be null");
    }
}