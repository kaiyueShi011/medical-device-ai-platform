package com.medops.audit.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * AuditConfig —— 审计子系统的 Spring 配置类。
 *
 * <p>通过 @EnableAsync 启用异步执行，并为审计写入专门配置隔离的线程池。
 * 与默认 Spring 线程池隔离的原因：审计写入 I/O 密集，若与业务请求共享线程池，
 * 高峰期数据库慢查询可能阻塞请求处理线程，导致雪崩效应。
 */
@Configuration
@EnableAsync
public class AuditConfig {

    /**
     * 审计专用线程池。
     *
     * <p>参数选择依据：
     * - corePoolSize=2：正常情况下审计量不大，2 个常驻线程足够；
     * - maxPoolSize=8：应对突发的高风险操作批量审计；
     * - queueCapacity=500：允许短暂积压而不丢失审计记录；
     * - 超出队列上限时，Spring 默认的 AbortPolicy 会抛出异常，
     *   需结合业务评估是否需要换为 CallerRunsPolicy（降级为同步写入）。
     */
    @Bean("auditTaskExecutor")
    public Executor auditTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(500);
        // 统一线程名前缀，便于在线程转储中快速识别审计线程
        executor.setThreadNamePrefix("audit-");
        executor.initialize();
        return executor;
    }
}
