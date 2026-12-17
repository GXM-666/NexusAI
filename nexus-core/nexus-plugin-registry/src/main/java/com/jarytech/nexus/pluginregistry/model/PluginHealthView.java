package com.jarytech.nexus.pluginregistry.model;

/**
 * 插件健康检查结果视图。
 *
 * @param pluginId 插件 ID
 * @param healthy 当前是否健康
 * @param status 更新后的插件状态
 * @param message 说明
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record PluginHealthView(String pluginId, boolean healthy, String status, String message) {
}