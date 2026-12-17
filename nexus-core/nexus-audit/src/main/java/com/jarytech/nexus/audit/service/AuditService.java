package com.jarytech.nexus.audit.service;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarytech.nexus.audit.entity.AuditLog;
import com.jarytech.nexus.audit.mapper.AuditLogMapper;

/**
 * 审计日志写入与查询服务。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Service
public class AuditService {

    private static final Logger LOG = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogMapper auditLogMapper;

    private final ObjectMapper objectMapper;

    /**
     * 构造审计服务。
     *
     * @param auditLogMapper 审计 Mapper
     * @param objectMapper JSON 序列化器
     */
    public AuditService(AuditLogMapper auditLogMapper, ObjectMapper objectMapper) {
        this.auditLogMapper = auditLogMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 写入审计日志。失败仅记录应用日志，不影响主流程。
     *
     * @param tenantId 租户 ID（字符串）
     * @param userId 用户 ID（字符串）
     * @param action 动作
     * @param resource 资源
     * @param detail 详情对象（可空）
     * @param traceId 链路 ID
     * @param ip 来源 IP
     */
    public void record(
            String tenantId, String userId, String action, String resource,
            Object detail, String traceId, String ip) {
        try {
            AuditLog entity = new AuditLog();
            entity.setTenantId(tenantId);
            entity.setUserId(userId);
            entity.setAction(action);
            entity.setResource(resource);
            entity.setDetailJson(detail == null ? null : objectMapper.writeValueAsString(detail));
            entity.setTraceId(traceId);
            entity.setIp(ip);
            entity.setCreatedAt(LocalDateTime.now());
            auditLogMapper.insert(entity);
        } catch (Exception ex) {
            LOG.error("Failed to persist audit log action={} resource={} traceId={}",
                    action, resource, traceId, ex);
        }
    }

    /**
     * 按条件查询审计日志（倒序，最多 limit 条）。
     *
     * @param traceId 链路 ID（可选）
     * @param action 动作（可选）
     * @param tenantId 租户 ID（可选）
     * @param limit 最大条数（1-500）
     * @return 审计日志列表
     */
    public List<AuditLog> query(String traceId, String action, String tenantId, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 500);
        LambdaQueryWrapper<AuditLog> wrapper = new LambdaQueryWrapper<>();
        if (traceId != null && !traceId.isBlank()) {
            wrapper.eq(AuditLog::getTraceId, traceId);
        }
        if (action != null && !action.isBlank()) {
            wrapper.eq(AuditLog::getAction, action);
        }
        if (tenantId != null && !tenantId.isBlank()) {
            wrapper.eq(AuditLog::getTenantId, tenantId);
        }
        wrapper.orderByDesc(AuditLog::getId).last("LIMIT " + safeLimit);
        return auditLogMapper.selectList(wrapper);
    }
}