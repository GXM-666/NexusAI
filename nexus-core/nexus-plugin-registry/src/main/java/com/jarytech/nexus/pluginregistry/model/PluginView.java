package com.jarytech.nexus.pluginregistry.model;

import java.util.List;
import java.util.Map;

import com.jarytech.nexus.pluginregistry.model.PluginManifestData.MenuEntry;
import com.jarytech.nexus.pluginregistry.model.PluginManifestData.PermissionEntry;

/**
 * 插件管理视图（管理台/列表）。
 *
 * @param id 数据库主键
 * @param pluginId 插件 manifest id
 * @param name 展示名
 * @param description 简介
 * @param version 版本
 * @param type 类型
 * @param category 分类
 * @param status 状态
 * @param baseUrl 适配器地址
 * @param healthUrl 健康检查地址
 * @param capabilities 能力标签
 * @param permissions 权限点
 * @param menu 全部菜单
 * @param manifest 原始 manifest
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record PluginView(
        Long id,
        String pluginId,
        String name,
        String description,
        String version,
        String type,
        String category,
        String status,
        String baseUrl,
        String healthUrl,
        List<String> capabilities,
        List<PermissionEntry> permissions,
        List<MenuEntry> menu,
        Map<String, Object> manifest) {
}