package com.medops.common.util;

import org.springframework.stereotype.Component;
import java.util.UUID;

/**
 * ID 生成器 —— 生成各类业务实体的唯一标识符。
 *
 * <p>所有 ID 均基于 UUID 生成，去除连字符后取前 N 位，
 * 既保证唯一性又比完整 UUID 更简洁，便于日志阅读和 URL 参数传递。
 */
@Component
public class IdGenerator {

    /** 生成全链路追踪 ID（16位，格式：trace-xxxxxxxxxxxxxxxx） */
    public String generateTraceId() {
        return "trace-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /** 生成会话 ID（16位，格式：sess-xxxxxxxxxxxxxxxx） */
    public String generateSessionId() {
        return "sess-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /**
     * 生成带自定义前缀的业务 ID（12位，格式：{prefix}-xxxxxxxxxxxx）。
     * 用于审批任务（appr-）、工单（tkt-）等业务实体。
     */
    public String generateId(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /** 生成标准 UUID 字符串（用于需要完整随机唯一 ID 的场景） */
    public String uuid() {
        return UUID.randomUUID().toString();
    }
}
