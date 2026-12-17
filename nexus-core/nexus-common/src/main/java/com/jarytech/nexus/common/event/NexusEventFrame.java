package com.jarytech.nexus.common.event;

import java.util.Objects;

/**
 * 一帧已解码的统一协议事件。
 *
 * @param event 事件类型
 * @param data 已反序列化的负载对象
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record NexusEventFrame(NexusEvent event, Object data) {

    public NexusEventFrame {
        Objects.requireNonNull(event, "event must not be null");
        Objects.requireNonNull(data, "data must not be null");
    }
}