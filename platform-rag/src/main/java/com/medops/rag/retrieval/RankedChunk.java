package com.medops.rag.retrieval;

import lombok.Builder;
import lombok.Data;

/**
 * RankedChunk —— 经过检索融合与排序后的知识片段。
 *
 * <p>同时携带三个维度的得分，便于下游进行透明度展示和调试：
 * - vectorScore 反映语义相似度（向量空间距离）；
 * - bm25Score 反映词汇匹配度（关键词覆盖率）；
 * - score 是 RRF 融合后的综合排名得分，是最终排序依据。
 * 将分数字段拆开而非只保留 score，是为了让引用生成和日志能看到各通道贡献度。
 */
@Data
@Builder
public class RankedChunk {
    private String id;
    private String docId;
    private String docTitle;
    private String docType;
    /** 文档内的章节标题，用于生成精确引用（如 "第3章 维护规程"） */
    private String section;
    private String content;
    /** RRF 融合后的综合得分，值越大排名越靠前 */
    private double score;
    /** pgvector 余弦相似度得分（来自向量检索通道） */
    private double vectorScore;
    /** BM25 全文检索得分（来自关键词检索通道） */
    private double bm25Score;
}
