package com.jarytech.nexus.gateway.auth;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarytech.nexus.common.error.ApiErrorResponse;
import com.jarytech.nexus.common.error.NexusErrorCode;
import com.jarytech.nexus.common.jwt.NexusJwtException;
import com.jarytech.nexus.common.jwt.NexusJwtService;
import com.jarytech.nexus.common.jwt.NexusTokenClaims;
import com.jarytech.nexus.gateway.config.RateLimitProperties;

import reactor.core.publisher.Mono;

/**
 * 网关全局过滤器：剥离/注入 X-Nexus-* 头、JWT 校验、限流。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Component
public class GatewayAuthFilter implements GlobalFilter, Ordered {

    private static final Logger LOG = LoggerFactory.getLogger(GatewayAuthFilter.class);

    public static final String HEADER_TENANT_ID = "X-Nexus-Tenant-Id";

    public static final String HEADER_USER_ID = "X-Nexus-User-Id";

    public static final String HEADER_USER_NAME = "X-Nexus-User-Name";

    public static final String HEADER_TRACE_ID = "X-Nexus-Trace-Id";

    private static final Set<String> PUBLIC_API_PATHS = Set.of("/api/v1/auth/login", "/api/v1/auth/refresh");

    private static final String BEARER_PREFIX = "Bearer ";

    private final NexusJwtService jwtService;

    private final RateLimitProperties rateLimitProperties;

    private final ObjectMapper objectMapper;

    private final Map<String, Window> rateWindows = new ConcurrentHashMap<>();

    /**
     * 构造过滤器。
     *
     * @param jwtService JWT 服务
     * @param rateLimitProperties 限流配置
     * @param objectMapper JSON 序列化器
     */
    public GatewayAuthFilter(
            NexusJwtService jwtService, RateLimitProperties rateLimitProperties, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.rateLimitProperties = rateLimitProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(request.getHeaders());
        headers.keySet().removeIf(name -> name.toLowerCase().startsWith("x-nexus-"));
        String traceId = UUID.randomUUID().toString().replace("-", "");
        headers.set(HEADER_TRACE_ID, traceId);
        exchange.getResponse().getHeaders().set(HEADER_TRACE_ID, traceId);

        if (path.startsWith("/llm/") || PUBLIC_API_PATHS.contains(path) || !path.startsWith("/api/")) {
            return chain.filter(withHeaders(exchange, headers));
        }

        String token = extractBearer(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        NexusTokenClaims claims;
        try {
            claims = jwtService.parseToken(token, NexusTokenClaims.TYPE_ACCESS);
        } catch (NexusJwtException ex) {
            LOG.debug("JWT rejected path={} traceId={}: {}", path, traceId, ex.getMessage());
            return writeError(exchange, HttpStatus.UNAUTHORIZED, NexusErrorCode.UNAUTHORIZED,
                    "missing or invalid access token");
        }
        String rateKey = claims.tenantId() + ":" + claims.userId();
        if (!allowRequest(rateKey)) {
            LOG.warn("Rate limit exceeded key={} path={} traceId={}", rateKey, path, traceId);
            return writeError(exchange, HttpStatus.TOO_MANY_REQUESTS, NexusErrorCode.RATE_LIMITED,
                    "rate limit exceeded");
        }
        headers.set(HEADER_TENANT_ID, String.valueOf(claims.tenantId()));
        headers.set(HEADER_USER_ID, String.valueOf(claims.userId()));
        headers.set(HEADER_USER_NAME, claims.username());
        return chain.filter(withHeaders(exchange, headers));
    }

    @Override
    public int getOrder() {
        return -100;
    }

    /**
     * 固定窗口限流（每分钟 RPM，按租户:用户计数）。
     *
     * @param key 限流键
     * @return 是否放行
     */
    public boolean allowRequest(String key) {
        int rpm = rateLimitProperties.getRateLimitRpm();
        if (rpm <= 0) {
            return true;
        }
        long minute = System.currentTimeMillis() / 60000L;
        Window window = rateWindows.compute(key, (ignored, existing) -> {
            if (existing == null || existing.minute != minute) {
                return new Window(minute, 1);
            }
            existing.count = existing.count + 1;
            return existing;
        });
        return window.count <= rpm;
    }

    private ServerWebExchange withHeaders(ServerWebExchange exchange, HttpHeaders headers) {
        ServerHttpRequest mutated = exchange.getRequest().mutate()
                .headers(target -> {
                    target.clear();
                    target.addAll(headers);
                })
                .build();
        return exchange.mutate().request(mutated).build();
    }

    private String extractBearer(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    private Mono<Void> writeError(
            ServerWebExchange exchange, HttpStatus status, NexusErrorCode code, String message) {
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(ApiErrorResponse.of(code, message));
        } catch (Exception ex) {
            bytes = ("{\"code\":\"" + code.code() + "\"}").getBytes(StandardCharsets.UTF_8);
        }
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return exchange.getResponse().writeWith(
                Mono.just(exchange.getResponse().bufferFactory().wrap(bytes)));
    }

    private static final class Window {

        private final long minute;

        private int count;

        private Window(long minute, int count) {
            this.minute = minute;
            this.count = count;
        }
    }
}