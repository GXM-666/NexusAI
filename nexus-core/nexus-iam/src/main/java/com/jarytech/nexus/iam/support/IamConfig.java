package com.jarytech.nexus.iam.support;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jarytech.nexus.common.jwt.NexusJwtService;

/**
 * IAM Bean 配置。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Configuration
@EnableConfigurationProperties(NexusJwtProperties.class)
public class IamConfig {

    /**
     * JWT 服务（签发与校验）。
     *
     * @param properties JWT 配置
     * @return JWT 服务
     */
    @Bean
    public NexusJwtService nexusJwtService(NexusJwtProperties properties) {
        return new NexusJwtService(
                properties.getSecret(), properties.getIssuer(),
                properties.getAccessTtlSeconds(), properties.getRefreshTtlSeconds());
    }
}
