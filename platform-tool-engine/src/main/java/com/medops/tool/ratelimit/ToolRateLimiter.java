package com.medops.tool.ratelimit;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 工具级限流器 —— 基于 Resilience4j 令牌桶算法，防止 Agent 对工具的过度调用。
 *
 * <p>限流粒度为工具粒度（tool-{toolName}），每个工具独立配置限流规则。
 * 限流配置在 application.yml 的 resilience4j.ratelimiter 中定义。
 *
 * <p>设计目的：防止 LLM 在某些异常场景下无限循环调用同一工具，
 * 保护下游数据库和外部 API 不被 Agent 打垮。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ToolRateLimiter {

    private final RateLimiterRegistry rateLimiterRegistry; // Resilience4j 限流器注册表

    /**
     * 尝试获取一个调用许可（令牌桶模型）。
     * 许可不足时立即返回 false（不阻塞），由 ToolExecutor 返回 RATE_LIMIT 错误结果。
     *
     * @param userId   当前用户 ID（当前按工具粒度限流，userId 仅用于日志记录）
     * @param toolName 工具名称（限流器名称 = "tool-" + toolName）
     * @return true=获取成功可以执行，false=令牌耗尽需要拒绝
     */
    public boolean tryAcquire(String userId, String toolName) {
        // 按工具粒度查找或创建限流器（使用默认配置或 yml 中的同名配置）
        String limiterName = "tool-" + toolName;
        RateLimiter limiter = rateLimiterRegistry.rateLimiter(limiterName);
        boolean acquired = limiter.acquirePermission(); // 非阻塞获取令牌
        if (!acquired) {
            log.warn("Rate limit exceeded: userId={}, tool={}", userId, toolName);
        }
        return acquired;
    }
}
