package com.jarytech.nexus.audit.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jarytech.nexus.audit.entity.AuditLog;

/**
 * 审计日志 Mapper。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLog> {
}