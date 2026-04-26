package com.medops.persistence.entity;

import com.medops.persistence.converter.FloatArrayConverter;
import io.hypersistence.utils.hibernate.type.json.JsonBinaryType;
import jakarta.persistence.*;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import org.hibernate.annotations.Type;

import java.time.Instant;
import java.util.List;

/**
 * Agent 长期记忆实体，存储历史故障诊断经验和解决方案，构成设备运维知识积累。
 * 区别于 KnowledgeChunkEntity（来自外部导入文档），本实体由 Agent 成功解决故障后自动写入，
 * 形成随时间增长的设备专属经验库。通过向量相似度检索支持 Agent 调用历史经验辅助诊断。
 * 支持 @Builder 以便 Agent 服务层便捷构造记忆对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "long_term_memory")
public class LongTermMemoryEntity {
    @Id
    private String id;

    /** 关联设备 ID，为空表示通用经验（不特定于某设备） */
    @Column(name = "device_id")
    private String deviceId;

    /** 故障类型分类，用于结构化检索和统计分析 */
    @Column(name = "fault_type")
    private String faultType;

    /** 触发此次故障的告警类型，与 AlertEntity.alertType 对应 */
    @Column(name = "alert_type")
    private String alertType;

    /** 根本原因分析结论，TEXT 支持详细的诊断描述 */
    @Column(name = "root_cause", columnDefinition = "TEXT")
    private String rootCause;

    /** 解决方案描述，供后续遇到相似问题的 Agent 参考 */
    @Column(columnDefinition = "TEXT")
    private String resolution;

    /** 产生本条记忆的 Agent 会话 ID，用于追溯诊断过程 */
    @Column(name = "session_id")
    private String sessionId;

    /** 关联的工单 ID，便于将经验与实际维修记录关联 */
    @Column(name = "ticket_id")
    private String ticketId;

    /**
     * 标签列表，jsonb 存储字符串数组，用于关键词过滤和分类索引。
     * 使用 jsonb 而非关联表，简化写入并支持灵活的标签扩展
     */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private List<String> tags;

    /**
     * 故障描述的向量嵌入，由 root_cause + resolution 文本生成，维度 1536。
     * 使用 FloatArrayConverter 映射 pgvector 的 vector 类型，
     * 支持通过 <=> 余弦距离检索语义相似的历史故障案例
     */
    @Convert(converter = FloatArrayConverter.class)
    @Column(columnDefinition = "vector(1536)")
    private float[] embedding;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
