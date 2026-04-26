package com.medops.security.config;

import com.medops.security.jwt.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
/**
 * Spring Security 配置 —— 定义 HTTP 端点的认证和授权规则。
 *
 * <p>安全策略：
 * <ul>
 *   <li>无状态（STATELESS）：不使用 Session，每次请求通过 JWT Token 认证</li>
 *   <li>禁用 CSRF：RESTful API + JWT 不依赖 Cookie，CSRF 攻击向量不存在</li>
 *   <li>JwtAuthenticationFilter 在 UsernamePasswordAuthenticationFilter 之前执行</li>
 * </ul>
 */
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable()) // RESTful+JWT 场景无需 CSRF 保护
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS)) // 无状态，不创建 Session
            .authorizeHttpRequests(auth -> auth
                // 公开端点：登录、健康检查、Swagger 文档（无需 Token）
                .requestMatchers("/api/auth/**", "/actuator/health",
                                 "/v3/api-docs/**", "/swagger-ui/**").permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN") // 管理员专属端点
                .anyRequest().authenticated() // 其他端点需要有效 JWT Token
            )
            // JWT 过滤器先于 UsernamePassword 过滤器执行（处理 Authorization: Bearer 头）
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
