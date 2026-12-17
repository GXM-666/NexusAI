package com.jarytech.nexus.common.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * JWT 服务单元测试。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
class NexusJwtServiceTest {

    private static final String SECRET = "nexusai-test-secret-key-must-be-at-least-32-bytes";

    private NexusJwtService service() {
        return new NexusJwtService(SECRET, "nexusai", 3600, 604800);
    }

    @Test
    void testAccessTokenRoundTrip() {
        NexusJwtService jwt = service();
        String token = jwt.createAccessToken(7L, 1L, "alice");

        NexusTokenClaims claims = jwt.parseToken(token, NexusTokenClaims.TYPE_ACCESS);

        assertThat(claims.userId()).isEqualTo(7L);
        assertThat(claims.tenantId()).isEqualTo(1L);
        assertThat(claims.username()).isEqualTo("alice");
        assertThat(claims.tokenType()).isEqualTo("access");
        assertThat(claims.expiresAtEpochSeconds()).isGreaterThan(System.currentTimeMillis() / 1000L);
    }

    @Test
    void testRefreshTokenCannotBeUsedAsAccessToken() {
        NexusJwtService jwt = service();
        String refresh = jwt.createRefreshToken(7L, 1L, "alice");

        assertThat(jwt.parseToken(refresh, NexusTokenClaims.TYPE_REFRESH).userId()).isEqualTo(7L);
        assertThatThrownBy(() -> jwt.parseToken(refresh, NexusTokenClaims.TYPE_ACCESS))
                .isInstanceOf(NexusJwtException.class)
                .hasMessageContaining("token type");
    }

    @Test
    void testTamperedTokenIsRejected() {
        NexusJwtService jwt = service();
        String token = jwt.createAccessToken(7L, 1L, "alice");
        String tampered = token.substring(0, token.length() - 2) + "xx";

        assertThatThrownBy(() -> jwt.parseToken(tampered, NexusTokenClaims.TYPE_ACCESS))
                .isInstanceOf(NexusJwtException.class);
    }

    @Test
    void testExpiredTokenIsRejected() throws InterruptedException {
        NexusJwtService jwt = new NexusJwtService(SECRET, "nexusai", 1, 1);
        String token = jwt.createAccessToken(7L, 1L, "alice");
        Thread.sleep(1100L);

        assertThatThrownBy(() -> jwt.parseToken(token, NexusTokenClaims.TYPE_ACCESS))
                .isInstanceOf(NexusJwtException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void testWrongSecretOrIssuerIsRejected() {
        String token = service().createAccessToken(7L, 1L, "alice");
        NexusJwtService otherSecret = new NexusJwtService(
                "another-secret-key-that-is-long-enough-123456", "nexusai", 3600, 604800);
        assertThatThrownBy(() -> otherSecret.parseToken(token, NexusTokenClaims.TYPE_ACCESS))
                .isInstanceOf(NexusJwtException.class);
        NexusJwtService otherIssuer = new NexusJwtService(SECRET, "other-issuer", 3600, 604800);
        assertThatThrownBy(() -> otherIssuer.parseToken(token, NexusTokenClaims.TYPE_ACCESS))
                .isInstanceOf(NexusJwtException.class)
                .hasMessageContaining("issuer");
    }

    @Test
    void testShortSecretIsRejected() {
        assertThatThrownBy(() -> new NexusJwtService("too-short", "nexusai", 3600, 600))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void testBlankTokenIsRejected() {
        assertThatThrownBy(() -> service().parseToken("  ", NexusTokenClaims.TYPE_ACCESS))
                .isInstanceOf(NexusJwtException.class);
    }
}