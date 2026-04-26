package com.medops.tool.builtin;

import com.medops.common.dto.ToolResult;
import com.medops.common.enums.RiskLevel;
import com.medops.persistence.repository.AlertRepository;
import com.medops.tool.annotation.AgentTool;
import com.medops.tool.annotation.ToolParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 日志与指标查询工具 —— 提供设备日志搜索和性能指标查询功能。
 *
 * <p>当前为桩实现（Stub Implementation），返回结构化占位数据。
 * 生产环境中需集成实际的日志和监控系统：
 * <ul>
 *   <li>日志查询：对接 ELK（Elasticsearch + Logstash + Kibana）或 Grafana Loki</li>
 *   <li>指标查询：对接 Prometheus + Grafana</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LogQueryTool {

    private final AlertRepository alertRepository; // 预留（暂未使用，告警数据可作为日志来源之一）

    /**
     * 搜索设备错误日志 —— 通过关键词过滤最近 N 行日志。
     * lines 最大限制为 200，防止返回过多数据占用 LLM 上下文窗口。
     */
    @AgentTool(
        name = "search_logs",
        description = "搜索设备相关的错误日志和系统日志，用于定位故障原因",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult searchLogs(
            @ToolParam(name = "device_id", description = "设备ID", required = true) String deviceId,
            @ToolParam(name = "keyword", description = "日志关键字，如ERROR、OOM、connection refused", required = false) String keyword,
            @ToolParam(name = "lines", description = "返回最近N行日志，默认50", required = false, type = "integer") Integer lines) {

        int limit = lines != null ? Math.min(lines, 200) : 50; // 上限200行，防止上下文溢出
        log.debug("Searching logs: device={}, keyword={}, lines={}", deviceId, keyword, limit);

        // 桩实现：返回提示信息，生产环境替换为实际日志查询逻辑
        return ToolResult.ok("search_logs", Map.of(
                "deviceId", deviceId,
                "keyword", keyword != null ? keyword : "(all)",
                "lines", limit,
                "message", "Log search completed. Connect to log aggregation system for real results.",
                "hint", "Integrate with ELK/Loki at app.log-service.url in production."
        ));
    }

    /**
     * 查询设备性能指标 —— CPU、内存、磁盘使用率等关键监控指标。
     * 帮助 Agent 判断是否存在资源瓶颈导致的故障。
     */
    @AgentTool(
        name = "query_metrics",
        description = "查询设备性能指标，如CPU、内存、磁盘使用率和网络状态",
        riskLevel = RiskLevel.NONE,
        idempotent = true
    )
    public ToolResult queryMetrics(
            @ToolParam(name = "device_id", description = "设备ID", required = true) String deviceId,
            @ToolParam(name = "metric_name", description = "指标名，如cpu_usage、memory_usage、disk_usage", required = false) String metricName) {

        log.debug("Querying metrics: device={}, metric={}", deviceId, metricName);

        // 桩实现：生产环境替换为 Prometheus API 调用
        return ToolResult.ok("query_metrics", Map.of(
                "deviceId", deviceId,
                "metric", metricName != null ? metricName : "all",
                "message", "Metrics query completed. Connect to Prometheus for real metrics.",
                "hint", "Integrate with Prometheus at management.prometheus.url in production."
        ));
    }
}
