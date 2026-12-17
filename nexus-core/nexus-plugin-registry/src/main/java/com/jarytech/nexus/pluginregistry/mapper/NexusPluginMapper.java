package com.jarytech.nexus.pluginregistry.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jarytech.nexus.pluginregistry.entity.NexusPlugin;

/**
 * 插件注册 Mapper。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Mapper
public interface NexusPluginMapper extends BaseMapper<NexusPlugin> {
}