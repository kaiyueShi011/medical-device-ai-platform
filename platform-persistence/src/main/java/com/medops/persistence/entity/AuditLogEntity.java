package com.medops.persistence.entity;

import io.hypersistence.utils.hibernate.type.json.JsonBinaryType;
import jakarta.persistence.*;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import org.hibernate.annotations.Type;

import java.time.Instant;
import java.util.Map;

/**
 * 操作审计日志实体，记录系统内所有工具调用和关键操作的完整审计轨迹。
 * 使用数据库自增 ID（而非业务 UUID）是因为审计日志只追加不更新，
 * 自增 ID 保证了物理写入顺序与时间顺序一致，便于按序回溯。
 * 支持 @Builder 以便在各层灵活构造日志对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "audit_log")
public class AuditLogEntity {
    /** 数据库自增主键，确保日志物理顺序可靠 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 操作执行者标识，可以是用户 ID、Agent ID 或系统标识 */
    @Column(nullable = false)
    private String actor;

    /** 操作类型，如 TOOL_CALL、APPROVAL_DECISION、SESSION_START 等 */
    @Column(nullable = false)
    private String action;

    /** 被调用的工具名称，与 AgentPlanStepEntity.toolName 对应 */
    @Column(name = "tool_name")
    private String toolName;

    /** 操作涉及的资源类型，如 Device、Alert、Ticket 等 */
    @Column(name = "resource_type")
    private String resourceType;

    @Column(name = "resource_id")
    private String resourceId;

    /** 操作输入参数快照，jsonb 存储用于事后审查 */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> params;

    /** 操作执行结果快照，jsonb 存储，失败时记录错误信息 */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> result;

    /**
     * 操作执行的证据链，jsonb 存储，记录 Agent 做出决策的依据，
     * 例如引用的知识库片段、历史告警等，满足医疗设备可追溯性要求
     */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> evidence;

    /** 分布式追踪 ID，用于关联同一请求链路的所有日志 */
    @Column(name = "trace_id")
    private String traceId;

    /** 关联的 Agent 会话 ID */
    @Column(name = "session_id")
    private String sessionId;

    /** 操作来源 IP，用于安全审计 */
    @Column(name = "ip_address")
    private String ipAddress;

    /** 日志创建时间，updatable=false 保证审计记录不可篡改 */
    @Column(name = "created_at", updatable = false, insertable = true)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
