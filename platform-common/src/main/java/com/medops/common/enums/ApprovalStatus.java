package com.medops.common.enums;

/**
 * 审批任务状态枚举 —— 表示高风险操作人工审批任务的生命周期状态。
 *
 * <p>状态流转：
 * PENDING（创建） → APPROVED（管理员批准） → 触发 Agent 恢复执行
 *                → REJECTED（管理员拒绝） → Agent 保持 APPROVAL_WAIT 状态
 *                → EXPIRED（1小时未处理自动过期）
 */
public enum ApprovalStatus {
    PENDING,   // 待审批：审批任务已创建，等待管理员处理
    APPROVED,  // 已批准：管理员批准，触发 ApprovalGrantedEvent 恢复 Agent 执行
    REJECTED,  // 已拒绝：管理员拒绝，Agent 不继续执行该操作
    EXPIRED    // 已过期：超过1小时未处理，自动失效
}
