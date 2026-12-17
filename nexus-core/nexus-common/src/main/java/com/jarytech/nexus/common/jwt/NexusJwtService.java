package com.jarytech.nexus.common.jwt;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;

/**
 * 平台 JWT 签发与校验（HS256，access / refresh 双令牌）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
public class NexusJwtService {

    private static final int MIN_SECRET_BYTES = 32;

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final byte[] secret;

    private final String issuer;

    private final long accessTtlSeconds;

    private final long refreshTtlSeconds;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 构造 JWT 服务。
     *
     * @param secret 签名密钥（UTF-8 至少 32 字节）
     * @param issuer 签发者
     * @param accessTtlSeconds access token 有效期（秒）
     * @param refreshTtlSeconds refresh token 有效期（秒）
     */
    public NexusJwtService(String secret, String issuer, long accessTtlSeconds, long refreshTtlSeconds) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("JWT secret must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("JWT issuer must not be blank");
        }
        if (accessTtlSeconds <= 0 || refreshTtlSeconds <= 0) {
            throw new IllegalArgumentException("JWT TTL must be positive");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.issuer = issuer;
        this.accessTtlSeconds = accessTtlSeconds;
        this.refreshTtlSeconds = refreshTtlSeconds;
    }

    /**
     * 签发 access token。
     *
     * @param userId 用户 ID
     * @param tenantId 租户 ID
     * @param username 登录名
     * @return JWT 字符串
     */
    public String createAccessToken(long userId, long tenantId, String username) {
        return createToken(userId, tenantId, username, NexusTokenClaims.TYPE_ACCESS, accessTtlSeconds);
    }

    /**
     * 签发 refresh token。
     *
     * @param userId 用户 ID
     * @param tenantId 租户 ID
     * @param username 登录名
     * @return JWT 字符串
     */
    public String createRefreshToken(long userId, long tenantId, String username) {
        return createToken(userId, tenantId, username, NexusTokenClaims.TYPE_REFRESH, refreshTtlSeconds);
    }

    /**
     * 解析并校验 token。
     *
     * @param token JWT 字符串
     * @param expectedType 期望的 token 类型（access/refresh）
     * @return 声明
     * @throws NexusJwtException 校验失败时抛出
     */
    public NexusTokenClaims parseToken(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            throw new NexusJwtException("token is missing");
        }
        try {
            JWSObject jwsObject = JWSObject.parse(token.trim());
            if (!JWSAlgorithm.HS256.equals(jwsObject.getHeader().getAlgorithm())) {
                throw new NexusJwtException("unsupported JWT algorithm");
            }
            if (!jwsObject.verify(new MACVerifier(secret))) {
                throw new NexusJwtException("invalid JWT signature");
            }
            Map<String, Object> claims = objectMapper.readValue(jwsObject.getPayload().toString(), MAP_TYPE);
            if (!issuer.equals(claims.get("iss"))) {
                throw new NexusJwtException("invalid JWT issuer");
            }
            String tokenType = String.valueOf(claims.get("typ"));
            if (!expectedType.equals(tokenType)) {
                throw new NexusJwtException("invalid token type");
            }
            long expiresAt = asLong(claims.get("exp"), "exp");
            if (expiresAt <= System.currentTimeMillis() / 1000L) {
                throw new NexusJwtException("token expired");
            }
            long userId = asLong(claims.get("uid"), "uid");
            long tenantId = asLong(claims.get("tid"), "tid");
            Object username = claims.get("uname");
            if (username == null) {
                throw new NexusJwtException("missing username claim");
            }
            return new NexusTokenClaims(userId, tenantId, String.valueOf(username), tokenType, expiresAt);
        } catch (NexusJwtException ex) {
            throw ex;
        } catch (JOSEException | java.text.ParseException | java.io.IOException ex) {
            throw new NexusJwtException("invalid JWT: " + ex.getMessage(), ex);
        } catch (RuntimeException ex) {
            throw new NexusJwtException("invalid JWT payload: " + ex.getMessage(), ex);
        }
    }

    public long getAccessTtlSeconds() {
        return accessTtlSeconds;
    }

    public long getRefreshTtlSeconds() {
        return refreshTtlSeconds;
    }

    private String createToken(long userId, long tenantId, String username, String tokenType, long ttlSeconds) {
        long now = System.currentTimeMillis() / 1000L;
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", issuer);
        claims.put("sub", String.valueOf(userId));
        claims.put("uid", userId);
        claims.put("tid", tenantId);
        claims.put("uname", username);
        claims.put("typ", tokenType);
        claims.put("iat", now);
        claims.put("exp", now + ttlSeconds);
        try {
            JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.HS256)
                    .type(JOSEObjectType.JWT)
                    .build();
            Payload payload = new Payload(objectMapper.writeValueAsString(claims));
            JWSObject jwsObject = new JWSObject(header, payload);
            jwsObject.sign(new MACSigner(secret));
            return jwsObject.serialize();
        } catch (JOSEException | com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new NexusJwtException("failed to sign JWT: " + ex.getMessage(), ex);
        }
    }

    private long asLong(Object value, String name) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException ignored) {
                // fall through to error below
            }
        }
        throw new NexusJwtException("invalid numeric claim: " + name);
    }
}