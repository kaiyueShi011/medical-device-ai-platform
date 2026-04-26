package com.medops.audit;

import com.medops.persistence.entity.AuditLogEntity;
import com.medops.persistence.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * PostgresAuditLogger —— 基于 PostgreSQL 的审计日志持久化实现。
 *
 * <p>审计写入走独立的线程池（auditTaskExecutor）异步执行，
 * 确保高风险工具调用的主链路延迟不受数据库 I/O 影响。
 * 写入失败时只记录 ERROR 日志而不向上抛异常——审计不能反过来中断业务流程。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PostgresAuditLogger implements AuditLogger {

    private final AuditLogRepository auditLogRepository;

    /**
     * 异步持久化审计事件。
     *
     * <p>使用具名执行器 "auditTaskExecutor" 而非默认线程池，
     * 避免审计 I/O 争抢业务请求的线程资源。
     * actor 为 null 时回退到 "system"，兼容 Agent 自主触发的场景。
     */
    @Override
    @Async("auditTaskExecutor")
    public void log(AuditEvent event) {
        try {
            AuditLogEntity entity = AuditLogEntity.builder()
                    .actor(event.getActor() != null ? event.getActor() : "system")
                    .action(event.getAction())
                    .toolName(event.getToolName())
                    .resourceType(event.getResourceType())
                    .resourceId(event.getResourceId())
                    .params(event.getParams())
                    .result(event.getResult())
                    .evidence(event.getEvidence())
                    .traceId(event.getTraceId())
                    .sessionId(event.getSessionId())
                    .ipAddress(event.getIpAddress())
                    .build();
            auditLogRepository.save(entity);
        } catch (Exception e) {
            // 审计失败不能中断业务，但必须留下可观测的错误信号
            log.error("Failed to write audit log: {}", e.getMessage(), e);
        }
    }
}
