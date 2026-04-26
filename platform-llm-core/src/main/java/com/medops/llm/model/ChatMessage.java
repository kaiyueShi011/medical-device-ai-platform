package com.medops.llm.model;

import lombok.Builder;
import lombok.Data;

/**
 * 对话消息 —— 表示多轮对话历史中的单条消息。
 *
 * <p>四种角色对应 OpenAI/MiniMax 对话格式：
 * <ul>
 *   <li>SYSTEM：系统提示词（Agent 角色定义和行为约束）</li>
 *   <li>USER：用户输入（故障描述、问题）</li>
 *   <li>ASSISTANT：LLM 回复（诊断分析、工具调用决策）</li>
 *   <li>TOOL：工具执行结果（回传给 LLM 的工具返回数据）</li>
 * </ul>
 *
 * <p>TOOL 消息必须携带 toolCallId 与对应的工具调用请求关联，
 * 否则部分 LLM 提供商会拒绝请求。
 */
@Data
@Builder
public class ChatMessage {
    /** 消息角色：决定 LLM 如何解读此条消息的权重和语义 */
    public enum Role { SYSTEM, USER, ASSISTANT, TOOL }

    private Role role;          // 消息角色
    private String content;     // 消息文本内容（TOOL 消息中为工具返回数据的序列化结果）
    private String toolCallId;  // 仅 TOOL 角色使用：关联对应的工具调用请求 ID
    private String toolName;    // 仅 TOOL 角色使用：工具名称（部分 Provider 需要此字段）
}
