package com.medops.common.dto;

import com.medops.common.enums.AgentState;
import lombok.Builder;
import lombok.Data;
import java.util.List;

/**
 * Agent 诊断响应 DTO —— 诊断任务的完整输出结果。
 *
 * <p>根据 finalState 区分场景：
 * <ul>
 *   <li>DONE：成功完成，conclusion 包含诊断结论，citations 包含引用来源</li>
 *   <li>APPROVAL_WAIT：需要人工审批，requiresApproval=true，approvalTaskId 非空</li>
 *   <li>FAILED：诊断失败，conclusion 包含错误描述</li>
 *   <li>TRADITIONAL_UI：建议走传统工单，conclusion 提示用户</li>
 * </ul>
 */
@Data
@Builder
public class AgentResponse {
    private String sessionId;         // 会话 ID（用于后续多轮对话续接）
    private String traceId;           // 全链路追踪 ID（用于排查问题）
    private AgentState finalState;    // Agent 最终状态（DONE/FAILED/APPROVAL_WAIT 等）
    private String conclusion;        // 诊断结论或错误消息（Markdown 格式）
    private List<CitationDto> citations;      // 知识库引用来源列表（前端展示文献依据）
    private List<String> executedTools;       // 已执行工具摘要列表（前端展示执行过程）
    private boolean requiresApproval;         // 是否需要人工审批（APPROVAL_WAIT 时为 true）
    private String approvalTaskId;            // 审批任务 ID（用于审批页面跳转）
}
