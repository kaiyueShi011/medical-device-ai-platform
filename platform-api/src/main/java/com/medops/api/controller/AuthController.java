package com.medops.api.controller;

import com.medops.security.jwt.JwtTokenProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * AuthController —— JWT 令牌发放的 REST 端点。
 *
 * <p>当前为演示实现：接受任意 userId + role 直接签发 JWT，不验证用户凭证。
 * 生产环境替换路径：在 getToken 中加入用户存储查询 + bcrypt 密码验证，
 * 或集成 OAuth2/OIDC 授权服务器（Spring Authorization Server / Keycloak）。
 * 该端点不需要认证即可访问，需配置在 Spring Security 的白名单中。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Auth", description = "Authentication APIs")
public class AuthController {

    private final JwtTokenProvider jwtTokenProvider;

    /**
     * 发放 JWT 令牌（演示模式，生产环境须替换为真实凭证验证）。
     *
     * <p>userId 默认 "demo-user"、role 默认 "ENGINEER"，便于开发测试时快速获取令牌。
     * 生产环境中此端点应对速率进行限制，防止暴力枚举攻击。
     */
    @PostMapping("/token")
    @Operation(summary = "Get JWT token (demo - no real auth)")
    public ResponseEntity<Map<String, String>> getToken(@RequestBody Map<String, String> body) {
        String userId = body.getOrDefault("userId", "demo-user");
        String role = body.getOrDefault("role", "ENGINEER");
        String token = jwtTokenProvider.generateToken(userId, userId, role);
        return ResponseEntity.ok(Map.of("token", token, "userId", userId, "role", role));
    }
}
