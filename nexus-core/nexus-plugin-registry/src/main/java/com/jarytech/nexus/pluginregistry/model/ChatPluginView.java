package com.jarytech.nexus.pluginregistry.model;

import java.util.List;

/**
 * 当前用户可用的对话插件视图。
 *
 * @param pluginId 插件 ID
 * @param name 展示名
 * @param description 简介
 * @param version 版本
 * @param capabilities 能力标签
 * @param mountPath 门户挂载路径
 * @param render 渲染模式
 * @param menu 当前用户可见菜单
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record ChatPluginView(
        String pluginId,
        String name,
        String description,
        String version,
        List<String> capabilities,
        String mountPath,
        String render,
        List<MenuItemView> menu) {
}