package com.medops.memory.shortterm;

import com.medops.llm.model.ChatMessage;

import java.util.List;

/**
 * SessionMemory —— Agent 会话级短期记忆的抽象接口。
 *
 * <p>短期记忆对应 LLM 的上下文窗口：每轮对话的消息历史需要在服务重启或多实例部署时
 * 仍然可访问，因此不能只放在 JVM 内存里。接口设计保持最小化，实现类可以是 Redis
 * （生产）或 ConcurrentHashMap（测试），调用方不感知差异。
 */
public interface SessionMemory {
    /** 追加一条新消息到会话历史末尾 */
    void addMessage(String sessionId, ChatMessage message);

    /** 按时间顺序返回会话的所有消息，用于构造 LLM 的 messages 入参 */
    List<ChatMessage> getMessages(String sessionId);

    /** 会话结束或超时时清空，释放存储空间 */
    void clear(String sessionId);

    /** 返回当前消息数，用于判断是否需要裁剪历史以控制 token 用量 */
    int size(String sessionId);
}
