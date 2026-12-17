package com.jarytech.nexus.common.event;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * done 事件负载：流程正常结束。
 *
 * @param elapsedMs 总耗时（毫秒，可选）
 * @param usage token 用量（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DonePayload(Long elapsedMs, Usage usage) {
}