package com.jarytech.nexus.pluginregistry.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarytech.nexus.audit.service.AuditService;
import com.jarytech.nexus.common.error.NexusErrorCode;
import com.jarytech.nexus.iam.service.IamService;
import com.jarytech.nexus.iam.support.CoreException;
import com.jarytech.nexus.iam.support.NexusPrincipal;
import com.jarytech.nexus.pluginregistry.entity.NexusPlugin;
import com.jarytech.nexus.pluginregistry.mapper.NexusPluginMapper;
import com.jarytech.nexus.pluginregistry.model.AdapterTarget;
import com.jarytech.nexus.pluginregistry.model.ChatPluginView;
import com.jarytech.nexus.pluginregistry.model.MenuItemView;
import com.jarytech.nexus.pluginregistry.model.PluginHealthView;
import com.jarytech.nexus.pluginregistry.model.PluginManifestData;
import com.jarytech.nexus.pluginregistry.model.PluginManifestData.MenuEntry;
import com.jarytech.nexus.pluginregistry.model.PluginManifestData.PermissionEntry;
import com.jarytech.nexus.pluginregistry.model.PluginView;

/**
 * 插件注册中心服务：manifest 加载、状态管理、健康检查与菜单/权限裁剪。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Service
public class PluginRegistryService {

    private static final Logger LOG = LoggerFactory.getLogger(PluginRegistryService.class);

    public static final String STATUS_REGISTERED = "REGISTERED";

    public static final String STATUS_ENABLED = "ENABLED";

    public static final String STATUS_DISABLED = "DISABLED";

    public static final String STATUS_ERROR = "ERROR";

    private static final String MANIFEST_FILE_NAME = "nexus-plugin.yaml";

    private static final int FAILURE_THRESHOLD = 3;

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final NexusPluginMapper pluginMapper;

    private final ManifestParser manifestParser;

    private final IamService iamService;

    private final AuditService auditService;

    private final PluginRegistryProperties properties;

    private final ObjectMapper objectMapper;

    private final HttpClient httpClient;

    private final Map<Long, Integer> failureCounts = new ConcurrentHashMap<>();

    /**
     * 构造注册中心服务。
     *
     * @param pluginMapper 插件 Mapper
     * @param manifestParser manifest 解析器
     * @param iamService IAM 服务
     * @param auditService 审计服务
     * @param properties 注册中心配置
     * @param objectMapper JSON 序列化器
     */
    public PluginRegistryService(
            NexusPluginMapper pluginMapper, ManifestParser manifestParser, IamService iamService,
            AuditService auditService, PluginRegistryProperties properties, ObjectMapper objectMapper) {
        this.pluginMapper = pluginMapper;
        this.manifestParser = manifestParser;
        this.iamService = iamService;
        this.auditService = auditService;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(properties.getHealthTimeoutMs()))
                .build();
    }

    /**
     * 扫描 manifest 目录并注册/更新插件，同步权限点到 IAM。
     *
     * @return 成功加载的 manifest 数量
     */
    public int reloadManifests() {
        Path manifestDir = Path.of(properties.getManifestDir());
        if (!Files.isDirectory(manifestDir)) {
            LOG.warn("Manifest directory does not exist: {}", manifestDir.toAbsolutePath());
            iamService.grantAllPermissionsToAdmin();
            return 0;
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(manifestDir, 2)) {
            walk.filter(Files::isRegularFile)
                    .filter(path -> MANIFEST_FILE_NAME.equals(path.getFileName().toString()))
                    .sorted()
                    .forEach(files::add);
        } catch (Exception ex) {
            LOG.error("Failed to scan manifest directory {}", manifestDir.toAbsolutePath(), ex);
            return 0;
        }
        int loaded = 0;
        for (Path file : files) {
            try {
                PluginManifestData manifest = manifestParser.parseFile(file);
                upsert(manifest);
                for (PermissionEntry permission : manifest.permissions()) {
                    iamService.registerPermission(permission.code(), permission.name(), manifest.id());
                }
                loaded++;
            } catch (Exception ex) {
                LOG.error("Failed to load plugin manifest {}: {}", file, ex.getMessage());
            }
        }
        iamService.grantAllPermissionsToAdmin();
        LOG.info("Loaded {} plugin manifest(s) from {}", loaded, manifestDir.toAbsolutePath());
        return loaded;
    }

    /**
     * 插件列表（管理视图）。
     *
     * @return 插件列表
     */
    public List<PluginView> listPlugins() {
        List<NexusPlugin> plugins = pluginMapper.selectList(
                new LambdaQueryWrapper<NexusPlugin>().orderByAsc(NexusPlugin::getId));
        List<PluginView> views = new ArrayList<>();
        for (NexusPlugin plugin : plugins) {
            views.add(toView(plugin));
        }
        return views;
    }

    /**
     * 启用插件：执行健康检查，健康则 ENABLED，否则 ERROR 并抛出 503。
     *
     * @param id 插件主键
     * @param principal 操作人
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @return 插件视图
     */
    public PluginView enable(long id, NexusPrincipal principal, String traceId, String ip) {
        NexusPlugin plugin = requirePlugin(id);
        boolean healthy = probe(plugin.getHealthUrl());
        plugin.setStatus(healthy ? STATUS_ENABLED : STATUS_ERROR);
        pluginMapper.updateById(plugin);
        if (healthy) {
            failureCounts.remove(id);
        } else {
            failureCounts.put(id, FAILURE_THRESHOLD);
        }
        auditService.record(String.valueOf(principal.tenantId()), String.valueOf(principal.userId()),
                "PLUGIN_ENABLE", "plugin:" + plugin.getPluginKey(),
                Map.of("pluginId", plugin.getPluginKey(), "healthy", healthy), traceId, ip);
        if (!healthy) {
            throw new CoreException(NexusErrorCode.PLUGIN_UNAVAILABLE,
                    "plugin health check failed: " + plugin.getPluginKey());
        }
        return toView(plugin);
    }

    /**
     * 停用插件。
     *
     * @param id 插件主键
     * @param principal 操作人
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @return 插件视图
     */
    public PluginView disable(long id, NexusPrincipal principal, String traceId, String ip) {
        NexusPlugin plugin = requirePlugin(id);
        plugin.setStatus(STATUS_DISABLED);
        pluginMapper.updateById(plugin);
        failureCounts.remove(id);
        auditService.record(String.valueOf(principal.tenantId()), String.valueOf(principal.userId()),
                "PLUGIN_DISABLE", "plugin:" + plugin.getPluginKey(),
                Map.of("pluginId", plugin.getPluginKey()), traceId, ip);
        return toView(plugin);
    }

    /**
     * 立即执行健康检查并更新状态。
     *
     * @param id 插件主键
     * @return 健康检查结果
     */
    public PluginHealthView checkHealth(long id) {
        NexusPlugin plugin = requirePlugin(id);
        boolean healthy = probe(plugin.getHealthUrl());
        return applyManualHealth(plugin, healthy);
    }

    /**
     * 定时健康检查：ENABLED 插件连续 3 次失败置 ERROR；ERROR 插件恢复后置 ENABLED。
     */
    @Scheduled(fixedDelayString = "${nexus.plugin.health-interval-ms:30000}")
    public void scheduledHealthCheck() {
        List<NexusPlugin> plugins = pluginMapper.selectList(new LambdaQueryWrapper<NexusPlugin>()
                .in(NexusPlugin::getStatus, STATUS_ENABLED, STATUS_ERROR));
        for (NexusPlugin plugin : plugins) {
            boolean healthy = probe(plugin.getHealthUrl());
            if (healthy) {
                failureCounts.remove(plugin.getId());
                if (STATUS_ERROR.equals(plugin.getStatus())) {
                    plugin.setStatus(STATUS_ENABLED);
                    pluginMapper.updateById(plugin);
                    LOG.info("Plugin recovered: {}", plugin.getPluginKey());
                }
            } else {
                int failures = failureCounts.merge(plugin.getId(), 1, Integer::sum);
                if (failures >= FAILURE_THRESHOLD && STATUS_ENABLED.equals(plugin.getStatus())) {
                    plugin.setStatus(STATUS_ERROR);
                    pluginMapper.updateById(plugin);
                    LOG.warn("Plugin marked ERROR after {} failed health checks: {}", failures,
                            plugin.getPluginKey());
                }
            }
        }
    }

    /**
     * 当前用户可用的对话插件（ENABLED 且具备 :chat 权限）。
     *
     * @param principal 当前用户
     * @return 可用插件列表
     */
    public List<ChatPluginView> listChatPlugins(NexusPrincipal principal) {
        List<NexusPlugin> plugins = pluginMapper.selectList(new LambdaQueryWrapper<NexusPlugin>()
                .eq(NexusPlugin::getStatus, STATUS_ENABLED).orderByAsc(NexusPlugin::getId));
        List<ChatPluginView> views = new ArrayList<>();
        for (NexusPlugin plugin : plugins) {
            PluginManifestData manifest = parseStoredManifest(plugin);
            HashSet<String> chatCodes = new HashSet<>(chatPermissionCodes(manifest));
            if (!principal.hasAnyPermission(chatCodes)) {
                continue;
            }
            List<MenuItemView> menus = filterMenus(plugin.getPluginKey(), manifest, principal);
            views.add(new ChatPluginView(
                    plugin.getPluginKey(), manifest.name(), manifest.description(), manifest.version(),
                    manifest.capabilities(), asString(manifest.frontend().get("mountPath")),
                    asString(manifest.frontend().get("render")), menus));
        }
        return views;
    }

    /**
     * 当前用户可见菜单（所有 ENABLED 插件按权限裁剪）。
     *
     * @param principal 当前用户
     * @return 菜单列表
     */
    public List<MenuItemView> listMenus(NexusPrincipal principal) {
        List<NexusPlugin> plugins = pluginMapper.selectList(new LambdaQueryWrapper<NexusPlugin>()
                .eq(NexusPlugin::getStatus, STATUS_ENABLED).orderByAsc(NexusPlugin::getId));
        List<MenuItemView> menus = new ArrayList<>();
        for (NexusPlugin plugin : plugins) {
            try {
                menus.addAll(filterMenus(plugin.getPluginKey(), parseStoredManifest(plugin), principal));
            } catch (Exception ex) {
                LOG.warn("Skip invalid manifest for plugin {}: {}", plugin.getPluginKey(), ex.getMessage());
            }
        }
        return menus;
    }

    /**
     * 解析已启用插件的适配器调用目标；不存在或未启用抛 404 PLUGIN_NOT_FOUND。
     *
     * @param pluginId 插件 ID
     * @return 调用目标
     */
    public AdapterTarget loadAdapterTarget(String pluginId) {
        NexusPlugin plugin = findByKey(pluginId);
        if (plugin == null || !STATUS_ENABLED.equals(plugin.getStatus())) {
            throw new CoreException(NexusErrorCode.PLUGIN_NOT_FOUND, "plugin not found or not enabled: " + pluginId);
        }
        PluginManifestData manifest = parseStoredManifest(plugin);
        return new AdapterTarget(plugin.getPluginKey(), manifest.baseUrl(), manifest.askPath(), manifest);
    }

    /**
     * 校验用户是否有使用该插件对话的权限。
     *
     * @param pluginId 插件 ID
     * @param principal 当前用户
     * @return 插件 manifest
     */
    public PluginManifestData requireChatPermission(String pluginId, NexusPrincipal principal) {
        return requireChatTarget(pluginId, principal).manifest();
    }

    /**
     * 校验对话权限并返回已启用插件的适配器调用目标。
     *
     * @param pluginId 插件 ID
     * @param principal 当前用户
     * @return 适配器调用目标
     */
    public AdapterTarget requireChatTarget(String pluginId, NexusPrincipal principal) {
        AdapterTarget target = loadAdapterTarget(pluginId);
        HashSet<String> chatCodes = new HashSet<>(chatPermissionCodes(target.manifest()));
        if (!principal.hasAnyPermission(chatCodes)) {
            throw new CoreException(NexusErrorCode.FORBIDDEN, "no permission to use plugin: " + pluginId);
        }
        return target;
    }

    private PluginHealthView applyManualHealth(NexusPlugin plugin, boolean healthy) {
        if (healthy) {
            failureCounts.remove(plugin.getId());
            if (STATUS_ERROR.equals(plugin.getStatus()) || STATUS_ENABLED.equals(plugin.getStatus())) {
                plugin.setStatus(STATUS_ENABLED);
                pluginMapper.updateById(plugin);
            }
            return new PluginHealthView(plugin.getPluginKey(), true, plugin.getStatus(), "UP");
        }
        failureCounts.put(plugin.getId(), FAILURE_THRESHOLD);
        if (STATUS_ENABLED.equals(plugin.getStatus()) || STATUS_ERROR.equals(plugin.getStatus())) {
            plugin.setStatus(STATUS_ERROR);
            pluginMapper.updateById(plugin);
        }
        return new PluginHealthView(plugin.getPluginKey(), false, plugin.getStatus(), "health check failed");
    }

    private void upsert(PluginManifestData manifest) {
        NexusPlugin existing = findByKey(manifest.id());
        String healthUrl = manifest.baseUrl() + manifest.healthPath();
        if (existing == null) {
            NexusPlugin plugin = new NexusPlugin();
            plugin.setPluginKey(manifest.id());
            plugin.setName(manifest.name());
            plugin.setVersion(manifest.version());
            plugin.setType(manifest.type());
            plugin.setCategory(manifest.category());
            plugin.setManifestJson(writeManifestJson(manifest));
            plugin.setBaseUrl(manifest.baseUrl());
            plugin.setHealthUrl(healthUrl);
            plugin.setStatus(STATUS_REGISTERED);
            pluginMapper.insert(plugin);
        } else {
            existing.setName(manifest.name());
            existing.setVersion(manifest.version());
            existing.setType(manifest.type());
            existing.setCategory(manifest.category());
            existing.setManifestJson(writeManifestJson(manifest));
            existing.setBaseUrl(manifest.baseUrl());
            existing.setHealthUrl(healthUrl);
            pluginMapper.updateById(existing);
        }
    }

    private String writeManifestJson(PluginManifestData manifest) {
        try {
            return objectMapper.writeValueAsString(manifest.raw());
        } catch (Exception ex) {
            throw new PluginManifestException("failed to serialize manifest: " + ex.getMessage(), ex);
        }
    }

    private PluginManifestData parseStoredManifest(NexusPlugin plugin) {
        try {
            Map<String, Object> raw = objectMapper.readValue(plugin.getManifestJson(), MAP_TYPE);
            return manifestParser.parseMap(raw, "db:" + plugin.getPluginKey());
        } catch (Exception ex) {
            throw new PluginManifestException("failed to parse stored manifest " + plugin.getPluginKey(), ex);
        }
    }

    private PluginView toView(NexusPlugin plugin) {
        PluginManifestData manifest = parseStoredManifest(plugin);
        return new PluginView(plugin.getId(), plugin.getPluginKey(), plugin.getName(), manifest.description(),
                plugin.getVersion(), plugin.getType(), plugin.getCategory(), plugin.getStatus(),
                plugin.getBaseUrl(), plugin.getHealthUrl(), manifest.capabilities(), manifest.permissions(),
                manifest.menu(), manifest.raw());
    }

    private List<MenuItemView> filterMenus(String pluginId, PluginManifestData manifest, NexusPrincipal principal) {
        List<MenuItemView> menus = new ArrayList<>();
        for (MenuEntry entry : manifest.menu()) {
            if (entry.permission() == null || entry.permission().isBlank()
                    || principal.hasPermission(entry.permission())) {
                menus.add(new MenuItemView(pluginId, entry.title(), entry.path(), entry.icon(),
                        entry.permission(), entry.iframeUrl()));
            }
        }
        return menus;
    }

    private List<String> chatPermissionCodes(PluginManifestData manifest) {
        List<String> codes = new ArrayList<>();
        for (PermissionEntry permission : manifest.permissions()) {
            if (permission.code().endsWith(":chat")) {
                codes.add(permission.code());
            }
        }
        if (codes.isEmpty()) {
            for (PermissionEntry permission : manifest.permissions()) {
                codes.add(permission.code());
            }
        }
        return codes;
    }

    private boolean probe(String healthUrl) {
        if (healthUrl == null || healthUrl.isBlank()) {
            return false;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(healthUrl))
                    .timeout(Duration.ofMillis(properties.getHealthTimeoutMs()))
                    .GET()
                    .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return response.statusCode() >= 200 && response.statusCode() < 300;
        } catch (Exception ex) {
            LOG.debug("Health probe failed url={}: {}", healthUrl, ex.getMessage());
            return false;
        }
    }

    private NexusPlugin requirePlugin(long id) {
        NexusPlugin plugin = pluginMapper.selectById(id);
        if (plugin == null) {
            throw new CoreException(NexusErrorCode.PLUGIN_NOT_FOUND, "plugin not found: " + id);
        }
        return plugin;
    }

    private NexusPlugin findByKey(String pluginKey) {
        return pluginMapper.selectOne(new LambdaQueryWrapper<NexusPlugin>()
                .eq(NexusPlugin::getPluginKey, pluginKey).last("LIMIT 1"));
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}