package com.medops.tool.builtin;

import com.medops.common.dto.ToolResult;
import com.medops.common.enums.RiskLevel;
import com.medops.rag.RagService;
import com.medops.rag.retrieval.RankedChunk;
import com.medops.tool.annotation.AgentTool;
import com.medops.tool.annotation.ToolParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 知识库检索工具 —— 将 RAG 服务封装为 Agent 可直接调用的工具集。
 *
 * <p>提供三种检索工具，覆盖不同检索场景：
 * <ul>
 *   <li>search_sop：专门检索 SOP 标准操作流程文档</li>
 *   <li>search_history_cases：检索历史故障案例和解决方案</li>
 *   <li>search_knowledge：综合检索所有类型的知识库文档</li>
 * </ul>
 *
 * <p>Agent 执行计划中通常在设备状态查询之后调用知识检索，
 * 获取操作手册和历史案例辅助诊断。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KnowledgeTool {

    private final RagService ragService; // RAG 服务（混合向量+BM25检索）

    /** 检索 SOP 标准操作流程文档（按文档类型过滤，精准召回操作规程） */
    @AgentTool(
        name = "search_sop",
        description = "在知识库中检索与故障相关的SOP标准操作流程文档",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult searchSop(
            @ToolParam(name = "query", description = "故障描述或关键词", required = true) String query) {
        List<RankedChunk> chunks = ragService.retrieve(query, "SOP", 5); // 最多返回5个 SOP 片段
        return buildResult("search_sop", query, chunks);
    }

    /** 检索历史故障案例库（帮助 Agent 参考历史解决方案，避免重复诊断） */
    @AgentTool(
        name = "search_history_cases",
        description = "在历史工单和故障库中检索相似故障案例及其解决方案",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult searchHistoryCases(
            @ToolParam(name = "query", description = "故障描述", required = true) String query) {
        List<RankedChunk> chunks = ragService.retrieve(query, "FAULT_CASE", 5);
        return buildResult("search_history_cases", query, chunks);
    }

    /** 综合检索所有知识库（SOP + FAQ + 设备手册 + 历史案例），最广泛的检索范围 */
    @AgentTool(
        name = "search_knowledge",
        description = "在全部知识库（SOP、FAQ、设备手册、历史案例）中综合检索",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult searchKnowledge(
            @ToolParam(name = "query", description = "搜索关键词或问题描述", required = true) String query) {
        List<RankedChunk> chunks = ragService.retrieve(query); // 不过滤文档类型
        return buildResult("search_knowledge", query, chunks);
    }

    /**
     * 将检索片段列表格式化为工具返回结果。
     * snippet 截取最多 300 字符，防止工具结果过长影响 LLM 上下文。
     */
    private ToolResult buildResult(String toolName, String query, List<RankedChunk> chunks) {
        if (chunks.isEmpty()) {
            return ToolResult.ok(toolName, Map.of(
                    "query", query, "found", false,
                    "message", "知识库中未找到相关内容，建议人工查阅。"
            ));
        }
        List<Map<String, Object>> results = chunks.stream()
                .map(c -> Map.<String, Object>of(
                        "docTitle", c.getDocTitle(),
                        "section", c.getSection() != null ? c.getSection() : "",
                        "snippet", c.getContent().length() > 300  // 截断过长内容
                                ? c.getContent().substring(0, 300) + "..." : c.getContent(),
                        "score", c.getScore(),   // 相关度分数（RRF 融合后）
                        "docType", c.getDocType() // 文档类型（SOP/FAULT_CASE 等）
                ))
                .collect(Collectors.toList());
        return ToolResult.ok(toolName, Map.of(
                "query", query,
                "found", true,
                "count", results.size(),
                "results", results
        ));
    }
}
