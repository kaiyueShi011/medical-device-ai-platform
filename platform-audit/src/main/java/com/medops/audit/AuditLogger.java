package com.medops.audit;

/**
 * AuditLogger —— 审计日志写入的统一抽象。
 *
 * <p>定义为接口而非直接依赖具体实现，是为了让业务层与存储细节解耦：
 * 生产环境写入 PostgreSQL，测试环境可替换为内存实现，无需修改调用方。
 * 所有高风险 Agent 操作、工具调用和审批决策都应通过此接口留下不可抵赖的记录。
 */
public interface AuditLogger {
    /**
     * 异步写入一条审计事件。
     * 实现类应保证：即使写入失败也不影响主流程（只记录日志，不抛异常）。
     */
    void log(AuditEvent event);
}
