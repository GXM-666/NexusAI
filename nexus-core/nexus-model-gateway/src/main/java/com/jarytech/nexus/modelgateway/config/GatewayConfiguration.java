package com.jarytech.nexus.modelgateway.config;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarytech.nexus.modelgateway.auth.PluginKeyAuthFilter;
import com.jarytech.nexus.modelgateway.auth.PluginKeyVerifier;

/**
 * 模型网关基础 Bean 配置。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Configuration
public class GatewayConfiguration {

    /**
     * 注册 /llm/* 鉴权过滤器。
     *
     * @param verifier 插件 key 校验器
     * @param objectMapper JSON 序列化器
     * @return 过滤器注册 Bean
     */
    @Bean
    public FilterRegistrationBean<PluginKeyAuthFilter> pluginKeyAuthFilter(
            PluginKeyVerifier verifier, ObjectMapper objectMapper) {
        FilterRegistrationBean<PluginKeyAuthFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new PluginKeyAuthFilter(verifier, objectMapper));
        registration.addUrlPatterns("/llm/*");
        registration.setName("pluginKeyAuthFilter");
        registration.setOrder(1);
        return registration;
    }

    /**
     * 上游调用使用的 JDK HttpClient。
     *
     * @param properties 模型网关配置
     * @return HttpClient
     */
    @Bean
    public HttpClient upstreamHttpClient(ModelGatewayProperties properties) {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(properties.getUpstream().getConnectTimeoutSeconds()))
                .build();
    }
}