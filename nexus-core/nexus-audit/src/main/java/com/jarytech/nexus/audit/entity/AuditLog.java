package com.jarytech.nexus.audit.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 审计日志实体，对应表 nexus_audit_log。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Getter
@Setter
@TableName("nexus_audit_log")
public class AuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String tenantId;

    private String userId;

    private String action;

    private String resource;

    private String detailJson;

    private String traceId;

    private String ip;

    private LocalDateTime createdAt;
}