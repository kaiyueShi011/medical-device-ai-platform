package com.medops.persistence.entity;

import com.medops.persistence.converter.FloatArrayConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

/**
 * 知识库文档分片实体，存储经 RAG 流水线处理后的文档片段及其向量嵌入。
 * 文档在入库时被切分为多个 chunk，每个 chunk 独立存储文本内容和对应的向量表示，
 * 用于语义相似度检索（<=> 余弦距离运算符）。
 */
@Data
@Entity
@Table(name = "knowledge_chunk")
public class KnowledgeChunkEntity {
    @Id
    private String id;

    /** 所属文档 ID，关联 KnowledgeDocumentEntity，删除文档时级联删除其所有 chunk */
    @Column(name = "doc_id", nullable = false)
    private String docId;

    /** 冗余存储文档标题，避免检索时回查文档表，提升 RAG 上下文组装速度 */
    @Column(name = "doc_title", nullable = false)
    private String docTitle;

    /** 文档类型冗余字段，支持按类型过滤语义检索范围（如只查 SOP 类文档） */
    @Column(name = "doc_type", nullable = false)
    private String docType;

    /** 所属章节或标题，便于引用时展示来源位置 */
    private String section;

    /** chunk 在原文档中的顺序索引，用于按顺序重建文档片段 */
    @Column(name = "chunk_index")
    private int chunkIndex;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /**
     * 文本向量嵌入，维度为 1536（对应 text-embedding-ada-002 或同维模型）。
     * 使用 FloatArrayConverter 在 Java float[] 与 PostgreSQL vector 类型之间转换，
     * columnDefinition 指定 pgvector 扩展的原生 vector 类型，支持 <=> 余弦距离运算
     */
    @Convert(converter = FloatArrayConverter.class)
    @Column(columnDefinition = "vector(1536)")
    private float[] embedding;

    /** 本 chunk 的 token 数量，用于 RAG 检索时控制上下文窗口总 token 预算 */
    @Column(name = "token_count")
    private Integer tokenCount;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
