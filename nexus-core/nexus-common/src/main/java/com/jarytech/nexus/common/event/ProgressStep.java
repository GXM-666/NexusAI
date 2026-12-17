package com.jarytech.nexus.common.event;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 单个进度步骤。
 *
 * @param key 步骤唯一标识
 * @param title 步骤展示名
 * @param status 步骤状态
 * @param elapsedMs 耗时（毫秒，可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProgressStep(String key, String title, ProgressStatus status, Long elapsedMs) {

    public ProgressStep {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }
}