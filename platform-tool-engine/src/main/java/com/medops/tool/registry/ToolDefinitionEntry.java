package com.medops.tool.registry;

import com.fasterxml.jackson.databind.JsonNode;
import com.medops.common.enums.RiskLevel;
import lombok.Builder;
import lombok.Data;

import java.lang.reflect.Method;

/**
 * 工具定义条目 —— ToolRegistry 中存储的工具完整元数据。
 *
 * <p>包含两类信息：
 * <ul>
 *   <li><b>描述信息</b>：name、description、riskLevel 等，用于 PlannerAgent 构建工具列表和 LLM Function Calling</li>
 *   <li><b>执行信息</b>：bean、method，用于 ToolExecutor 通过反射调用工具实现</li>
 * </ul>
 */
@Data
@Builder
public class ToolDefinitionEntry {
    private String name;              // 工具唯一名称（与 @AgentTool.name 对应）
    private String description;       // 工具功能描述（传给 LLM 用于意图匹配）
    private RiskLevel riskLevel;      // 风险等级（决定权限检查和审批要求）
    private boolean requiresApproval; // 是否需要人工审批
    private boolean idempotent;       // 是否幂等（影响幂等性检查逻辑）
    private int timeoutSeconds;       // 执行超时时间（秒）
    private JsonNode parametersSchema; // JSON Schema（传给 LLM 的参数定义，Draft-7 格式）
    private Object bean;              // Spring Bean 实例（反射调用 method.invoke(bean, args) 用）
    private Method method;            // 工具对应的 Java 方法（反射执行入口）
}
