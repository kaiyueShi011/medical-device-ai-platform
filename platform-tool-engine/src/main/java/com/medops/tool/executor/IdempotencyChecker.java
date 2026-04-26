package com.medops.tool.executor;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;

/**
 * 幂等性检查器 —— 基于 Redis SET NX 防止非幂等工具在时间窗口内重复执行。
 *
 * <p>原理：首次调用时以（userId+toolName+params哈希）为 Key 写入 Redis（SET NX），
 * 5 分钟内相同 Key 再次写入时返回 false（已存在），认定为重复调用。
 *
 * <p>适用场景：只对 {@code idempotent=false} 的工具（如创建工单、重启服务）检查，
 * 查询类工具（idempotent=true）天然幂等，无需检查。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IdempotencyChecker {

    private final StringRedisTemplate redisTemplate;
    // 幂等性检查的时间窗口：5 分钟内相同参数的调用视为重复
    private static final Duration WINDOW = Duration.ofMinutes(5);

    /**
     * 检查此次调用是否为重复执行。
     * 使用 Redis SET NX（仅当 Key 不存在时设置）实现原子性检查，避免竞态条件。
     *
     * @return true=是重复调用（应该拒绝），false=首次调用（允许执行）
     */
    public boolean isDuplicate(String userId, String toolName, Map<String, Object> params) {
        String key = buildKey(userId, toolName, params);
        // setIfAbsent = Redis SET NX EX：Key 不存在时设置（返回 true），已存在时跳过（返回 false）
        Boolean wasSet = redisTemplate.opsForValue().setIfAbsent(key, "1", WINDOW);
        boolean isDuplicate = Boolean.FALSE.equals(wasSet); // wasSet=false 表示 Key 已存在 = 重复
        if (isDuplicate) {
            log.warn("Idempotency check: duplicate tool call detected userId={} tool={}", userId, toolName);
        }
        return isDuplicate;
    }

    /**
     * 构建幂等性检查的 Redis Key。
     * 使用参数 hashCode 而非参数 JSON，避免参数序列化开销，但存在极小的哈希碰撞风险。
     */
    private String buildKey(String userId, String toolName, Map<String, Object> params) {
        int paramsHash = params != null ? params.hashCode() : 0;
        return String.format("idempotency:%s:%s:%d", userId, toolName, paramsHash);
    }
}
