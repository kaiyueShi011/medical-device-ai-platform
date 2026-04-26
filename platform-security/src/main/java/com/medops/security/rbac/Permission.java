package com.medops.security.rbac;

/**
 * 权限枚举 —— 定义系统中所有操作权限，用于基于角色的访问控制（RBAC）。
 *
 * <p>角色权限层级（VIEWER < OPERATOR < ENGINEER < ADMIN）：
 * <ul>
 *   <li>VIEWER：只读查询</li>
 *   <li>OPERATOR：+工单管理</li>
 *   <li>ENGINEER：+高风险操作（执行仍需人工审批）</li>
 *   <li>ADMIN：所有权限</li>
 * </ul>
 */
public enum Permission {
    // ── 只读操作（VIEWER 及以上）──────────────────────────────────────
    TOOL_EXEC_READ,    // 查询设备基本信息
    TOOL_EXEC_QUERY,   // 查询告警、日志、指标

    // ── 低风险写操作（OPERATOR 及以上）───────────────────────────────
    TOOL_EXEC_WRITE,   // 执行低风险写操作
    TICKET_CREATE,     // 创建运维工单
    TICKET_UPDATE,     // 更新工单状态

    // ── 高风险操作（ENGINEER 及以上，执行前仍需人工审批）──────────────
    TOOL_EXEC_HIGH_RISK, // 执行高风险工具的基础权限（审批是额外门控）
    SERVICE_RESTART,     // 重启服务
    CONFIG_ROLLBACK,     // 回滚配置
    OTA_DEPLOY,          // OTA 固件升级（最高风险）

    // ── 管理员专属权限 ───────────────────────────────────────────────
    ADMIN_KNOWLEDGE_INGEST, // 上传知识库文档
    ADMIN_USER_MANAGE,      // 管理用户和角色
    ADMIN_AUDIT_READ;       // 查看完整审计日志
}
