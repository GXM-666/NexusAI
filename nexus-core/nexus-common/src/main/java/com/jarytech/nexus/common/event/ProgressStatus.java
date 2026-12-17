package com.jarytech.nexus.common.event;

import java.util.Arrays;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 步骤进度状态（协议取值为小写）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public enum ProgressStatus {
    RUNNING("running"),
    SUCCESS("success"),
    ERROR("error");

    private final String value;

    ProgressStatus(String value) {
        this.value = value;
    }

    /**
     * 获取协议取值。
     *
     * @return running / success / error
     */
    @JsonValue
    public String value() {
        return value;
    }

    /**
     * 从协议取值反序列化。
     *
     * @param value 协议取值
     * @return 状态枚举
     */
    @JsonCreator
    public static ProgressStatus fromValue(String value) {
        return Arrays.stream(values())
                .filter(item -> item.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown progress status: " + value));
    }
}