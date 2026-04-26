package com.medops.common.enums;

/**
 * 工具操作风险等级枚举 —— 决定工具是否需要审批和是否可逆。
 *
 * <p>风险等级与权限控制的映射：
 * <ul>
 *   <li>NONE/LOW：只读查询，任意角色均可执行</li>
 *   <li>MEDIUM：写操作（如创建工单），OPERATOR 及以上角色可执行</li>
 *   <li>HIGH/CRITICAL：高危操作（如重启服务、回滚配置），需要 ENGINEER 角色 + 人工审批</li>
 * </ul>
 */
public enum RiskLevel {
    NONE,     // 无风险：只读查询，天然幂等，可无限重试（如 get_device_status）
    LOW,      // 低风险：写操作但可轻易撤销（如创建工单）
    MEDIUM,   // 中风险：有影响但可恢复（如修改配置参数）
    HIGH,     // 高风险：影响服务可用性，需审批（如重启服务）
    CRITICAL; // 极高风险：不可逆或影响范围广（如 OTA 固件升级、数据清除）

    /** 判断当前风险等级是否需要人工审批（HIGH 和 CRITICAL 需要） */
    public boolean requiresApproval() {
        return this == HIGH || this == CRITICAL;
    }

    /** 判断当前操作是否可逆（NONE 和 LOW 级别操作通常可以回滚） */
    public boolean isReversible() {
        return this == NONE || this == LOW;
    }
}
