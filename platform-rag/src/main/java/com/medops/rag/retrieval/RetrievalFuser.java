package com.medops.rag.retrieval;

import com.medops.persistence.entity.KnowledgeChunkEntity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * RetrievalFuser —— 使用倒数排名融合（RRF）合并向量检索与 BM25 结果。
 *
 * <p>RRF 的优势：不依赖各检索通道的绝对得分（余弦相似度与 BM25 分值量纲不同，
 * 无法直接相加），只利用排名位置信息，天然避免了分数归一化的困难。
 * K=60 是 RRF 原论文推荐的默认值，在大多数场景下效果稳定。
 * 同时出现在两个检索结果中的片段会获得双重排名奖励，天然实现了"互相印证"逻辑。
 */
@Slf4j
@Component
public class RetrievalFuser {

    /**
     * RRF 平滑参数，控制排名靠后的结果被惩罚的程度。
     * 值越大，排名差异对最终得分的影响越小（结果越均匀）。
     * 60 是原论文的推荐值，实践中 40~80 均可接受。
     */
    private static final double RRF_K = 60.0;

    public List<RankedChunk> fuse(List<KnowledgeChunkEntity> vectorResults,
                                   List<KnowledgeChunkEntity> bm25Results,
                                   int topK) {
        Map<String, double[]> scores = new LinkedHashMap<>(); // id -> [向量RRF得分, BM25 RRF得分]

        // 分配向量检索的排名得分：排名越靠前，1/(K+rank) 越大
        for (int i = 0; i < vectorResults.size(); i++) {
            String id = vectorResults.get(i).getId();
            scores.computeIfAbsent(id, k -> new double[]{0.0, 0.0});
            scores.get(id)[0] = 1.0 / (RRF_K + i + 1);
        }

        // 分配 BM25 检索的排名得分
        for (int i = 0; i < bm25Results.size(); i++) {
            String id = bm25Results.get(i).getId();
            scores.computeIfAbsent(id, k -> new double[]{0.0, 0.0});
            scores.get(id)[1] = 1.0 / (RRF_K + i + 1);
        }

        // 构建 id -> 实体 的映射（两个结果集的并集），bm25 不覆盖已有的 vector 条目
        Map<String, KnowledgeChunkEntity> entityMap = new LinkedHashMap<>();
        vectorResults.forEach(e -> entityMap.put(e.getId(), e));
        bm25Results.forEach(e -> entityMap.putIfAbsent(e.getId(), e));

        // 按两个通道 RRF 得分之和降序排序，取 topK
        return scores.entrySet().stream()
                .sorted((a, b) -> Double.compare(
                        b.getValue()[0] + b.getValue()[1],
                        a.getValue()[0] + a.getValue()[1]))
                .limit(topK)
                .map(entry -> {
                    KnowledgeChunkEntity e = entityMap.get(entry.getKey());
                    double rrfScore = entry.getValue()[0] + entry.getValue()[1];
                    return RankedChunk.builder()
                            .id(e.getId())
                            .docId(e.getDocId())
                            .docTitle(e.getDocTitle())
                            .docType(e.getDocType())
                            .section(e.getSection())
                            .content(e.getContent())
                            .score(rrfScore)
                            .vectorScore(entry.getValue()[0])
                            .bm25Score(entry.getValue()[1])
                            .build();
                })
                .toList();
    }
}
