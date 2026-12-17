package com.jarytech.nexus.modelgateway.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 模型调用日志实体，对应表 nexus_model_call_log。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Getter
@Setter
@TableName("nexus_model_call_log")
public class ModelCallLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String traceId;

    private String tenantId;

    private String pluginId;

    private String modelName;

    private Integer promptTokens;

    private Integer completionTokens;

    private Long latencyMs;

    private String status;

    private String errorCode;

    private BigDecimal costEstimate;

    private LocalDateTime createdAt;
}