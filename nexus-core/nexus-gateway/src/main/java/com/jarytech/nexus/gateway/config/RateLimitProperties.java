package com.jarytech.nexus.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 网关限流配置（nexus.gateway.*）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@ConfigurationProperties(prefix = "nexus.gateway")
public class RateLimitProperties {

    private int rateLimitRpm = 120;

    public int getRateLimitRpm() {
        return rateLimitRpm;
    }

    public void setRateLimitRpm(int rateLimitRpm) {
        this.rateLimitRpm = rateLimitRpm;
    }
}