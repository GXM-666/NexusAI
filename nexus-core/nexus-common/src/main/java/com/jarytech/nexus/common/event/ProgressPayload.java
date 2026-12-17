package com.jarytech.nexus.common.event;

import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * progress 事件负载：步骤进度列表。
 *
 * @param steps 步骤列表
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProgressPayload(List<ProgressStep> steps) {

    public ProgressPayload {
        Objects.requireNonNull(steps, "steps must not be null");
        steps = List.copyOf(steps);
    }
}