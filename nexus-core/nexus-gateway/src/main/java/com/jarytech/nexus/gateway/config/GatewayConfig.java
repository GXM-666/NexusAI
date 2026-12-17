package com.jarytech.nexus.gateway.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jarytech.nexus.common.jwt.NexusJwtService;

/**
 * 网关 Bean 配置。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Configuration
@EnableConfigurationProperties({JwtProperties.class, RateLimitProperties.class})
public class GatewayConfig {

    /**
     * JWT 校验服务。
     *
     * @param properties JWT 配置
     * @return JWT 服务
     */
    @Bean
    public NexusJwtService nexusJwtService(JwtProperties properties) {
        return new NexusJwtService(
                properties.getSecret(), properties.getIssuer(),
                properties.getAccessTtlSeconds(), properties.getRefreshTtlSeconds());
    }
}