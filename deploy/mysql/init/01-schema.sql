-- NexusAI 平台元数据库初始化脚本（P0 骨架）
-- 说明：表名与 docs/01-设计方案.md §8 保持逐字一致（sys_* / nexus_*）。

CREATE DATABASE IF NOT EXISTS nexus
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE nexus;

-- 租户
CREATE TABLE IF NOT EXISTS sys_tenant (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '租户ID',
    name VARCHAR(100) NOT NULL COMMENT '租户名称',
    status VARCHAR(20) NOT NULL DEFAULT 'ENABLED' COMMENT '状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '租户';

-- 用户
CREATE TABLE IF NOT EXISTS sys_user (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    username VARCHAR(64) NOT NULL COMMENT '登录名',
    password_hash VARCHAR(255) NOT NULL COMMENT 'BCrypt 密码哈希',
    nickname VARCHAR(100) NULL COMMENT '昵称',
    status VARCHAR(20) NOT NULL DEFAULT 'ENABLED' COMMENT '状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_tenant_username (tenant_id, username),
    KEY idx_sys_user_tenant_id (tenant_id),
    CONSTRAINT fk_sys_user_tenant_id FOREIGN KEY (tenant_id) REFERENCES sys_tenant (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '平台用户';

-- 角色
CREATE TABLE IF NOT EXISTS sys_role (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '角色ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    code VARCHAR(64) NOT NULL COMMENT '角色编码',
    name VARCHAR(100) NOT NULL COMMENT '角色名称',
    description VARCHAR(255) NULL COMMENT '描述',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_tenant_code (tenant_id, code),
    KEY idx_sys_role_tenant_id (tenant_id),
    CONSTRAINT fk_sys_role_tenant_id FOREIGN KEY (tenant_id) REFERENCES sys_tenant (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色';

-- 权限点
CREATE TABLE IF NOT EXISTS sys_permission (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '权限ID',
    code VARCHAR(128) NOT NULL COMMENT '权限点编码，如 askdata:chat',
    name VARCHAR(100) NOT NULL COMMENT '权限名称',
    plugin_key VARCHAR(64) NULL COMMENT '所属插件',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_permission_code (code),
    KEY idx_sys_permission_plugin_key (plugin_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '权限点';

-- 用户角色关联
CREATE TABLE IF NOT EXISTS sys_user_role (
    user_id BIGINT NOT NULL COMMENT '用户ID',
    role_id BIGINT NOT NULL COMMENT '角色ID',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (user_id, role_id),
    KEY idx_sys_user_role_role_id (role_id),
    CONSTRAINT fk_sys_user_role_user_id FOREIGN KEY (user_id) REFERENCES sys_user (id),
    CONSTRAINT fk_sys_user_role_role_id FOREIGN KEY (role_id) REFERENCES sys_role (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户角色关联';

-- 角色权限关联
CREATE TABLE IF NOT EXISTS sys_role_permission (
    role_id BIGINT NOT NULL COMMENT '角色ID',
    permission_id BIGINT NOT NULL COMMENT '权限ID',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (role_id, permission_id),
    KEY idx_sys_role_permission_permission_id (permission_id),
    CONSTRAINT fk_sys_role_permission_role_id FOREIGN KEY (role_id) REFERENCES sys_role (id),
    CONSTRAINT fk_sys_role_permission_permission_id FOREIGN KEY (permission_id) REFERENCES sys_permission (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色权限关联';

-- 插件注册信息
CREATE TABLE IF NOT EXISTS nexus_plugin (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    plugin_key VARCHAR(64) NOT NULL COMMENT '插件唯一标识',
    name VARCHAR(100) NOT NULL COMMENT '展示名',
    version VARCHAR(32) NOT NULL COMMENT '版本',
    type VARCHAR(32) NOT NULL COMMENT '插件类型',
    category VARCHAR(32) NOT NULL COMMENT '插件分类',
    manifest_json JSON NOT NULL COMMENT 'manifest 原文',
    status VARCHAR(20) NOT NULL DEFAULT 'REGISTERED' COMMENT '状态',
    base_url VARCHAR(255) NULL COMMENT '适配器地址',
    health_url VARCHAR(255) NULL COMMENT '健康检查地址',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_nexus_plugin_key (plugin_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '插件注册信息';

-- 插件配置
CREATE TABLE IF NOT EXISTS nexus_plugin_config (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    plugin_id BIGINT NOT NULL COMMENT '插件ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    config_json JSON NOT NULL COMMENT '配置内容',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_nexus_plugin_config_plugin_tenant (plugin_id, tenant_id),
    KEY idx_nexus_plugin_config_tenant_id (tenant_id),
    CONSTRAINT fk_nexus_plugin_config_plugin_id FOREIGN KEY (plugin_id) REFERENCES nexus_plugin (id),
    CONSTRAINT fk_nexus_plugin_config_tenant_id FOREIGN KEY (tenant_id) REFERENCES sys_tenant (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '插件配置';

-- 数据源
CREATE TABLE IF NOT EXISTS nexus_datasource (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    type VARCHAR(32) NOT NULL COMMENT '数据源类型',
    name VARCHAR(100) NOT NULL COMMENT '名称',
    conn_json TEXT NOT NULL COMMENT '连接配置（加密）',
    status VARCHAR(20) NOT NULL DEFAULT 'ENABLED' COMMENT '状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_nexus_datasource_tenant_id (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据源';

-- 数据集
CREATE TABLE IF NOT EXISTS nexus_dataset (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    name VARCHAR(100) NOT NULL COMMENT '名称',
    plugin_key VARCHAR(64) NULL COMMENT '所属插件',
    source_datasource_id BIGINT NULL COMMENT '来源数据源',
    schema_json JSON NULL COMMENT 'Schema 摘要',
    status VARCHAR(20) NOT NULL DEFAULT 'ENABLED' COMMENT '状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_nexus_dataset_tenant_id (tenant_id),
    KEY idx_nexus_dataset_source_datasource_id (source_datasource_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据集';

-- 指标口径
CREATE TABLE IF NOT EXISTS nexus_metric (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    dataset_id BIGINT NOT NULL COMMENT '数据集ID',
    code VARCHAR(64) NOT NULL COMMENT '指标编码',
    name VARCHAR(100) NOT NULL COMMENT '指标名称',
    alias VARCHAR(100) NULL COMMENT '别名',
    definition_sql TEXT NULL COMMENT '口径定义 SQL',
    description VARCHAR(500) NULL COMMENT '说明',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_nexus_metric_dataset_code (dataset_id, code),
    KEY idx_nexus_metric_tenant_id (tenant_id),
    CONSTRAINT fk_nexus_metric_dataset_id FOREIGN KEY (dataset_id) REFERENCES nexus_dataset (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '指标口径';

-- 知识库
CREATE TABLE IF NOT EXISTS nexus_knowledge_base (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    name VARCHAR(100) NOT NULL COMMENT '名称',
    plugin_key VARCHAR(64) NULL COMMENT '所属插件',
    embedding_model VARCHAR(128) NULL COMMENT '向量模型',
    vector_store_ref VARCHAR(255) NULL COMMENT '向量库引用',
    status VARCHAR(20) NOT NULL DEFAULT 'ENABLED' COMMENT '状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_nexus_knowledge_base_tenant_id (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '知识库';

-- 文档
CREATE TABLE IF NOT EXISTS nexus_document (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    kb_id BIGINT NOT NULL COMMENT '知识库ID',
    title VARCHAR(255) NOT NULL COMMENT '文档标题',
    file_ref VARCHAR(500) NULL COMMENT '文件引用',
    sha256 CHAR(64) NULL COMMENT '文件 SHA-256',
    parse_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '解析状态',
    chunk_count INT NOT NULL DEFAULT 0 COMMENT '切片数',
    created_by BIGINT NULL COMMENT '创建人',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_nexus_document_kb_id (kb_id),
    CONSTRAINT fk_nexus_document_kb_id FOREIGN KEY (kb_id) REFERENCES nexus_knowledge_base (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '知识文档';

-- 切片
CREATE TABLE IF NOT EXISTS nexus_chunk (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    document_id BIGINT NOT NULL COMMENT '文档ID',
    seq INT NOT NULL COMMENT '切片序号',
    content TEXT NOT NULL COMMENT '切片内容',
    meta_json JSON NULL COMMENT '切片元数据',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_nexus_chunk_document_seq (document_id, seq),
    KEY idx_nexus_chunk_document_id (document_id),
    CONSTRAINT fk_nexus_chunk_document_id FOREIGN KEY (document_id) REFERENCES nexus_document (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '知识切片';

-- 数据/知识任务
CREATE TABLE IF NOT EXISTS nexus_task (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    type VARCHAR(32) NOT NULL COMMENT '任务类型 META_BUILD/DOC_IMPORT/EVAL',
    ref_id VARCHAR(64) NULL COMMENT '关联对象ID',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '任务状态',
    payload_json JSON NULL COMMENT '任务参数',
    result_json JSON NULL COMMENT '任务结果',
    started_at TIMESTAMP NULL COMMENT '开始时间',
    finished_at TIMESTAMP NULL COMMENT '结束时间',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_nexus_task_tenant_type (tenant_id, type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '平台任务';

-- 平台会话
CREATE TABLE IF NOT EXISTS nexus_conversation (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    plugin_key VARCHAR(64) NOT NULL COMMENT '插件标识',
    title VARCHAR(255) NULL COMMENT '会话标题',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_nexus_conversation_tenant_user (tenant_id, user_id, updated_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '平台会话';

-- 平台消息
CREATE TABLE IF NOT EXISTS nexus_message (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    conversation_id BIGINT NOT NULL COMMENT '会话ID',
    role VARCHAR(16) NOT NULL COMMENT 'user/assistant',
    content MEDIUMTEXT NULL COMMENT '最终答案文本',
    events_json JSON NULL COMMENT '统一事件流',
    sql_text TEXT NULL COMMENT 'SQL 摘要',
    result_summary JSON NULL COMMENT '结果摘要',
    elapsed_ms BIGINT NULL COMMENT '耗时（毫秒）',
    trace_id VARCHAR(64) NULL COMMENT 'traceId',
    feedback VARCHAR(20) NULL COMMENT '反馈 up/down',
    feedback_comment VARCHAR(500) NULL COMMENT '反馈说明',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_nexus_message_conversation_id (conversation_id),
    KEY idx_nexus_message_trace_id (trace_id),
    CONSTRAINT fk_nexus_message_conversation_id FOREIGN KEY (conversation_id) REFERENCES nexus_conversation (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '平台消息';

-- 模型提供商
CREATE TABLE IF NOT EXISTS nexus_model_provider (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    name VARCHAR(100) NOT NULL COMMENT '名称',
    protocol VARCHAR(20) NOT NULL COMMENT 'openai/anthropic',
    base_url VARCHAR(500) NOT NULL COMMENT '上游地址',
    api_key_encrypted VARCHAR(1000) NULL COMMENT '加密后的 API Key',
    enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '模型提供商';

-- 模型目录
CREATE TABLE IF NOT EXISTS nexus_model (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    provider_id BIGINT NOT NULL COMMENT '提供商ID',
    model_name VARCHAR(128) NOT NULL COMMENT '模型名',
    display_name VARCHAR(128) NULL COMMENT '展示名',
    context_len INT NULL COMMENT '上下文长度',
    price_in DECIMAL(18, 6) NULL COMMENT '输入单价',
    price_out DECIMAL(18, 6) NULL COMMENT '输出单价',
    enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_nexus_model_provider_model (provider_id, model_name),
    KEY idx_nexus_model_provider_id (provider_id),
    CONSTRAINT fk_nexus_model_provider_id FOREIGN KEY (provider_id) REFERENCES nexus_model_provider (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '模型目录';

-- 模型路由
CREATE TABLE IF NOT EXISTS nexus_model_route (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id BIGINT NULL COMMENT '租户ID（空表示全局）',
    plugin_key VARCHAR(64) NULL COMMENT '插件标识（空表示任意）',
    scene VARCHAR(64) NULL COMMENT '场景',
    model_id BIGINT NOT NULL COMMENT '主模型ID',
    weight INT NOT NULL DEFAULT 100 COMMENT '权重',
    fallback_model_id BIGINT NULL COMMENT '降级模型ID',
    enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_nexus_model_route_tenant_plugin (tenant_id, plugin_key, scene),
    CONSTRAINT fk_nexus_model_route_model_id FOREIGN KEY (model_id) REFERENCES nexus_model (id),
    CONSTRAINT fk_nexus_model_route_fallback_model_id FOREIGN KEY (fallback_model_id) REFERENCES nexus_model (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '模型路由';

-- 模型调用日志
CREATE TABLE IF NOT EXISTS nexus_model_call_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    trace_id VARCHAR(64) NOT NULL COMMENT 'traceId',
    tenant_id VARCHAR(64) NULL COMMENT '租户ID',
    plugin_id VARCHAR(64) NULL COMMENT '插件ID',
    model_name VARCHAR(128) NOT NULL COMMENT '模型名',
    prompt_tokens INT NULL COMMENT '输入 token 数',
    completion_tokens INT NULL COMMENT '输出 token 数',
    latency_ms BIGINT NULL COMMENT '耗时（毫秒）',
    status VARCHAR(20) NOT NULL COMMENT 'SUCCESS/ERROR',
    error_code VARCHAR(64) NULL COMMENT '错误码',
    cost_estimate DECIMAL(18, 6) NULL COMMENT '估算成本',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_nexus_model_call_log_trace_id (trace_id),
    KEY idx_nexus_model_call_log_created_at (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '模型调用日志';

-- 审计日志
CREATE TABLE IF NOT EXISTS nexus_audit_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id VARCHAR(64) NULL COMMENT '租户ID',
    user_id VARCHAR(64) NULL COMMENT '用户ID',
    action VARCHAR(100) NOT NULL COMMENT '动作',
    resource VARCHAR(255) NULL COMMENT '资源',
    detail_json JSON NULL COMMENT '详情',
    trace_id VARCHAR(64) NULL COMMENT 'traceId',
    ip VARCHAR(64) NULL COMMENT '来源 IP',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_nexus_audit_log_trace_id (trace_id),
    KEY idx_nexus_audit_log_created_at (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '审计日志';

-- 评测任务
CREATE TABLE IF NOT EXISTS nexus_eval_task (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    plugin_key VARCHAR(64) NOT NULL COMMENT '插件标识',
    dataset_name VARCHAR(128) NOT NULL COMMENT '评测集',
    mode VARCHAR(32) NOT NULL COMMENT '评测模式',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '状态',
    report_json JSON NULL COMMENT '评测报告',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_nexus_eval_task_tenant_plugin (tenant_id, plugin_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '评测任务';

-- 默认租户（P1 IAM 初始化 admin 用户时复用）
INSERT IGNORE INTO sys_tenant (id, name, status) VALUES (1, 'default', 'ENABLED');