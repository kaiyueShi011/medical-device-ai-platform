package com.medops.persistence.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

/**
 * 维修工单实体，跟踪设备故障从发现到解决的完整处理流程。
 * 工单通常由 Agent 诊断后自动创建，也可人工创建，
 * 解决后的工单数据会被提炼为 LongTermMemoryEntity 沉淀经验。
 */
@Data
@Entity
@Table(name = "ticket")
public class TicketEntity {
    @Id
    private String id;

    /** 触发本工单的告警 ID，可为空（人工创建时无关联告警） */
    @Column(name = "alert_id")
    private String alertId;

    @Column(name = "device_id")
    private String deviceId;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    /** 工单状态：OPEN（处理中）/ IN_PROGRESS（进行中）/ CLOSED（已关闭） */
    @Column(nullable = false)
    private String status;

    /** 工单优先级：CRITICAL / HIGH / MEDIUM / LOW */
    @Column(nullable = false)
    private String priority;

    /** 负责处理的工程师或团队标识 */
    private String assignee;

    /**
     * 关联的 SOP 文档引用，指向知识库中的操作规程，
     * 为维修人员提供标准处理步骤的直接入口
     */
    @Column(name = "sop_ref")
    private String sopRef;

    /** 问题解决方案描述，关闭工单时填写，TEXT 支持详细说明 */
    @Column(columnDefinition = "TEXT")
    private String resolution;

    /** 工单创建者，可以是用户 ID 或 Agent 标识 */
    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** 工单关闭时间，用于计算 MTTR（平均修复时间） */
    @Column(name = "closed_at")
    private Instant closedAt;
}
