package com.medops.common.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 知识库引用来源 DTO —— 表示 RAG 检索结果中的单个文档引用。
 *
 * <p>由 CitationBuilder 从 RankedChunk 转换生成，随 AgentResponse 返回给前端，
 * 前端用于展示 AI 诊断结论的知识库来源，增强可信度和可追溯性。
 */
@Data
@Builder
public class CitationDto {
    private String docTitle;  // 来源文档标题（如"XR-500 操作手册 v2.3"）
    private String section;   // 文档章节（如"第3章 故障排查"）
    private String snippet;   // 内容摘要（截取最多200字符，供前端预览）
    private double score;     // 相关度分数（RRF 融合后的得分，越高越相关）
    private String docId;     // 文档 ID（用于前端跳转查看完整文档）
}
