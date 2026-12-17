package com.jarytech.nexus.modelgateway.auth;

import java.io.IOException;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarytech.nexus.common.error.ApiErrorResponse;
import com.jarytech.nexus.common.error.NexusErrorCode;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 模型网关 /llm/** 入口鉴权：Authorization: Bearer &lt;plugin-key&gt;。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public class PluginKeyAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final PluginKeyVerifier verifier;

    private final ObjectMapper objectMapper;

    /**
     * 构造过滤器。
     *
     * @param verifier 插件 key 校验器
     * @param objectMapper JSON 序列化器
     */
    public PluginKeyAuthFilter(PluginKeyVerifier verifier, ObjectMapper objectMapper) {
        this.verifier = verifier;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        String providedKey = null;
        if (authorization != null && authorization.startsWith(BEARER_PREFIX)) {
            providedKey = authorization.substring(BEARER_PREFIX.length()).trim();
        }
        if (!verifier.isValid(providedKey)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            ApiErrorResponse body = ApiErrorResponse.of(
                    NexusErrorCode.UNAUTHORIZED, "missing or invalid plugin key");
            objectMapper.writeValue(response.getWriter(), body);
            return;
        }
        filterChain.doFilter(request, response);
    }
}