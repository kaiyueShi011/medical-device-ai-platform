package com.medops.memory;

import com.medops.llm.model.ChatMessage;
import com.medops.llm.model.ChatRequest;
import com.medops.llm.routing.LLMRouter;
import com.medops.memory.longterm.LongTermMemory;
import com.medops.memory.shortterm.SessionMemory;
import com.medops.persistence.entity.LongTermMemoryEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 记忆管理器 —— 统一管理 Agent 的短期会话记忆和长期历史记忆。
 *
 * <p>双层记忆架构：
 * <ul>
 *   <li><b>短期记忆</b>（Redis List）：存储当前会话的对话历史，支持多轮上下文</li>
 *   <li><b>长期记忆</b>（PostgreSQL + pgvector）：存储跨会话的设备维修历史，支持语义搜索</li>
 * </ul>
 *
 * <p>摘要压缩机制：当对话历史超过 15 条时，触发 LLM 压缩，
 * 将旧消息总结为摘要存入 Redis，只保留最近 5 条完整消息，防止上下文窗口溢出。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemoryManager {

    // 触发摘要压缩的消息数量阈值（超过此值开始压缩）
    private static final int COMPRESS_THRESHOLD = 15;
    // 压缩后保留的最近消息数量（保留最新对话上下文）
    private static final int PRESERVE_RECENT = 5;
    // Redis 中摘要缓存的 Key 前缀
    private static final String SUMMARY_KEY_PREFIX = "session:summary:";
    // 摘要在 Redis 中的存活时间（24 小时）
    private static final Duration SUMMARY_TTL = Duration.ofHours(24);

    // LLM 摘要压缩的系统提示词：指导 LLM 生成简洁的对话摘要
    private static final String SUMMARIZE_PROMPT = """
            请将以下对话历史总结为一段简洁的摘要。
            要求：
            1. 保留关键信息：用户的核心需求、重要决策、已完成的操作、关键结论
            2. 去除冗余：省略寒暄、重复内容、中间推理过程
            3. 使用第三人称描述，如"用户询问了..."、"系统完成了..."
            4. 摘要长度控制在 300 字以内
            5. 如果存在之前的摘要，请将其与新的对话内容合并总结
            """;

    private final SessionMemory sessionMemory;   // 短期记忆实现（Redis List）
    private final LongTermMemory longTermMemory; // 长期记忆实现（PostgreSQL + pgvector）
    private final LLMRouter llmRouter;           // LLM 调用（用于摘要压缩）
    private final StringRedisTemplate redisTemplate; // Redis 操作（存储摘要）

    // ════════════════════════════════════════════════════════
    // 短期会话记忆（当前会话对话历史）
    // ════════════════════════════════════════════════════════

    /** 追加用户消息到会话历史，并检查是否需要触发摘要压缩 */
    public void addUserMessage(String sessionId, String content) {
        sessionMemory.addMessage(sessionId,
                ChatMessage.builder().role(ChatMessage.Role.USER).content(content).build());
        compressIfNeeded(sessionId); // 每次新增消息后检查是否需要压缩
    }

    /** 追加 Assistant（AI 助手）消息到会话历史 */
    public void addAssistantMessage(String sessionId, String content) {
        sessionMemory.addMessage(sessionId,
                ChatMessage.builder().role(ChatMessage.Role.ASSISTANT).content(content).build());
    }

    /**
     * 获取完整会话历史，若存在摘要则在开头注入 SYSTEM 消息。
     * LLM 通过 SYSTEM 消息了解之前的对话要点，实现长对话记忆。
     */
    public List<ChatMessage> getSessionHistory(String sessionId) {
        List<ChatMessage> history = sessionMemory.getMessages(sessionId);
        String summary = getSummary(sessionId);
        if (summary == null || summary.isBlank()) {
            return history; // 无摘要时直接返回完整历史
        }
        // 将历史摘要作为 SYSTEM 消息注入到对话历史开头
        List<ChatMessage> result = new ArrayList<>();
        result.add(ChatMessage.builder()
                .role(ChatMessage.Role.SYSTEM)
                .content("【以下是本会话之前对话的摘要，请参考】\n" + summary)
                .build());
        result.addAll(history);
        return result;
    }

    /** 清除会话的所有记忆（短期历史 + Redis 摘要），会话结束时调用 */
    public void clearSession(String sessionId) {
        sessionMemory.clear(sessionId);
        redisTemplate.delete(SUMMARY_KEY_PREFIX + sessionId);
        log.debug("Cleared session memory for: {}", sessionId);
    }

    // ════════════════════════════════════════════════════════
    // 摘要压缩（防止上下文窗口溢出）
    // ════════════════════════════════════════════════════════

    /**
     * 检查并触发摘要压缩：消息数 > COMPRESS_THRESHOLD 时执行。
     * 策略：压缩旧消息 → 生成/合并摘要 → 保留最近 PRESERVE_RECENT 条完整消息
     */
    private void compressIfNeeded(String sessionId) {
        int size = sessionMemory.size(sessionId);
        if (size <= COMPRESS_THRESHOLD) return; // 未超过阈值，不需要压缩

        List<ChatMessage> allMessages = sessionMemory.getMessages(sessionId);
        // 计算压缩截止点：从头部开始，保留尾部 PRESERVE_RECENT 条消息
        int compressEnd = allMessages.size() - PRESERVE_RECENT;
        // 不在 TOOL 消息的中间截断（TOOL 消息需要与前一条 ASSISTANT 消息配对）
        while (compressEnd < allMessages.size()
                && allMessages.get(compressEnd).getRole() == ChatMessage.Role.TOOL) {
            compressEnd--;
        }
        if (compressEnd <= 0) return; // 无法安全截断，跳过

        List<ChatMessage> toCompress = allMessages.subList(0, compressEnd);
        String existingSummary = getSummary(sessionId); // 获取已有摘要（增量合并）
        String newSummary = callLlmCompress(toCompress, existingSummary); // 调用 LLM 生成摘要

        if (newSummary != null && !newSummary.isBlank()) {
            setSummary(sessionId, newSummary); // 更新 Redis 中的摘要
            // 重建 Redis 列表：清除旧记录，只写入最近 PRESERVE_RECENT 条消息
            sessionMemory.clear(sessionId);
            List<ChatMessage> remaining = allMessages.subList(compressEnd, allMessages.size());
            for (ChatMessage msg : remaining) {
                sessionMemory.addMessage(sessionId, msg);
            }
            log.info("[MemoryManager] session={} 摘要压缩完成，压缩了 {} 条，保留 {} 条",
                    sessionId, toCompress.size(), remaining.size());
        }
    }

    /**
     * 调用 LLM 生成对话摘要。
     * 若存在历史摘要，将其与新对话合并，实现滚动摘要（Rolling Summary）。
     * temperature=0.1 以生成稳定、信息密度高的摘要。
     */
    private String callLlmCompress(List<ChatMessage> messages, String existingSummary) {
        try {
            StringBuilder sb = new StringBuilder();
            // 若有历史摘要，先附上，让 LLM 与新对话合并总结
            if (existingSummary != null && !existingSummary.isBlank()) {
                sb.append("【之前的对话摘要】\n").append(existingSummary).append("\n\n");
            }
            sb.append("【需要总结的新对话】\n");
            for (ChatMessage msg : messages) {
                if (msg.getContent() != null && !msg.getContent().isBlank()) {
                    // 格式：「角色: 内容」，跳过空消息（如工具调用中间状态）
                    sb.append(roleLabel(msg.getRole())).append(": ").append(msg.getContent()).append("\n");
                }
            }
            ChatRequest request = ChatRequest.builder()
                    .systemPrompt(SUMMARIZE_PROMPT)
                    .message(ChatMessage.builder()
                            .role(ChatMessage.Role.USER)
                            .content(sb.toString())
                            .build())
                    .temperature(0.1)  // 低 temperature，确保摘要内容准确不随机
                    .maxTokens(512)    // 摘要长度上限 512 token（对应约 300 中文字）
                    .build();
            return llmRouter.chat(request).getContent();
        } catch (Exception e) {
            log.warn("[MemoryManager] 摘要压缩失败: {}", e.getMessage());
            return existingSummary; // 压缩失败时保留旧摘要，不丢失已有信息
        }
    }

    /** 从 Redis 读取会话摘要 */
    private String getSummary(String sessionId) {
        return redisTemplate.opsForValue().get(SUMMARY_KEY_PREFIX + sessionId);
    }

    /** 将摘要写入 Redis，设置 24 小时 TTL（过期自动清除，节省内存） */
    private void setSummary(String sessionId, String summary) {
        redisTemplate.opsForValue().set(SUMMARY_KEY_PREFIX + sessionId, summary, SUMMARY_TTL);
    }

    /** 将消息角色转换为可读中文标签（用于摘要压缩提示词） */
    private static String roleLabel(ChatMessage.Role role) {
        return switch (role) {
            case USER -> "用户";
            case ASSISTANT -> "助手";
            case SYSTEM -> "系统";
            case TOOL -> "工具";
        };
    }

    // ════════════════════════════════════════════════════════
    // 长期记忆（跨会话的设备维修历史）
    // ════════════════════════════════════════════════════════

    /**
     * 将本次维修记录写入长期记忆（PostgreSQL）。
     * 供 KnowledgeAgent 在下次相似故障时通过语义搜索召回。
     */
    public void recordRepair(String deviceId, String alertType, String faultType,
                              String rootCause, String resolution,
                              String sessionId, String ticketId) {
        LongTermMemoryEntity entry = LongTermMemoryEntity.builder()
                .id(UUID.randomUUID().toString())
                .deviceId(deviceId)
                .alertType(alertType)
                .faultType(faultType)
                .rootCause(rootCause)     // 根因分析
                .resolution(resolution)   // 解决方案
                .sessionId(sessionId)
                .ticketId(ticketId)
                .build();
        longTermMemory.store(entry);
    }

    /**
     * 语义搜索相似历史案例（基于 pgvector 余弦相似度）。
     *
     * @param query    查询描述（当前故障描述）
     * @param deviceId 可选设备 ID 过滤（优先召回同型号设备的历史案例）
     * @param topK     返回最相似的 K 条记录
     */
    public List<LongTermMemoryEntity> recallSimilarCases(String query, String deviceId, int topK) {
        return longTermMemory.search(query, deviceId, topK);
    }

    /**
     * 将历史案例格式化为 LLM 可读的上下文文本块。
     * 格式清晰便于 LLM 参考历史解决方案，提升诊断准确性。
     */
    public String buildLongTermContextBlock(List<LongTermMemoryEntity> cases) {
        if (cases.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("【历史相似案例】\n\n");
        for (int i = 0; i < cases.size(); i++) {
            LongTermMemoryEntity c = cases.get(i);
            sb.append(String.format("[历史案例%d] 设备: %s | 故障: %s\n根因: %s\n解决方案: %s\n\n",
                    i + 1, c.getDeviceId(), c.getFaultType(), c.getRootCause(), c.getResolution()));
        }
        return sb.toString();
    }
}
