package com.medops.persistence.entity;

import io.hypersistence.utils.hibernate.type.json.JsonBinaryType;
import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.Type;

/**
 * 医疗设备告警实体，记录设备产生的各类异常事件。
 * 告警可触发 Agent 会话进行自动诊断，status 字段驱动告警生命周期（OPEN -> RESOLVED）。
 */
@Data
@Entity
@Table(name = "alert")
public class AlertEntity {
    @Id
    private String id;

    /** 产生告警的设备 ID */
    @Column(name = "device_id", nullable = false)
    private String deviceId;

    /** 告警类型，如 HARDWARE_FAULT、CONNECTIVITY_LOST、CALIBRATION_ERROR 等 */
    @Column(name = "alert_type", nullable = false)
    private String alertType;

    /** 严重程度：CRITICAL、HIGH、MEDIUM、LOW，影响 Agent 优先级调度 */
    @Column(nullable = false)
    private String severity;

    @Column(nullable = false)
    private String title;

    private String description;

    /** 告警状态：OPEN（处理中）/ RESOLVED（已解决）/ IGNORED（已忽略） */
    @Column(nullable = false)
    private String status;

    /** 告警实际发生时间，与 createdAt 区分（createdAt 为记录写入时间） */
    @Column(name = "occurred_at")
    private Instant occurredAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    /**
     * 告警附加元数据，存为 jsonb 以容纳不同类型告警的扩展信息，
     * 例如传感器读数、错误码、设备快照等
     */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> metadata;

    /** 记录写入时间，updatable=false 防止被意外修改 */
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;
}
