package com.jarytech.nexus.pluginregistry.model;

/**
 * 已启用插件的适配器调用目标。
 *
 * @param pluginId 插件 ID
 * @param baseUrl 适配器地址
 * @param askPath 统一对话路径
 * @param manifest 插件 manifest
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record AdapterTarget(
        String pluginId,
        String baseUrl,
        String askPath,
        PluginManifestData manifest) {
}