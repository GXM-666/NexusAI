package com.jarytech.nexus.pluginregistry.model;

/**
 * 门户菜单项（按权限裁剪）。
 *
 * @param pluginId 所属插件
 * @param title 标题
 * @param path 路径
 * @param icon 图标
 * @param permission 所需权限
 * @param iframeUrl iframe 地址
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public record MenuItemView(
        String pluginId,
        String title,
        String path,
        String icon,
        String permission,
        String iframeUrl) {
}