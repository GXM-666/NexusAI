package com.jarytech.nexus.gateway.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarytech.nexus.common.jwt.NexusJwtService;
import com.jarytech.nexus.gateway.config.RateLimitProperties;

import reactor.core.publisher.Mono;

/**
 * 网关鉴权/头注入/限流过滤器测试。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
class GatewayAuthFilterTest {

    private static final String SECRET = "nexusai-test-secret-key-must-be-at-least-32-bytes";

    private final NexusJwtService jwtService = new NexusJwtService(SECRET, "nexusai", 3600, 604800);

    private final ObjectMapper objectMapper = new ObjectMapper();

    private GatewayAuthFilter filter(int rpm) {
        RateLimitProperties properties = new RateLimitProperties();
        properties.setRateLimitRpm(rpm);
        return new GatewayAuthFilter(jwtService, properties, objectMapper);
    }

    private AtomicReference<ServerWebExchange> chain() {
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();
        GatewayFilterChain chain = exchange -> {
            captured.set(exchange);
            return Mono.empty();
        };
        ServerWebExchange[] holder = new ServerWebExchange[1];
        return captured;
    }

    @Test
    void testProtectedPathWithoutTokenReturns401() {
        GatewayAuthFilter filter = filter(120);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/chat/plugins").build());
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, next(captured)).block();

        assertThat(captured.get()).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("UNAUTHORIZED");
    }

    @Test
    void testRefreshTokenCannotAccessApi() {
        GatewayAuthFilter filter = filter(120);
        String refresh = jwtService.createRefreshToken(1L, 1L, "admin");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/chat/plugins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + refresh).build());
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, next(captured)).block();

        assertThat(captured.get()).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void testValidTokenInjectsContextAndStripsSpoofedHeaders() {
        GatewayAuthFilter filter = filter(120);
        String token = jwtService.createAccessToken(7L, 3L, "alice");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-Nexus-User-Id", "999")
                        .header("X-Nexus-Tenant-Id", "999")
                        .header("X-Nexus-Plugin-Key", "leak")
                        .build());
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, next(captured)).block();

        ServerWebExchange forwarded = captured.get();
        assertThat(forwarded).isNotNull();
        HttpHeaders headers = forwarded.getRequest().getHeaders();
        assertThat(headers.getFirst("X-Nexus-User-Id")).isEqualTo("7");
        assertThat(headers.getFirst("X-Nexus-Tenant-Id")).isEqualTo("3");
        assertThat(headers.getFirst("X-Nexus-User-Name")).isEqualTo("alice");
        assertThat(headers.getFirst("X-Nexus-Trace-Id")).isNotBlank();
        assertThat(headers.getFirst("X-Nexus-Plugin-Key")).isNull();
        assertThat(exchange.getResponse().getHeaders().getFirst("X-Nexus-Trace-Id")).isNotBlank();
    }

    @Test
    void testPublicLoginPathPassesWithoutToken() {
        GatewayAuthFilter filter = filter(120);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/auth/login").build());
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, next(captured)).block();

        assertThat(captured.get()).isNotNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-Nexus-User-Id")).isNull();
    }

    @Test
    void testLlmPathPassesWithPluginKeyAndNoJwt() {
        GatewayAuthFilter filter = filter(120);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/llm/v1/chat/completions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer plugin-key")
                        .header("X-Nexus-User-Id", "spoof")
                        .build());
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, next(captured)).block();

        HttpHeaders headers = captured.get().getRequest().getHeaders();
        assertThat(headers.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer plugin-key");
        assertThat(headers.getFirst("X-Nexus-User-Id")).isNull();
    }

    @Test
    void testRateLimitReturns429() {
        GatewayAuthFilter filter = filter(2);
        String token = jwtService.createAccessToken(5L, 1L, "bob");

        for (int index = 0; index < 2; index++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/v1/chat/plugins")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).build());
            AtomicReference<ServerWebExchange> captured = new AtomicReference<>();
            filter.filter(exchange, next(captured)).block();
            assertThat(captured.get()).isNotNull();
        }

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/chat/plugins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).build());
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();
        filter.filter(exchange, next(captured)).block();

        assertThat(captured.get()).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("RATE_LIMITED");
    }

    private GatewayFilterChain next(AtomicReference<ServerWebExchange> captured) {
        return exchange -> {
            captured.set(exchange);
            return Mono.empty();
        };
    }
}