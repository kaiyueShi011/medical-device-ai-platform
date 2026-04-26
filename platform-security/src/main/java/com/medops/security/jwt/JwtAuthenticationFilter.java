package com.medops.security.jwt;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
/**
 * JWT 认证过滤器 —— 在每个 HTTP 请求中验证 Bearer Token 并建立 Spring Security 上下文。
 *
 * <p>继承 OncePerRequestFilter 确保每个请求只执行一次（避免 forward 时重复认证）。
 * 认证流程：提取 Token → 验证签名/有效期 → 解析 userId+role → 写入 SecurityContext。
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider; // JWT 解析和验证

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request); // 从 Authorization 头提取 Bearer Token
        if (token != null && jwtTokenProvider.validateToken(token)) {
            try {
                String userId = jwtTokenProvider.getUserIdFromToken(token); // JWT subject
                String role = jwtTokenProvider.getRoleFromToken(token);     // 用户角色
                // 构建 Spring Security Authentication（含 ROLE_ 前缀的 Authority）
                var auth = new UsernamePasswordAuthenticationToken(
                        userId, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + role)));
                // 写入线程本地的 SecurityContext，RbacService 后续从此获取当前用户
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (Exception e) {
                log.error("Could not set user authentication: {}", e.getMessage());
                // 解析失败时不中断请求链，SecurityConfig 的授权规则会拒绝未认证请求
            }
        }
        filterChain.doFilter(request, response); // 继续执行后续过滤器
    }

    /** 从 Authorization 请求头提取 Token，格式：Authorization: Bearer <jwt_token> */
    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7); // 截去 "Bearer " 前缀（7个字符）
        }
        return null;
    }
}
