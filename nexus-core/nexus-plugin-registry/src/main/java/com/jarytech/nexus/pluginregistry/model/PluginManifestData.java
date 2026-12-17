package com.jarytech.nexus.pluginregistry.model;

import java.util.List;
import java.util.Map;

/**
 * 解析后的插件 manifest 数据。
 *
 * @param id 插件 ID（kebab-case）
 * @param name 展示名
 * @param description 简介
 * @param version 版本
 * @param type 插件类型
 * @param category 插件分类
 * @param runtimeMode 运行模式
 * @param baseUrl 适配器地址
 * @param healthPath 健康检查路径
 * @param backend 原项目地址
 * @param capabilities 能力标签
 * @param askPath 统一对话路径
 * @param api api 原始映射
 * @param frontend 前端配置
 * @param menu 菜单列表
 * @param permissions 权限点列表
 * @param requires 依赖服务
 * @param configSchema 配置项
 * @param raw 原始 manifest 映射
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record PluginManifestData(
        String id,
        String name,
        String description,
        String version,
        String type,
        String category,
        String runtimeMode,
        String baseUrl,
        String healthPath,
        Map<String, String> backend,
        List<String> capabilities,
        String askPath,
        Map<String, Object> api,
        Map<String, Object> frontend,
        List<MenuEntry> menu,
        List<PermissionEntry> permissions,
        Map<String, Object> requires,
        List<Map<String, Object>> configSchema,
        Map<String, Object> raw) {

    /**
     * 菜单项。
     *
     * @param title 标题
     * @param path 路径
     * @param icon 图标
     * @param permission 所需权限点
     * @param iframeUrl iframe 地址
     */
    public record MenuEntry(String title, String path, String icon, String permission, String iframeUrl) {
    }

    /**
     * 权限点。
     *
     * @param code 权限编码
     * @param name 权限名称
     */
    public record PermissionEntry(String code, String name) {
    }
}