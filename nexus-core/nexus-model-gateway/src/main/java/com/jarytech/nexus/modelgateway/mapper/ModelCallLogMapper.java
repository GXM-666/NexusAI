package com.jarytech.nexus.modelgateway.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jarytech.nexus.modelgateway.entity.ModelCallLog;

/**
 * 模型调用日志 Mapper。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Mapper
public interface ModelCallLogMapper extends BaseMapper<ModelCallLog> {
}