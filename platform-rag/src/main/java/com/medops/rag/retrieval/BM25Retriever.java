package com.medops.rag.retrieval;

import com.medops.persistence.entity.KnowledgeChunkEntity;
import com.medops.persistence.repository.KnowledgeChunkRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * BM25Retriever —— 基于 PostgreSQL 全文检索的关键词召回器。
 *
 * <p>与 VectorRetriever 互补：向量检索擅长语义模糊匹配，BM25 擅长精确关键词覆盖。
 * 例如查询中包含特定型号编号（"E-7823"）时，向量相似度可能找不到完全匹配的片段，
 * 但 BM25 的词频权重会优先召回包含该编号的文档。
 * 失败时静默返回空列表，确保 RetrievalFuser 即使只有向量结果也能正常工作。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BM25Retriever {

    private final KnowledgeChunkRepository chunkRepository;

    /**
     * 使用 PostgreSQL 的 to_tsquery/ts_rank 执行全文检索。
     * 检索失败时（如全文索引未建立）返回空列表而非抛异常，
     * 让 RRF 融合器在只有向量结果的情况下仍能输出结果。
     */
    public List<KnowledgeChunkEntity> retrieve(String query, int topK) {
        try {
            return chunkRepository.fullTextSearch(query, topK);
        } catch (Exception e) {
            log.warn("BM25 full-text search failed: {}", e.getMessage());
            return List.of();
        }
    }
}
