package com.jarytech.nexus.modelgateway.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 模型网关配置（插件 key、单一上游路由、超时等）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@ConfigurationProperties(prefix = "nexus.model-gateway")
public class ModelGatewayProperties {

    private List<String> pluginKeys = new ArrayList<>();

    private boolean injectStreamUsage = true;

    private Upstream upstream = new Upstream();

    private Upstream fallback;

    public List<String> getPluginKeys() {
        return pluginKeys;
    }

    public void setPluginKeys(List<String> pluginKeys) {
        this.pluginKeys = pluginKeys == null ? new ArrayList<>() : new ArrayList<>(pluginKeys);
    }

    public boolean isInjectStreamUsage() {
        return injectStreamUsage;
    }

    public void setInjectStreamUsage(boolean injectStreamUsage) {
        this.injectStreamUsage = injectStreamUsage;
    }

    public Upstream getUpstream() {
        return upstream;
    }

    public void setUpstream(Upstream upstream) {
        this.upstream = upstream == null ? new Upstream() : upstream;
    }

    public Upstream getFallback() {
        return fallback;
    }

    public void setFallback(Upstream fallback) {
        this.fallback = fallback;
    }

    /**
     * 单一上游模型配置。
     *
     * @author jarytech
     * @version 1.0
     * @since 2026-12-17
     */
    public static class Upstream {

        private String baseUrl;

        private String apiKey;

        private String model;

        private int timeoutSeconds = 120;

        private int connectTimeoutSeconds = 10;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public int getConnectTimeoutSeconds() {
            return connectTimeoutSeconds;
        }

        public void setConnectTimeoutSeconds(int connectTimeoutSeconds) {
            this.connectTimeoutSeconds = connectTimeoutSeconds;
        }
    }
}