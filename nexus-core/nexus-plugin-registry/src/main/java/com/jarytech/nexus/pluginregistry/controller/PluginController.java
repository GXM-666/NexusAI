package com.jarytech.nexus.pluginregistry.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jarytech.nexus.iam.support.NexusPrincipal;
import com.jarytech.nexus.iam.support.PrincipalResolver;
import com.jarytech.nexus.pluginregistry.model.ChatPluginView;
import com.jarytech.nexus.pluginregistry.model.MenuItemView;
import com.jarytech.nexus.pluginregistry.model.PluginHealthView;
import com.jarytech.nexus.pluginregistry.model.PluginView;
import com.jarytech.nexus.pluginregistry.service.PluginRegistryService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 插件注册中心与对话插件列表接口。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestController
public class PluginController {

    private final PluginRegistryService registryService;

    private final PrincipalResolver principalResolver;

    /**
     * 构造控制器。
     *
     * @param registryService 注册中心服务
     * @param principalResolver 主体解析器
     */
    public PluginController(PluginRegistryService registryService, PrincipalResolver principalResolver) {
        this.registryService = registryService;
        this.principalResolver = principalResolver;
    }

    /**
     * 插件列表（ADMIN）。
     *
     * @param request HTTP 请求
     * @return 插件列表
     */
    @GetMapping("/api/v1/plugins")
    public List<PluginView> listPlugins(HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        return registryService.listPlugins();
    }

    /**
     * 重新加载 manifest 目录（ADMIN）。
     *
     * @param request HTTP 请求
     * @return 加载结果
     */
    @PostMapping("/api/v1/plugins/reload")
    public Map<String, Object> reloadPlugins(HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        int loaded = registryService.reloadManifests();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("loaded", loaded);
        body.put("plugins", registryService.listPlugins());
        return body;
    }

    /**
     * 启用插件（ADMIN，立即健康检查）。
     *
     * @param id 插件主键
     * @param request HTTP 请求
     * @return 插件视图
     */
    @PostMapping("/api/v1/plugins/{id}/enable")
    public PluginView enablePlugin(@PathVariable long id, HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.requireAdmin(request);
        return registryService.enable(id, principal, principalResolver.traceId(request),
                principalResolver.clientIp(request));
    }

    /**
     * 停用插件（ADMIN）。
     *
     * @param id 插件主键
     * @param request HTTP 请求
     * @return 插件视图
     */
    @PostMapping("/api/v1/plugins/{id}/disable")
    public PluginView disablePlugin(@PathVariable long id, HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.requireAdmin(request);
        return registryService.disable(id, principal, principalResolver.traceId(request),
                principalResolver.clientIp(request));
    }

    /**
     * 立即健康检查（ADMIN）。
     *
     * @param id 插件主键
     * @param request HTTP 请求
     * @return 健康检查结果
     */
    @PostMapping("/api/v1/plugins/{id}/health")
    public PluginHealthView checkPluginHealth(@PathVariable long id, HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        return registryService.checkHealth(id);
    }

    /**
     * 当前用户可用的对话插件。
     *
     * @param request HTTP 请求
     * @return 插件列表
     */
    @GetMapping("/api/v1/chat/plugins")
    public List<ChatPluginView> listChatPlugins(HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.require(request);
        return registryService.listChatPlugins(principal);
    }

    /**
     * 当前用户可见菜单。
     *
     * @param request HTTP 请求
     * @return 菜单列表
     */
    @GetMapping("/api/v1/plugins/menus")
    public List<MenuItemView> listMenus(HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.require(request);
        return registryService.listMenus(principal);
    }
}