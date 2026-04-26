package com.medops.persistence.entity;

import com.medops.common.enums.AgentState;
import io.hypersistence.utils.hibernate.type.json.JsonBinaryType;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.Type;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * AI Agent 会话实体，记录一次完整的诊断/运维任务执行上下文。
 * 一个会话对应一次用户发起的 Agent 调用，包含从接收请求到得出结论的全生命周期数据。
 */
@Data
@Entity
@Table(name = "agent_session")
public class AgentSessionEntity {
    @Id
    private String id;

    /** 分布式追踪 ID，用于跨服务链路关联，不可为空 */
    @Column(name = "trace_id", nullable = false)
    private String traceId;

    @Column(name = "user_id")
    private String userId;

    /** 关联的设备 ID，为空表示非设备相关的通用查询 */
    @Column(name = "device_id")
    private String deviceId;

    /** 触发本次会话的告警 ID，由告警驱动时填充 */
    @Column(name = "alert_id")
    private String alertId;

    /** 会话状态，使用枚举字符串存储以保持可读性，初始化为 IDLE */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AgentState state;

    /** 用户原始输入消息，TEXT 类型支持长文本 */
    @Column(name = "user_message", columnDefinition = "TEXT")
    private String userMessage;

    /** Agent 最终结论摘要，仅在会话完成后填充 */
    @Column(columnDefinition = "TEXT")
    private String conclusion;

    /**
     * 引用的知识库条目列表，存储为 jsonb 以支持灵活的结构化引用信息。
     * 使用 JsonBinaryType 映射 PostgreSQL 的 jsonb 类型，支持 JSON 路径查询。
     */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private List<Map<String, Object>> citations;

    /** 执行失败时的错误信息，TEXT 支持堆栈或详细错误描述 */
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    /** 会话创建时间，updatable=false 防止被意外更新 */
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    /** 由 Hibernate 自动维护的最后更新时间 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    /** 会话完成时间，用于统计 Agent 执行耗时 */
    @Column(name = "completed_at")
    private Instant completedAt;

    /** 持久化前设置创建时间与默认状态，避免依赖数据库默认值 */
    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
        if (state == null) state = AgentState.IDLE;
    }
}
