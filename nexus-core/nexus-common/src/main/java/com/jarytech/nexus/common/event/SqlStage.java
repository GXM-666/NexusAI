package com.jarytech.nexus.common.event;

import java.util.Arrays;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * SQL 生成阶段。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public enum SqlStage {
    GENERATE("generate"),
    CORRECT("correct");

    private final String value;

    SqlStage(String value) {
        this.value = value;
    }

    /**
     * 获取协议取值。
     *
     * @return generate / correct
     */
    @JsonValue
    public String value() {
        return value;
    }

    /**
     * 从协议取值反序列化。
     *
     * @param value 协议取值
     * @return 阶段枚举
     */
    @JsonCreator
    public static SqlStage fromValue(String value) {
        return Arrays.stream(values())
                .filter(item -> item.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown sql stage: " + value));
    }
}