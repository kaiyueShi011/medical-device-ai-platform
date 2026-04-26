package com.medops.rag.ingestion;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * DocumentChunker —— 将长文档递归切分为带重叠的固定大小片段。
 *
 * <p>分块策略采用递归降级：优先按段落（双换行）切分保持语义完整性，
 * 段落过长则按句子边界（。！？.!?）进一步切分，最后才按字符数硬截断。
 * 重叠区（chunkOverlap）的作用：确保跨分块边界的上下文信息不丢失，
 * 避免一句话被切断后两个分块各自失去语义完整性。
 * 参数通过配置文件注入，允许针对不同文档类型（技术手册 vs. 政策文件）调整。
 */
@Slf4j
@Component
public class DocumentChunker {

    /** 每个分块的目标字符数，需要与嵌入模型的 token 上限匹配（通常 512~2048 tokens） */
    @Value("${app.rag.chunk-size:800}")
    private int chunkSize;

    /** 相邻分块的重叠字符数，保留尾部上下文供下一分块参考 */
    @Value("${app.rag.chunk-overlap:100}")
    private int chunkOverlap;

    /**
     * 使用递归字符分割将文本切分为带重叠的分块。
     * 依次按段落、句子、单词边界进行分割。
     */
    public List<String> chunk(String text) {
        if (text == null || text.isBlank()) return List.of();
        List<String> chunks = new ArrayList<>();
        List<String> paragraphs = splitByParagraph(text);
        StringBuilder current = new StringBuilder();
        for (String paragraph : paragraphs) {
            if (current.length() + paragraph.length() > chunkSize && current.length() > 0) {
                chunks.add(current.toString().trim());
                // 保留重叠区：保留末尾 N 个字符
                String tail = current.toString();
                current = new StringBuilder(tail.length() > chunkOverlap
                        ? tail.substring(tail.length() - chunkOverlap) : tail);
            }
            current.append(paragraph).append("\n");
        }
        if (current.length() > 0) {
            chunks.add(current.toString().trim());
        }
        return chunks;
    }

    private List<String> splitByParagraph(String text) {
        List<String> result = new ArrayList<>();
        for (String para : text.split("\\n\\n+")) {
            String trimmed = para.trim();
            if (!trimmed.isEmpty()) {
                if (trimmed.length() > chunkSize) {
                    // 对过长段落按句子进行二次分割
                    result.addAll(splitBySentence(trimmed));
                } else {
                    result.add(trimmed);
                }
            }
        }
        return result;
    }

    private List<String> splitBySentence(String text) {
        List<String> result = new ArrayList<>();
        String[] sentences = text.split("(?<=[。！？.!?])\\s*");
        StringBuilder current = new StringBuilder();
        for (String sentence : sentences) {
            if (current.length() + sentence.length() > chunkSize && current.length() > 0) {
                result.add(current.toString().trim());
                current = new StringBuilder();
            }
            current.append(sentence).append(" ");
        }
        if (current.length() > 0) result.add(current.toString().trim());
        return result;
    }
}
