package com.jarytech.nexus.iam.support;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 配置项（nexus.jwt.*）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@ConfigurationProperties(prefix = "nexus.jwt")
public class NexusJwtProperties {

    private String secret;

    private String issuer = "nexusai";

    private long accessTtlSeconds = 3600;

    private long refreshTtlSeconds = 604800;

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public long getAccessTtlSeconds() {
        return accessTtlSeconds;
    }

    public void setAccessTtlSeconds(long accessTtlSeconds) {
        this.accessTtlSeconds = accessTtlSeconds;
    }

    public long getRefreshTtlSeconds() {
        return refreshTtlSeconds;
    }

    public void setRefreshTtlSeconds(long refreshTtlSeconds) {
        this.refreshTtlSeconds = refreshTtlSeconds;
    }
}
