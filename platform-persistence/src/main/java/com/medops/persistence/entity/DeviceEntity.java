package com.medops.persistence.entity;

import io.hypersistence.utils.hibernate.type.json.JsonBinaryType;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.Type;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.Map;

/**
 * 医疗设备实体，管理平台中所有受监控设备的基本信息。
 * 设备是平台的核心资产，告警、会话、工单均以设备为中心组织。
 */
@Data
@Entity
@Table(name = "device")
public class DeviceEntity {
    @Id
    private String id;

    /** 所属站点/医院 ID，支持多站点部署场景 */
    @Column(name = "site_id", nullable = false)
    private String siteId;

    @Column(nullable = false)
    private String name;

    /** 设备型号，用于知识库检索时过滤特定型号的操作手册 */
    private String model;

    /** 设备厂商，结合 model 定位对应维护文档 */
    private String vendor;

    /** 设备状态：ONLINE / OFFLINE / MAINTENANCE / FAULT */
    @Column(nullable = false)
    private String status;

    @Column(name = "ip_address")
    private String ipAddress;

    /** 最近一次心跳时间，用于判断设备是否在线，超时未更新则触发离线告警 */
    @Column(name = "last_heartbeat")
    private Instant lastHeartbeat;

    /**
     * 设备扩展元数据，jsonb 存储设备的非结构化属性，
     * 如序列号、固件版本、安装位置坐标、校准记录等
     */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> metadata;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    /** 由 Hibernate 自动维护，设备信息变更（如状态更新）时自动刷新 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;
}
