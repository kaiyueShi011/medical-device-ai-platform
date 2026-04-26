package com.medops.persistence.repository;

import com.medops.persistence.entity.KnowledgeChunkEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;

/**
 * 知识库分片 Repository，提供基于 pgvector 的向量语义检索和 PostgreSQL 全文检索。
 * 这是 RAG（检索增强生成）流水线的核心数据访问层。
 */
@Repository
public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunkEntity, String> {

    /**
     * 全库语义相似度检索，使用 pgvector 的 <=> 余弦距离运算符。
     * queryVector 需传入已序列化为字符串的向量（如 "[0.1, 0.2, ...]"），
     * CAST 将字符串转换为 vector 类型。
     * 返回余弦距离最小（语义最相近）的 topK 条记录，用于无类型限制的全库检索
     */
    @Query(value = """
            SELECT * FROM knowledge_chunk
            ORDER BY embedding <=> CAST(:queryVector AS vector)
            LIMIT :topK
            """, nativeQuery = true)
    List<KnowledgeChunkEntity> findSimilar(
            @Param("queryVector") String queryVector,
            @Param("topK") int topK);

    /**
     * 限定文档类型的语义检索，在语义相似度基础上增加 doc_type 过滤。
     * 用于 Agent 需要针对特定文档类型（如仅查 SOP 或仅查故障案例）检索时，
     * 提高检索精准度并减少噪音
     */
    @Query(value = """
            SELECT * FROM knowledge_chunk
            WHERE doc_type = :docType
            ORDER BY embedding <=> CAST(:queryVector AS vector)
            LIMIT :topK
            """, nativeQuery = true)
    List<KnowledgeChunkEntity> findSimilarByType(
            @Param("queryVector") String queryVector,
            @Param("docType") String docType,
            @Param("topK") int topK);

    /**
     * PostgreSQL 全文检索，使用 'simple' 分词配置（不依赖特定语言词典）。
     * - to_tsvector 将 content 转为全文搜索向量
     * - plainto_tsquery 将查询字符串转为查询向量（自动处理空格为 AND 逻辑）
     * - ts_rank 按相关性评分排序，优先返回关键词命中更多的结果
     * 与向量检索互补：向量检索捕获语义相似，全文检索精确匹配关键词
     */
    @Query(value = """
            SELECT * FROM knowledge_chunk
            WHERE to_tsvector('simple', content) @@ plainto_tsquery('simple', :query)
            ORDER BY ts_rank(to_tsvector('simple', content), plainto_tsquery('simple', :query)) DESC
            LIMIT :topK
            """, nativeQuery = true)
    List<KnowledgeChunkEntity> fullTextSearch(
            @Param("query") String query,
            @Param("topK") int topK);

    /** 按 chunkIndex 顺序返回文档的所有分片，用于文档内容重建和管理界面展示 */
    List<KnowledgeChunkEntity> findByDocIdOrderByChunkIndex(String docId);

    /** 删除文档的所有分片，在删除 KnowledgeDocumentEntity 时调用，确保孤儿分片被清理 */
    void deleteByDocId(String docId);
}
