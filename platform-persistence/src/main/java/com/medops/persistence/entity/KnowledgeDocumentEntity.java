package com.medops.persistence.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

/**
 * 知识库文档元数据实体，管理导入平台的知识文档基本信息。
 * 文档本身被切分为多个 KnowledgeChunkEntity 存储，本实体只保存文档级元数据。
 * 删除文档时应同时删除关联的所有 chunk（由 KnowledgeChunkRepository.deleteByDocId 完成）。
 */
@Data
@Entity
@Table(name = "knowledge_document")
public class KnowledgeDocumentEntity {
    @Id
    private String id;

    @Column(nullable = false)
    private String title;

    /**
     * 文档类型：SOP（标准操作规程）、FAQ（常见问题）、故障案例、设备手册等。
     * 该字段被冗余到 KnowledgeChunkEntity 中，支持检索时按类型过滤
     */
    @Column(name = "doc_type", nullable = false)
    private String docType;

    /** 原始文件路径或 S3 对象键，用于追溯文档来源 */
    @Column(name = "source_file")
    private String sourceFile;

    /** 文档版本号，同一文档多版本共存时用于区分，避免旧版内容干扰检索 */
    private String version;

    /** 文档状态：ACTIVE（生效）/ DEPRECATED（已废弃），默认 ACTIVE */
    @Column(nullable = false)
    private String status;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
        if (status == null) status = "ACTIVE";
    }
}
