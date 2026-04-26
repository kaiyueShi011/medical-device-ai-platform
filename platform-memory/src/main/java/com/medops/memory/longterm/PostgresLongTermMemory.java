package com.medops.memory.longterm;

import com.medops.llm.routing.LLMRouter;
import com.medops.persistence.entity.LongTermMemoryEntity;
import com.medops.persistence.repository.LongTermMemoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * PostgresLongTermMemory —— 基于 PostgreSQL + pgvector 的长期记忆实现。
 *
 * <p>核心思路：将故障案例的关键文本字段拼接成自然语言描述，通过 LLM 嵌入模型
 * 转换为高维向量，存入 pgvector 列。检索时同样嵌入查询文本，利用 pgvector 的
 * 余弦相似度索引实现语义检索，而非关键词匹配。
 * 嵌入失败时降级为零向量（不阻断存储），检索失败时降级为时间倒序查询，
 * 保证记忆系统的可用性优先于检索精度。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PostgresLongTermMemory implements LongTermMemory {

    private final LongTermMemoryRepository repository;
    private final LLMRouter llmRouter;

    /**
     * 存储一条长期记忆，若尚未生成嵌入则先调用 LLM 嵌入接口。
     *
     * <p>嵌入失败时回退为零向量而非抛异常：零向量会导致语义搜索召回率下降，
     * 但记忆仍会被持久化，后续可通过批量重新嵌入的任务修复。
     */
    @Override
    public void store(LongTermMemoryEntity entry) {
        // 为记忆内容生成向量嵌入
        if (entry.getEmbedding() == null) {
            String text = buildMemoryText(entry);
            try {
                float[] embedding = llmRouter.embed(text);
                entry.setEmbedding(embedding);
            } catch (Exception e) {
                log.warn("Failed to embed long-term memory: {}", e.getMessage());
                // 降级为零向量，不阻断存储流程；零向量意味着此条记忆无法被语义检索到
                entry.setEmbedding(new float[1536]);
            }
        }
        repository.save(entry);
        log.debug("Stored long-term memory for device={} faultType={}", entry.getDeviceId(), entry.getFaultType());
    }

    /**
     * 语义向量检索，嵌入失败时降级为时间倒序查询。
     *
     * <p>降级策略的取舍：时间倒序查询返回最近记录，虽然与查询语义无关，
     * 但对于同一设备的重复故障场景，最近案例往往仍有参考价值。
     */
    @Override
    public List<LongTermMemoryEntity> search(String query, String deviceId, int topK) {
        try {
            float[] queryEmbedding = llmRouter.embed(query);
            String vectorStr = toVectorString(queryEmbedding);
            if (deviceId != null) {
                return repository.findSimilarByDevice(vectorStr, deviceId, topK);
            }
            return repository.findSimilar(vectorStr, topK);
        } catch (Exception e) {
            log.warn("Long-term memory semantic search failed: {}", e.getMessage());
            // 向量检索失败时降级：有 deviceId 则返回该设备最近记录，否则返回空
            if (deviceId != null) {
                return repository.findByDeviceIdOrderByCreatedAtDesc(deviceId)
                        .stream().limit(topK).toList();
            }
            return List.of();
        }
    }

    @Override
    public List<LongTermMemoryEntity> findByDevice(String deviceId) {
        return repository.findByDeviceIdOrderByCreatedAtDesc(deviceId);
    }

    /**
     * 将结构化记忆字段拼接为适合嵌入的自然语言文本。
     * 字段顺序按重要性排列，确保嵌入模型捕捉到最关键的故障语义。
     */
    private String buildMemoryText(LongTermMemoryEntity entry) {
        return String.format("故障类型: %s\n告警类型: %s\n根因: %s\n解决方案: %s",
                entry.getFaultType(), entry.getAlertType(),
                entry.getRootCause(), entry.getResolution());
    }

    /** 将 float[] 转换为 pgvector 期望的字符串格式 "[f1,f2,...]" */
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
