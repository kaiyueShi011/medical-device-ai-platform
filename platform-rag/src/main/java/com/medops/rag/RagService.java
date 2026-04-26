package com.medops.rag;

import com.medops.llm.routing.LLMRouter;
import com.medops.rag.citation.CitationBuilder;
import com.medops.rag.retrieval.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * RAG 服务（检索增强生成）—— 知识库混合检索核心。
 *
 * <p>混合检索策略（Hybrid Search）：
 * <ol>
 *   <li><b>向量检索</b>（Semantic Search）：基于 pgvector 余弦相似度，捕捉语义相关内容</li>
 *   <li><b>BM25 全文检索</b>（Keyword Search）：基于词频统计，精确匹配关键词</li>
 *   <li><b>RRF 融合</b>（Reciprocal Rank Fusion）：合并两路结果，取长补短</li>
 * </ol>
 *
 * <p>混合检索比单一方式更鲁棒：向量检索擅长处理同义词和语义变体，
 * BM25 擅长精确匹配专业术语和设备型号。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagService {

    private final LLMRouter llmRouter;           // 用于将查询文本向量化（Embedding）
    private final VectorRetriever vectorRetriever; // 向量检索（pgvector）
    private final BM25Retriever bm25Retriever;   // BM25 全文检索
    private final RetrievalFuser fuser;          // RRF 融合排序
    private final CitationBuilder citationBuilder; // 构建知识库引用来源

    @Value("${app.rag.top-k:10}")
    private int topK; // 最终返回的文档片段数量（默认 10）

    @Value("${app.rag.hybrid-enabled:true}")
    private boolean hybridEnabled; // 是否启用混合检索（可关闭以节省成本）

    /**
     * 默认检索入口，使用配置的 topK 和全文档类型搜索。
     */
    public List<RankedChunk> retrieve(String query) {
        return retrieve(query, null, topK);
    }

    /**
     * 完整检索流程：向量化查询 → 混合检索 → RRF 融合排序 → 返回排序文档片段。
     *
     * @param query   用户查询文本（故障描述或问题）
     * @param docType 可选文档类型过滤（如 "manual"、"sop"）
     * @param k       返回前 K 个最相关片段
     */
    public List<RankedChunk> retrieve(String query, String docType, int k) {
        log.debug("RAG retrieve: query='{}' docType={} topK={}", query, docType, k);

        // ── 第一步：将查询文本向量化 ─────────────────────────────────────
        // 向量化失败时（如 Embedding Provider 故障）降级为纯 BM25 全文检索
        float[] queryEmbedding;
        try {
            queryEmbedding = llmRouter.embed(query);
        } catch (Exception e) {
            log.warn("Embedding failed, falling back to BM25 only: {}", e.getMessage());
            return bm25Only(query, k); // 降级：仅 BM25
        }

        // ── 第二步：向量检索（语义相似度）──────────────────────────────────
        // 检索 k*2 个候选项，给 RRF 融合提供足够的候选池
        var vectorResults = docType != null
                ? vectorRetriever.retrieveByType(queryEmbedding, docType, k * 2) // 按文档类型过滤
                : vectorRetriever.retrieve(queryEmbedding, k * 2);               // 全库检索

        // 若未启用混合检索，仅返回向量检索结果（节省 BM25 计算开销）
        if (!hybridEnabled) {
            return vectorResults.stream()
                    .limit(k)
                    .map(e -> RankedChunk.builder()
                            .id(e.getId()).docId(e.getDocId()).docTitle(e.getDocTitle())
                            .docType(e.getDocType()).section(e.getSection()).content(e.getContent())
                            .score(1.0).build())
                    .toList();
        }

        // ── 第三步：BM25 全文检索（关键词精确匹配）──────────────────────────
        // 同样检索 k*2 个候选项，确保融合池足够大
        var bm25Results = bm25Retriever.retrieve(query, k * 2);

        // ── 第四步：RRF 融合（Reciprocal Rank Fusion）────────────────────
        // 根据两路检索的排名计算融合分数：score = Σ 1/(rank + 60)
        // RRF 对排名靠前的结果赋予更高权重，同时出现在两路中的文档分数翻倍
        var fused = fuser.fuse(vectorResults, bm25Results, k);
        log.debug("RAG retrieve: vectorHits={} bm25Hits={} fusedHits={}",
                vectorResults.size(), bm25Results.size(), fused.size());
        return fused;
    }

    /** 降级方案：Embedding 失败时仅使用 BM25 检索，分数固定为 0.5（标记为低置信度） */
    private List<RankedChunk> bm25Only(String query, int k) {
        return bm25Retriever.retrieve(query, k).stream()
                .limit(k)
                .map(e -> RankedChunk.builder()
                        .id(e.getId()).docId(e.getDocId()).docTitle(e.getDocTitle())
                        .docType(e.getDocType()).section(e.getSection()).content(e.getContent())
                        .score(0.5).build()) // 0.5 表示降级模式下的低置信度分数
                .toList();
    }

    /**
     * 将检索到的文档片段格式化为 LLM 可读的上下文文本块。
     * 包含来源文档标题、章节和相关度分数，帮助 LLM 判断证据可靠性。
     */
    public String buildContextBlock(List<RankedChunk> chunks) {
        if (chunks.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("【知识库检索结果】\n\n");
        for (int i = 0; i < chunks.size(); i++) {
            RankedChunk chunk = chunks.get(i);
            // 格式：[序号] 来源: 文档标题 §章节 (score=相关度分数)\n内容
            sb.append(String.format("[%d] 来源: %s §%s (score=%.3f)\n%s\n\n",
                    i + 1, chunk.getDocTitle(), chunk.getSection(), chunk.getScore(), chunk.getContent()));
        }
        return sb.toString();
    }
}
