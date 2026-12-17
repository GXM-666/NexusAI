package com.jarytech.nexus.pluginregistry.service;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import com.jarytech.nexus.pluginregistry.model.PluginManifestData;
import com.jarytech.nexus.pluginregistry.model.PluginManifestData.MenuEntry;
import com.jarytech.nexus.pluginregistry.model.PluginManifestData.PermissionEntry;

/**
 * nexus-plugin.yaml 解析器（最小必填字段校验）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Component
public class ManifestParser {

    /**
     * 解析 manifest 文件。
     *
     * @param path manifest 路径
     * @return manifest 数据
     */
    public PluginManifestData parseFile(Path path) {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Object loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
            return parseMap(loaded, path.toString());
        } catch (IOException ex) {
            throw new PluginManifestException("failed to read manifest " + path + ": " + ex.getMessage(), ex);
        }
    }

    /**
     * 解析 manifest Map。
     *
     * @param loaded YAML 解析结果
     * @param source 来源描述（用于错误信息）
     * @return manifest 数据
     */
    @SuppressWarnings("unchecked")
    public PluginManifestData parseMap(Object loaded, String source) {
        if (!(loaded instanceof Map<?, ?> rawMap)) {
            throw new PluginManifestException("manifest root must be a mapping: " + source);
        }
        Map<String, Object> map = (Map<String, Object>) rawMap;
        String id = requireString(map, "id", source);
        String name = requireString(map, "name", source);
        String version = requireString(map, "version", source);
        String type = requireString(map, "type", source);
        String category = requireString(map, "category", source);

        Map<String, Object> runtime = requireMap(map, "runtime", source);
        String runtimeMode = requireString(runtime, "runtime.mode", source);
        String baseUrl = requireString(runtime, "runtime.baseUrl", source);
        String healthPath = requireString(runtime, "runtime.healthPath", source);

        List<String> capabilities = new ArrayList<>();
        Object capabilitiesObj = map.get("capabilities");
        if (!(capabilitiesObj instanceof List<?> capabilityList) || capabilityList.isEmpty()) {
            throw new PluginManifestException("capabilities must be a non-empty list: " + source);
        }
        for (Object item : capabilityList) {
            if (item != null) {
                capabilities.add(String.valueOf(item));
            }
        }

        Map<String, Object> api = requireMap(map, "api", source);
        Map<String, Object> ask = requireMap(api, "api.ask", source);
        String askPath = requireString(ask, "api.ask.path", source);

        Map<String, Object> frontend = requireMap(map, "frontend", source);
        requireString(frontend, "frontend.render", source);
        List<MenuEntry> menu = parseMenu(frontend.get("menu"), source);
        if (menu.isEmpty()) {
            throw new PluginManifestException("frontend.menu must be a non-empty list: " + source);
        }

        List<PermissionEntry> permissions = parsePermissions(map.get("permissions"), source);
        if (permissions.isEmpty()) {
            throw new PluginManifestException("permissions must be a non-empty list: " + source);
        }

        Map<String, String> backend = new LinkedHashMap<>();
        Object backendObj = map.get("backend");
        if (backendObj instanceof Map<?, ?> backendMap) {
            for (Map.Entry<?, ?> entry : backendMap.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    backend.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                }
            }
        }
        Map<String, Object> requires = map.get("requires") instanceof Map<?, ?> requiresMap
                ? castMap(requiresMap) : Map.of();
        List<Map<String, Object>> configSchema = new ArrayList<>();
        if (map.get("configSchema") instanceof List<?> configList) {
            for (Object item : configList) {
                if (item instanceof Map<?, ?> configMap) {
                    configSchema.add(castMap(configMap));
                }
            }
        }

        return new PluginManifestData(
                id, name, asString(map.get("description")), version, type, category,
                runtimeMode, stripTrailingSlash(baseUrl), healthPath, backend, capabilities, askPath,
                api, frontend, menu, permissions, requires, configSchema, map);
    }

    private List<MenuEntry> parseMenu(Object value, String source) {
        List<MenuEntry> menu = new ArrayList<>();
        if (!(value instanceof List<?> items)) {
            return menu;
        }
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> itemMap)) {
                continue;
            }
            Map<String, Object> entry = castMap(itemMap);
            String title = requireString(entry, "frontend.menu.title", source);
            String path = requireString(entry, "frontend.menu.path", source);
            menu.add(new MenuEntry(title, path, asString(entry.get("icon")),
                    asString(entry.get("permission")), asString(entry.get("iframeUrl"))));
        }
        return menu;
    }

    private List<PermissionEntry> parsePermissions(Object value, String source) {
        List<PermissionEntry> permissions = new ArrayList<>();
        if (!(value instanceof List<?> items)) {
            return permissions;
        }
        for (Object item : items) {
            if (item instanceof String code && !code.isBlank()) {
                permissions.add(new PermissionEntry(code, code));
            } else if (item instanceof Map<?, ?> itemMap) {
                Map<String, Object> entry = castMap(itemMap);
                String code = requireString(entry, "permissions.code", source);
                String name = asString(entry.get("name"));
                permissions.add(new PermissionEntry(code, name == null || name.isBlank() ? code : name));
            }
        }
        return permissions;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> requireMap(Map<String, Object> map, String field, String source) {
        Object value = map.get(lastSegment(field));
        if (!(value instanceof Map<?, ?> valueMap)) {
            throw new PluginManifestException(field + " is required and must be a mapping: " + source);
        }
        return (Map<String, Object>) valueMap;
    }

    private String requireString(Map<String, Object> map, String field, String source) {
        String key = lastSegment(field);
        Object value = map.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new PluginManifestException(field + " is required: " + source);
        }
        return text.trim();
    }

    private String lastSegment(String field) {
        int index = field.lastIndexOf('.');
        return index >= 0 ? field.substring(index + 1) : field;
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Map<?, ?> raw) {
        return (Map<String, Object>) raw;
    }

    private String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}