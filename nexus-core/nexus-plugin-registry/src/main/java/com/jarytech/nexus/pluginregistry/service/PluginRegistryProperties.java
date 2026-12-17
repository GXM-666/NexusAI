package com.jarytech.nexus.pluginregistry.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 插件注册中心配置（nexus.plugin.*）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Component
@ConfigurationProperties(prefix = "nexus.plugin")
public class PluginRegistryProperties {

    private String manifestDir = "plugins";

    private int healthTimeoutMs = 3000;

    private long healthIntervalMs = 30000;

    public String getManifestDir() {
        return manifestDir;
    }

    public void setManifestDir(String manifestDir) {
        this.manifestDir = manifestDir;
    }

    public int getHealthTimeoutMs() {
        return healthTimeoutMs;
    }

    public void setHealthTimeoutMs(int healthTimeoutMs) {
        this.healthTimeoutMs = healthTimeoutMs;
    }

    public long getHealthIntervalMs() {
        return healthIntervalMs;
    }

    public void setHealthIntervalMs(long healthIntervalMs) {
        this.healthIntervalMs = healthIntervalMs;
    }
}