package com.jarytech.nexus.modelgateway.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import org.springframework.stereotype.Component;

import com.jarytech.nexus.modelgateway.config.ModelGatewayProperties;

/**
 * 插件 key 常量时间校验；未配置任何插件 key 时 fail-closed。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Component
public class PluginKeyVerifier {

    private final ModelGatewayProperties properties;

    /**
     * 构造校验器。
     *
     * @param properties 模型网关配置
     */
    public PluginKeyVerifier(ModelGatewayProperties properties) {
        this.properties = properties;
    }

    /**
     * 校验插件 key 是否在配置的允许列表中。
     *
     * @param providedKey 请求携带的插件 key
     * @return true 表示合法
     */
    public boolean isValid(String providedKey) {
        List<String> allowedKeys = properties.getPluginKeys();
        if (providedKey == null || providedKey.isEmpty() || allowedKeys == null || allowedKeys.isEmpty()) {
            return false;
        }
        byte[] providedBytes = providedKey.getBytes(StandardCharsets.UTF_8);
        boolean matched = false;
        for (String allowedKey : allowedKeys) {
            if (allowedKey == null || allowedKey.isEmpty()) {
                continue;
            }
            byte[] allowedBytes = allowedKey.getBytes(StandardCharsets.UTF_8);
            // 遍历全部候选，避免通过提前返回泄露匹配位置
            matched |= MessageDigest.isEqual(providedBytes, allowedBytes);
        }
        return matched;
    }
}