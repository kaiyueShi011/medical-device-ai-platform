package com.medops.audit;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * AuditEvent —— 一次可审计操作的完整上下文快照。
 *
 * <p>设计为扁平结构而非继承体系，便于直接序列化为 JSON 存入数据库，
 * 也方便后续的合规查询（按 actor/action/resource 三维索引）。
 * {@code evidence} 字段专门用于存放 AI 决策依据（如 RAG 引用片段），
 * 满足医疗器械软件对 AI 决策可解释性的监管要求。
 */
@Data
@Builder
public class AuditEvent {
    /** 操作发起者：用户 ID 或 "system"（Agent 自主触发时） */
    private String actor;
    /** 操作类型，使用大写常量命名，如 AGENT_DIAGNOSE、APPROVAL_DECIDED */
    private String action;
    /** 触发本次审计的 Agent 工具名称（可为空） */
    private String toolName;
    /** 操作对象的资源类型，如 "device"、"approval_task" */
    private String resourceType;
    private String resourceId;
    /** 操作入参快照，用于事后复现请求 */
    private Map<String, Object> params;
    /** 操作结果摘要，如最终状态、耗时 */
    private Map<String, Object> result;
    /** AI 决策依据，如召回的知识库片段；支持监管机构的可解释性审查 */
    private Map<String, Object> evidence;
    /** 关联的 OpenTelemetry trace ID，便于跨服务链路追踪 */
    private String traceId;
    private String sessionId;
    private String ipAddress;
    /** 默认取当前时刻，确保每条记录都有精确的发生时间 */
    @Builder.Default
    private Instant timestamp = Instant.now();
}
