package com.jarytech.nexus.common.event;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * citation 事件负载：引用来源。
 *
 * @param docId 文档 ID（可选）
 * @param title 文档标题
 * @param chunkId 切片 ID（可选）
 * @param snippet 引用片段
 * @param score 相关度分数（可选）
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CitationPayload(
        String docId,
        String title,
        String chunkId,
        String snippet,
        Double score) {

    public CitationPayload {
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(snippet, "snippet must not be null");
    }
}