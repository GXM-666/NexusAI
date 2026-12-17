package com.jarytech.nexus.common.event;

import java.util.Arrays;

/**
 * 统一对话事件协议的事件类型。
 *
 * <p>对应契约文档 docs/02-插件契约规范.md 第 3 节，SSE 帧格式为：
 * {@code event: <type>\n data: <json>\n\n}。</p>
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public enum NexusEvent {
    META("meta"),
    PROGRESS("progress"),
    TEXT("text"),
    SQL("sql"),
    TABLE("table"),
    CHART("chart"),
    CITATION("citation"),
    LOG("log"),
    DONE("done"),
    ERROR("error");

    private final String type;

    NexusEvent(String type) {
        this.type = type;
    }

    /**
     * 获取 SSE 事件名。
     *
     * @return 小写事件名
     */
    public String type() {
        return type;
    }

    /**
     * 根据 SSE 事件名解析枚举。
     *
     * @param type SSE 事件名
     * @return 事件类型
     * @throws IllegalArgumentException 当事件名不受支持时抛出
     */
    public static NexusEvent fromType(String type) {
        return Arrays.stream(values())
                .filter(item -> item.type.equals(type))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown Nexus event type: " + type));
    }

    /**
     * 判断是否为终止事件（done 或 error）。
     *
     * @return true 表示终止事件
     */
    public boolean isTerminal() {
        return this == DONE || this == ERROR;
    }
}