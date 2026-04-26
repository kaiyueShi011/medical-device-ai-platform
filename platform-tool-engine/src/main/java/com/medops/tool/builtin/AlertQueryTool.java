package com.medops.tool.builtin;

import com.medops.common.dto.ToolResult;
import com.medops.common.enums.RiskLevel;
import com.medops.persistence.repository.AlertRepository;
import com.medops.tool.annotation.AgentTool;
import com.medops.tool.annotation.ToolParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 告警查询工具 —— 提供设备告警列表和历史时间线的只读查询工具。
 *
 * <p>常见使用场景：Agent 在知道设备 ID 后，查询当前活跃告警（list_alerts）
 * 或分析过去24小时的告警模式（get_alert_timeline）来定位故障根因。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AlertQueryTool {

    private final AlertRepository alertRepository; // 告警数据持久化

    /**
     * 查询设备当前活跃告警列表（status=OPEN）。
     * Agent 通常在执行计划第2步调用此工具，了解告警的类型和严重程度。
     */
    @AgentTool(
        name = "list_alerts",
        description = "查询指定设备的活跃告警列表",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult listAlerts(
            @ToolParam(name = "device_id", description = "设备唯一标识符", required = true) String deviceId) {
        var alerts = alertRepository.findByDeviceIdAndStatus(deviceId, "OPEN");
        List<Map<String, Object>> alertList = alerts.stream()
                .map(a -> Map.<String, Object>of(
                        "id", a.getId(),
                        "alertType", a.getAlertType(),
                        "severity", a.getSeverity(),      // CRITICAL/HIGH/MEDIUM/LOW
                        "title", a.getTitle(),
                        "occurredAt", a.getOccurredAt().toString()
                ))
                .collect(Collectors.toList());
        return ToolResult.ok("list_alerts", Map.of("deviceId", deviceId, "alerts", alertList, "count", alertList.size()));
    }

    /**
     * 查询设备过去 N 小时的告警时间线（含已解决的告警）。
     * 用于分析告警频率、模式和关联性，帮助 Agent 识别间歇性故障。
     */
    @AgentTool(
        name = "get_alert_timeline",
        description = "获取指定设备过去N小时的告警时间线，用于排查告警模式",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult getAlertTimeline(
            @ToolParam(name = "device_id", description = "设备唯一标识符", required = true) String deviceId,
            @ToolParam(name = "hours", description = "查询过去多少小时，默认24", required = false, type = "integer") Integer hours) {
        int lookbackHours = hours != null ? hours : 24; // 默认查询过去24小时
        Instant from = Instant.now().minus(lookbackHours, ChronoUnit.HOURS);
        var alerts = alertRepository.findTimeline(deviceId, from, Instant.now());
        List<Map<String, Object>> timeline = alerts.stream()
                .map(a -> Map.<String, Object>of(
                        "id", a.getId(),
                        "alertType", a.getAlertType(),
                        "severity", a.getSeverity(),
                        "title", a.getTitle(),
                        "status", a.getStatus(),          // OPEN=活跃, RESOLVED=已解决
                        "occurredAt", a.getOccurredAt().toString(),
                        "resolvedAt", a.getResolvedAt() != null ? a.getResolvedAt().toString() : ""
                ))
                .collect(Collectors.toList());
        return ToolResult.ok("get_alert_timeline", Map.of(
                "deviceId", deviceId,
                "lookbackHours", lookbackHours,
                "timeline", timeline,
                "count", timeline.size()
        ));
    }
}
