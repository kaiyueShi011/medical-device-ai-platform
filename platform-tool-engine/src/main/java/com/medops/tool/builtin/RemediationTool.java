package com.medops.tool.builtin;

import com.medops.common.dto.ToolResult;
import com.medops.common.enums.RiskLevel;
import com.medops.tool.annotation.AgentTool;
import com.medops.tool.annotation.ToolParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 高风险修复工具 —— 执行服务重启和配置回滚等危险操作。
 *
 * <p>这些工具均设置 requiresApproval=true，执行前必须通过人工审批。
 * Agent 调用此类工具时，ApprovalWorkflow 会创建审批任务并暂停执行，
 * 待管理员在控制台审批通过后才继续。
 *
 * <p>当前为模拟实现（日志 + 返回成功状态）。
 * 生产环境中需集成实际的远程执行 API（如 SSH、Ansible、Kubernetes API）。
 */
@Slf4j
@Component
public class RemediationTool {

    /**
     * 重启指定服务 —— 高风险操作，会影响服务可用性，需人工审批。
     * timeoutSeconds=120：重启操作可能耗时较长，给予充足时间窗口。
     */
    @AgentTool(
        name = "restart_service",
        description = "重启设备上的指定服务。高风险操作，需要人工审批。",
        riskLevel = RiskLevel.HIGH,
        requiresApproval = true,   // 必须审批
        idempotent = false,        // 非幂等：重复重启会导致服务多次中断
        timeoutSeconds = 120       // 重启可能耗时较长，设置2分钟超时
    )
    public ToolResult restartService(
            @ToolParam(name = "device_id", description = "设备ID", required = true) String deviceId,
            @ToolParam(name = "service_name", description = "服务名称", required = true) String serviceName,
            @ToolParam(name = "reason", description = "重启原因", required = true) String reason) {

        // 生产环境：通过 SSH/Ansible/K8s API 执行实际的服务重启
        log.info("Executing service restart: device={}, service={}, reason={}", deviceId, serviceName, reason);
        return ToolResult.ok("restart_service", Map.of(
                "deviceId", deviceId,
                "serviceName", serviceName,
                "action", "RESTART_INITIATED",
                "message", "Service restart has been initiated successfully"
        ));
    }

    /**
     * 回滚设备配置 —— 高风险操作，可能影响设备功能，需人工审批。
     * timeoutSeconds=180：配置回滚和验证可能需要3分钟。
     */
    @AgentTool(
        name = "rollback_config",
        description = "将设备配置回滚到上一个稳定版本。高风险操作，需要人工审批。",
        riskLevel = RiskLevel.HIGH,
        requiresApproval = true,
        idempotent = false,
        timeoutSeconds = 180
    )
    public ToolResult rollbackConfig(
            @ToolParam(name = "device_id", description = "设备ID", required = true) String deviceId,
            @ToolParam(name = "config_version", description = "回滚到的配置版本", required = true) String configVersion) {

        // 生产环境：调用配置管理系统 API 执行版本回滚
        log.info("Executing config rollback: device={}, version={}", deviceId, configVersion);
        return ToolResult.ok("rollback_config", Map.of(
                "deviceId", deviceId,
                "targetVersion", configVersion,
                "action", "ROLLBACK_INITIATED"
        ));
    }
}
