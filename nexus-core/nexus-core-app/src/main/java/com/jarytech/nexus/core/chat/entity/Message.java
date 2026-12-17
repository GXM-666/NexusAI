package com.jarytech.nexus.core.chat.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 平台消息实体，对应表 nexus_message。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Getter
@Setter
@TableName("nexus_message")
public class Message {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;

    private String role;

    private String content;

    private String eventsJson;

    private String sqlText;

    private String resultSummary;

    private Long elapsedMs;

    private String traceId;

    private String feedback;

    private String feedbackComment;

    private LocalDateTime createdAt;
}
