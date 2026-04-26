package com.medops.rag.retrieval;

import com.medops.persistence.entity.KnowledgeChunkEntity;
import com.medops.persistence.repository.KnowledgeChunkRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * VectorRetriever —— 基于 pgvector 余弦相似度的向量检索器。
 *
 * <p>负责将查询向量转换为 pgvector 字符串格式并委托给 Repository 执行 ANN 检索。
 * 向量转字符串的原因：JPA 的 @Query 无法直接绑定 float[] 到 pgvector 操作符（<=>），
 * 因此以字符串形式传入，由数据库驱动解析为向量类型。
 * 提供按文档类型过滤的变体（retrieveByType），用于在特定知识库分区（如"维修手册"）内缩小检索范围。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VectorRetriever {

    private final KnowledgeChunkRepository chunkRepository;

    /**
     * 全库向量检索，返回与查询向量余弦距离最近的 topK 个片段。
     */
    public List<KnowledgeChunkEntity> retrieve(float[] queryEmbedding, int topK) {
        String vectorStr = toVectorString(queryEmbedding);
        return chunkRepository.findSimilar(vectorStr, topK);
    }

    /**
     * 限定文档类型的向量检索，适用于需要精确限定知识范围的场景
     * （例如只在"故障代码手册"中查找，避免召回无关的安装指南片段）。
     */
    public List<KnowledgeChunkEntity> retrieveByType(float[] queryEmbedding, String docType, int topK) {
        String vectorStr = toVectorString(queryEmbedding);
        return chunkRepository.findSimilarByType(vectorStr, docType, topK);
    }

    /** 将 float[] 序列化为 pgvector 期望的字符串格式 "[f1,f2,...]" */
    private String toVectorString(float[] embedding) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < embedding.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(embedding[i]);
        }
        sb.append("]");
        return sb.toString();
    }
}
