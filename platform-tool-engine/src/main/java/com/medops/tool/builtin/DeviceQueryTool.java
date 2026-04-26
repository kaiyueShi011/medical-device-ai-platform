package com.medops.tool.builtin;

import com.medops.common.dto.ToolResult;
import com.medops.common.enums.RiskLevel;
import com.medops.persistence.repository.AlertRepository;
import com.medops.persistence.repository.DeviceRepository;
import com.medops.tool.annotation.AgentTool;
import com.medops.tool.annotation.ToolParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * 设备查询工具 —— 提供设备基本信息和运行状态的只读查询工具。
 *
 * <p>均为低风险只读操作（RiskLevel.NONE），天然幂等，无需审批，
 * 通常是 Agent 执行计划的第一步（先了解设备基本情况再诊断）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceQueryTool {

    private final DeviceRepository deviceRepository;  // 设备信息持久化
    private final AlertRepository alertRepository;    // 告警信息（备用）

    /**
     * 查询设备基本信息：型号、厂商、IP地址等静态属性。
     * 用于 Agent 了解设备身份信息，决定后续使用哪些诊断步骤。
     */
    @AgentTool(
        name = "get_device_info",
        description = "查询指定设备的基本信息，包括型号、厂商、IP地址",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult getDeviceInfo(
            @ToolParam(name = "device_id", description = "设备唯一标识符", required = true) String deviceId) {
        return deviceRepository.findById(deviceId)
                .map(device -> ToolResult.ok("get_device_info", Map.of(
                        "id", device.getId(),
                        "name", device.getName(),
                        "model", device.getModel() != null ? device.getModel() : "",
                        "vendor", device.getVendor() != null ? device.getVendor() : "",
                        "status", device.getStatus(),
                        "siteId", device.getSiteId(),
                        "ipAddress", device.getIpAddress() != null ? device.getIpAddress() : "",
                        "lastHeartbeat", device.getLastHeartbeat() != null
                                ? device.getLastHeartbeat().toString() : "unknown"
                )))
                .orElse(ToolResult.fail("get_device_info", "Device not found: " + deviceId));
    }

    /**
     * 查询设备当前运行状态：在线/离线、最后心跳时间、心跳延迟。
     * 心跳超过 5 分钟未收到视为离线（业务规则：5分钟心跳周期 × 1次容忍）。
     */
    @AgentTool(
        name = "get_device_status",
        description = "查询设备当前运行状态和心跳信息，判断设备是否在线",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult getDeviceStatus(
            @ToolParam(name = "device_id", description = "设备唯一标识符", required = true) String deviceId) {
        return deviceRepository.findById(deviceId)
                .map(device -> {
                    Instant lastHeartbeat = device.getLastHeartbeat();
                    // 5 分钟内有心跳则认为在线
                    boolean online = lastHeartbeat != null &&
                            lastHeartbeat.isAfter(Instant.now().minus(5, ChronoUnit.MINUTES));
                    return ToolResult.ok("get_device_status", Map.of(
                            "deviceId", deviceId,
                            "status", device.getStatus(),
                            "online", online,
                            "lastHeartbeat", lastHeartbeat != null ? lastHeartbeat.toString() : "never",
                            // 心跳延迟（秒）：-1 表示从未收到过心跳
                            "heartbeatAgeSeconds", lastHeartbeat != null
                                    ? Instant.now().getEpochSecond() - lastHeartbeat.getEpochSecond() : -1
                    ));
                })
                .orElse(ToolResult.fail("get_device_status", "Device not found: " + deviceId));
    }
}
