package com.medops.security.jwt;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.Map;

/**
 * JWT Token 管理器 —— 负责 Token 的生成、解析和校验。
 *
 * <p>使用 HMAC-SHA256 对称签名算法（HS256）：
 * <ul>
 *   <li>Token 载荷（Payload）包含：userId（主体）、username、role</li>
 *   <li>默认有效期 24 小时（86400000ms），可通过配置覆盖</li>
 *   <li>生产环境必须通过 {@code app.jwt.secret} 配置强密钥（≥256 bits）</li>
 * </ul>
 */
@Slf4j
@Component
public class JwtTokenProvider {

    // JWT 签名密钥（生产环境必须通过环境变量注入强随机密钥，不能使用默认值）
    @Value("${app.jwt.secret:medops-default-secret-key-must-be-at-least-256-bits-long}")
    private String jwtSecret;

    // Token 有效期（默认 86400000ms = 24 小时）
    @Value("${app.jwt.expiration-ms:86400000}")
    private long jwtExpirationMs;

    /**
     * 构建 HMAC-SHA256 签名密钥。
     * 将配置字符串 Base64 编码后用于生成 SecretKey，确保密钥长度满足 HS256 要求（≥256 bits）。
     */
    private SecretKey key() {
        byte[] keyBytes = Decoders.BASE64.decode(
                java.util.Base64.getEncoder().encodeToString(jwtSecret.getBytes()));
        return Keys.hmacShaKeyFor(keyBytes);
    }

    /**
     * 生成 JWT Token，包含用户 ID、用户名和角色信息。
     *
     * @param userId   用户唯一标识（作为 JWT subject）
     * @param username 用户名（用于日志展示，不做权限判断）
     * @param role     用户角色（如 "ADMIN"/"ENGINEER"，用于 RBAC 权限控制）
     * @return 签名后的 JWT Token 字符串（格式：header.payload.signature）
     */
    public String generateToken(String userId, String username, String role) {
        return Jwts.builder()
                .subject(userId)                          // JWT subject = 用户 ID
                .claims(Map.of("username", username, "role", role)) // 自定义声明
                .issuedAt(new Date())                     // 签发时间
                .expiration(new Date(System.currentTimeMillis() + jwtExpirationMs)) // 过期时间
                .signWith(key())                          // HMAC-SHA256 签名
                .compact();                               // 序列化为 JWT 字符串
    }

    /**
     * 解析并验证 JWT Token，返回声明集合。
     * 若 Token 已过期、签名无效或格式错误，抛出 JwtException。
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(key())         // 使用相同密钥验证签名
                .build()
                .parseSignedClaims(token)  // 解析并验证（过期/签名错误时抛异常）
                .getPayload();             // 返回声明载荷
    }

    /**
     * 校验 Token 有效性（签名、过期时间）。
     * 用于 {@link JwtAuthenticationFilter} 中每次请求的鉴权检查。
     *
     * @return true=有效，false=无效（过期或签名错误）
     */
    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true; // 解析成功即为有效
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("Invalid JWT token: {}", e.getMessage()); // 记录无效 Token 日志
            return false;
        }
    }

    /** 从 Token 中提取用户 ID（JWT subject 字段） */
    public String getUserIdFromToken(String token) {
        return parseToken(token).getSubject();
    }

    /** 从 Token 中提取用户角色（自定义 claim：role 字段） */
    public String getRoleFromToken(String token) {
        return parseToken(token).get("role", String.class);
    }
}
