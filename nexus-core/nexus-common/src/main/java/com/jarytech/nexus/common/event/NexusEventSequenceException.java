package com.jarytech.nexus.common.event;

/**
 * 事件流违反协议顺序约束时抛出。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public class NexusEventSequenceException extends IllegalArgumentException {

    /**
     * 构造异常。
     *
     * @param message 约束说明
     */
    public NexusEventSequenceException(String message) {
        super(message);
    }
}