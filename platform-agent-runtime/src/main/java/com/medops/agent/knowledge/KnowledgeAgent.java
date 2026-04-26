package com.medops.agent.knowledge;

import com.medops.agent.fsm.AgentContext;
import com.medops.common.dto.CitationDto;
import com.medops.memory.MemoryManager;
import com.medops.persistence.entity.LongTermMemoryEntity;
import com.medops.rag.RagService;
import com.medops.rag.citation.CitationBuilder;
import com.medops.rag.retrieval.RankedChunk;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 知识 Agent —— 整合 RAG 检索和长期记忆召回，为 Planner 和结论合成提供知识上下文。
 *
 * <p>双源知识检索：
 * <ul>
 *   <li><b>RAG 检索</b>：从知识库（操作手册、SOP、FAQ）中检索相关文档片段</li>
 *   <li><b>长期记忆</b>：从历史维修记录中召回相似故障案例及其解决方案</li>
 * </ul>
 *
 * <p>检索结果通过 {@link KnowledgeContext#combined()} 拼接为统一上下文文本块，
 * 注入 PlannerAgent 的提示词和结论合成步骤，提升诊断准确性。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KnowledgeAgent {

    private final RagService ragService;         // RAG 服务（混合向量+BM25检索）
    private final CitationBuilder citationBuilder; // 将检索片段转换为引用来源 DTO
    private final MemoryManager memoryManager;   // 长期记忆管理（历史维修案例）

    /**
     * 检索相关知识，返回包含 RAG 块和历史案例的知识上下文。
     * 同时将引用来源填充到 AgentContext，最终随 AgentResponse 返回给前端。
     *
     * @param context Agent 上下文（提取 userMessage 作为检索查询，deviceId 过滤历史案例）
     * @return KnowledgeContext 包含 RAG 和长期记忆的格式化文本块
     */
    public KnowledgeContext retrieve(AgentContext context) {
        String query = context.getUserMessage();

        // 1. 向量+BM25 混合检索知识库文档片段
        List<RankedChunk> ragChunks = ragService.retrieve(query);
        // 将检索片段转换为引用来源 DTO，写入 context（前端用于展示知识库引用）
        List<CitationDto> citations = citationBuilder.build(ragChunks);
        context.getCitations().addAll(citations);
        String ragContextBlock = ragService.buildContextBlock(ragChunks);

        // 2. 从历史维修记录中召回相似案例（最多3条，优先匹配同设备历史）
        List<LongTermMemoryEntity> historicalCases =
                memoryManager.recallSimilarCases(query, context.getDeviceId(), 3);
        String ltmContextBlock = memoryManager.buildLongTermContextBlock(historicalCases);

        log.info("KnowledgeAgent retrieved {} RAG chunks, {} historical cases for session {}",
                ragChunks.size(), historicalCases.size(), context.getSessionId());

        return new KnowledgeContext(ragContextBlock, ltmContextBlock, ragChunks.size(), historicalCases.size());
    }

    /**
     * 知识上下文值对象：封装 RAG 检索结果和长期记忆召回结果。
     *
     * @param ragContextBlock  知识库文档片段的格式化文本（带来源标注和相关度分数）
     * @param ltmContextBlock  历史维修案例的格式化文本（带设备信息和解决方案）
     * @param ragHits          RAG 检索命中的文档片段数量
     * @param ltmHits          历史案例召回的数量
     */
    public record KnowledgeContext(String ragContextBlock, String ltmContextBlock,
                                    int ragHits, int ltmHits) {
        /**
         * 将两个知识源合并为统一的上下文文本块，注入到 LLM 提示词中。
         * 不为空时才追加，避免向 LLM 传入空白内容。
         */
        public String combined() {
            StringBuilder sb = new StringBuilder();
            if (!ragContextBlock.isBlank()) sb.append(ragContextBlock).append("\n");
            if (!ltmContextBlock.isBlank()) sb.append(ltmContextBlock);
            return sb.toString();
        }
    }
}
