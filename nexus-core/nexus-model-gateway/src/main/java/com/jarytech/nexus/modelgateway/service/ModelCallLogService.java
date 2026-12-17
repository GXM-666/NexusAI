package com.jarytech.nexus.modelgateway.service;

import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.jarytech.nexus.modelgateway.entity.ModelCallLog;
import com.jarytech.nexus.modelgateway.mapper.ModelCallLogMapper;

/**
 * 模型调用日志持久化服务。写入失败只记录日志，不影响主流程响应。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Service
public class ModelCallLogService {

    private static final Logger LOG = LoggerFactory.getLogger(ModelCallLogService.class);

    private final ModelCallLogMapper modelCallLogMapper;

    /**
     * 构造服务。
     *
     * @param modelCallLogMapper 调用日志 Mapper
     */
    public ModelCallLogService(ModelCallLogMapper modelCallLogMapper) {
        this.modelCallLogMapper = modelCallLogMapper;
    }

    /**
     * 写入一条模型调用日志。
     *
     * @param record 日志参数
     */
    public void record(ModelCallLogRecord record) {
        try {
            ModelCallLog entity = new ModelCallLog();
            entity.setTraceId(record.traceId());
            entity.setTenantId(record.tenantId());
            entity.setPluginId(record.pluginId());
            entity.setModelName(record.modelName());
            entity.setPromptTokens(record.promptTokens());
            entity.setCompletionTokens(record.completionTokens());
            entity.setLatencyMs(record.latencyMs());
            entity.setStatus(record.status());
            entity.setErrorCode(record.errorCode());
            entity.setCostEstimate(record.costEstimate());
            entity.setCreatedAt(LocalDateTime.now());
            modelCallLogMapper.insert(entity);
            LOG.info("Model call logged traceId={} model={} status={} promptTokens={} completionTokens={} latencyMs={}",
                    record.traceId(), record.modelName(), record.status(), record.promptTokens(),
                    record.completionTokens(), record.latencyMs());
        } catch (Exception ex) {
            LOG.error("Failed to persist model call log traceId={} model={}",
                    record.traceId(), record.modelName(), ex);
        }
    }
}