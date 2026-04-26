package com.medops.rag.citation;

import com.medops.common.dto.CitationDto;
import com.medops.rag.retrieval.RankedChunk;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * CitationBuilder —— 将检索结果转换为 AI 回复中可引用的标准引用对象。
 *
 * <p>引用的作用是让终端用户（工程师/医疗人员）能够追溯 AI 诊断结论的知识来源，
 * 这是医疗器械 AI 应用监管合规（如 FDA 510(k) 中的可解释性要求）的关键环节。
 * snippet 截断为 200 字符，目的是在界面上提供足够的上下文预览，
 * 同时避免将整块原文嵌入响应体导致 payload 过大。
 */
@Component
public class CitationBuilder {

    /** 引用摘要的最大字符数，超出后追加省略号提示用户查看完整文档 */
    private static final int SNIPPET_MAX_LEN = 200;

    /**
     * 将排序后的知识片段列表转换为引用 DTO 列表。
     * 列表顺序保持与 rankedChunks 一致（已按 RRF 得分降序），
     * 第一条引用对应可信度最高的知识来源。
     */
    public List<CitationDto> build(List<RankedChunk> rankedChunks) {
        return rankedChunks.stream()
                .map(chunk -> CitationDto.builder()
                        .docId(chunk.getDocId())
                        .docTitle(chunk.getDocTitle())
                        .section(chunk.getSection())
                        .snippet(truncate(chunk.getContent(), SNIPPET_MAX_LEN))
                        .score(chunk.getScore())
                        .build())
                .toList();
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }
}
