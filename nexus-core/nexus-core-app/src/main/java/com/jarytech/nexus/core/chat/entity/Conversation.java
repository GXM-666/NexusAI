package com.jarytech.nexus.core.chat.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 平台会话实体，对应表 nexus_conversation。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Getter
@Setter
@TableName("nexus_conversation")
public class Conversation {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long tenantId;

    private Long userId;

    private String pluginKey;

    private String title;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
