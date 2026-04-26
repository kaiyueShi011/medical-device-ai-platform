package com.medops.tool.annotation;

import com.medops.common.enums.RiskLevel;
import java.lang.annotation.*;

/**
 * Agent 工具注解 —— 标记一个方法为可被 Agent 调用的工具。
 *
 * <p>使用此注解的方法会在应用启动时被 ToolRegistry 自动扫描并注册，
 * 成为 Agent 可以在执行计划中调用的工具。
 *
 * <p>示例用法：
 * <pre>
 * {@literal @}AgentTool(name = "get_device_status", description = "查询设备当前状态",
 *              riskLevel = RiskLevel.NONE, idempotent = true)
 * public ToolResult getDeviceStatus({@literal @}ToolParam(name="device_id") String deviceId) { ... }
 * </pre>
 */
@Target(ElementType.METHOD)        // 只能标注在方法上
@Retention(RetentionPolicy.RUNTIME) // 运行时保留（用于反射扫描）
@Documented
public @interface AgentTool {
    /** 工具唯一名称（与 LLM Function Calling 中的函数名对应，必须全局唯一） */
    String name();
    /** 工具功能描述（LLM 根据此描述决定何时调用该工具，描述应清晰准确） */
    String description();
    /** 操作风险等级（决定是否需要权限检查和人工审批，默认无风险） */
    RiskLevel riskLevel() default RiskLevel.NONE;
    /** 是否需要人工审批（true=高风险操作，执行前等待管理员确认，默认 false） */
    boolean requiresApproval() default false;
    /** 是否幂等（true=相同参数多次调用结果相同，查询类工具应设为 true，默认 true） */
    boolean idempotent() default true;
    /** 工具执行超时时间（秒），超时后取消执行并返回 TIMEOUT 错误，默认 30 秒 */
    int timeoutSeconds() default 30;
}
