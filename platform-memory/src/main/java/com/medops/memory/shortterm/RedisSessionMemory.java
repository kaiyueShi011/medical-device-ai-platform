package com.medops.memory.shortterm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.medops.llm.model.ChatMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * RedisSessionMemory —— 基于 Redis List 的会话短期记忆实现。
 *
 * <p>选用 Redis 的原因：会话消息需要跨实例共享（水平扩容场景）且对持久性要求不高，
 * Redis 的 List + TTL 结构天然契合这种"有限窗口、自动过期"的语义。
 * 每条消息序列化为 JSON 字符串存入 List，读取时按序反序列化——简单但需注意
 * 消息数量膨胀的问题，因此引入 MAX_MESSAGES 滑动窗口截断。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisSessionMemory implements SessionMemory {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    private static final String KEY_PREFIX = "session:messages:";
    /** 24 小时无操作后自动过期，防止 Redis 内存因遗弃会话无限增长 */
    private static final Duration TTL = Duration.ofHours(24);
    /** 上下文窗口上限：超过此数量的旧消息会被滑动截断，避免 LLM 输入 token 超限 */
    private static final int MAX_MESSAGES = 50;

    @Override
    public void addMessage(String sessionId, ChatMessage message) {
        String key = KEY_PREFIX + sessionId;
        try {
            String json = objectMapper.writeValueAsString(message);
            redisTemplate.opsForList().rightPush(key, json);
            redisTemplate.expire(key, TTL);
            // 裁剪至最大消息数（保留最新 MAX_MESSAGES 条）
            Long size = redisTemplate.opsForList().size(key);
            if (size != null && size > MAX_MESSAGES) {
                redisTemplate.opsForList().trim(key, size - MAX_MESSAGES, -1);
            }
        } catch (Exception e) {
            log.error("Failed to add message to session {}: {}", sessionId, e.getMessage());
        }
    }

    @Override
    public List<ChatMessage> getMessages(String sessionId) {
        String key = KEY_PREFIX + sessionId;
        try {
            List<String> jsonList = redisTemplate.opsForList().range(key, 0, -1);
            if (jsonList == null) return List.of();
            List<ChatMessage> messages = new ArrayList<>();
            for (String json : jsonList) {
                messages.add(objectMapper.readValue(json, ChatMessage.class));
            }
            return messages;
        } catch (Exception e) {
            log.error("Failed to get messages for session {}: {}", sessionId, e.getMessage());
            return List.of();
        }
    }

    @Override
    public void clear(String sessionId) {
        redisTemplate.delete(KEY_PREFIX + sessionId);
    }

    @Override
    public int size(String sessionId) {
        Long size = redisTemplate.opsForList().size(KEY_PREFIX + sessionId);
        return size != null ? size.intValue() : 0;
    }
}
