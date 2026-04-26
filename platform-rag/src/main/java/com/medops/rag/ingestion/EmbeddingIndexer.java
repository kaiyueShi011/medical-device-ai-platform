package com.medops.rag.ingestion;

import com.medops.llm.routing.LLMRouter;
import com.medops.persistence.entity.KnowledgeChunkEntity;
import com.medops.persistence.entity.KnowledgeDocumentEntity;
import com.medops.persistence.repository.KnowledgeChunkRepository;
import com.medops.persistence.repository.KnowledgeDocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * EmbeddingIndexer —— 文档分块的向量嵌入与持久化索引器。
 *
 * <p>负责将 DocumentChunker 输出的文本分块批量嵌入并写入 pgvector 存储。
 * 整个流程在一个事务内完成：先删除旧分块，再写入新分块。
 * 这样既支持文档更新（重新索引），又通过事务保证原子性——
 * 即使中途失败也不会出现新旧分块共存的脏状态。
 * 嵌入 API 调用失败时降级为零向量，确保索引流程不因单个分块的嵌入错误而整体回滚。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmbeddingIndexer {

    private final LLMRouter llmRouter;
    private final KnowledgeChunkRepository chunkRepository;
    private final KnowledgeDocumentRepository documentRepository;

    /**
     * 对文档的所有分块执行嵌入并批量写入数据库。
     *
     * <p>先删后写（而非增量更新）的原因：文档内容变更后分块数量和边界都会改变，
     * 增量对比的复杂度远高于全量重建，而 pgvector 的写入性能足以支撑此策略。
     *
     * @return 实际写入的分块数量
     */
    @Transactional
    public int index(KnowledgeDocumentEntity document, List<String> chunks) {
        // 先清除旧版本分块，避免文档更新后新旧分块共存导致检索结果混乱
        chunkRepository.deleteByDocId(document.getId());

        List<KnowledgeChunkEntity> entities = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            String chunk = chunks.get(i);
            float[] embedding;
            try {
                embedding = llmRouter.embed(chunk);
            } catch (Exception e) {
                log.warn("Embedding failed for chunk {}/{}: {}", i + 1, chunks.size(), e.getMessage());
                embedding = new float[1536]; // 退化为零向量
            }

            KnowledgeChunkEntity entity = new KnowledgeChunkEntity();
            entity.setId(UUID.randomUUID().toString());
            entity.setDocId(document.getId());
            entity.setDocTitle(document.getTitle());
            entity.setDocType(document.getDocType());
            entity.setSection(extractSection(chunk));
            entity.setChunkIndex(i);
            entity.setContent(chunk);
            entity.setEmbedding(embedding);
            entity.setTokenCount(estimateTokens(chunk));
            entities.add(entity);

            if (i % 10 == 0) {
                log.debug("Indexed {}/{} chunks for doc {}", i + 1, chunks.size(), document.getId());
            }
        }
        chunkRepository.saveAll(entities);
        log.info("Indexed {} chunks for document {}", entities.size(), document.getId());
        return entities.size();
    }

    private String extractSection(String chunk) {
        // 尝试从第一行识别标题
        String firstLine = chunk.split("\\n")[0].trim();
        if (firstLine.length() <= 100 && (firstLine.matches("^[\\d一二三四五六七八九十]+[.、].*")
                || firstLine.startsWith("#"))) {
            return firstLine.replaceAll("^#+\\s*", "");
        }
        return firstLine.length() <= 60 ? firstLine : firstLine.substring(0, 60) + "...";
    }

    private int estimateTokens(String text) {
        // 粗略估算：中文约 1.5 字符/token，英文约 4 字符/token
        return (int) (text.length() / 2.5);
    }
}
