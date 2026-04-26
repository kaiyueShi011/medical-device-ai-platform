package com.medops.memory.longterm;

import com.medops.persistence.entity.LongTermMemoryEntity;

import java.util.List;

/**
 * LongTermMemory —— Agent 跨会话长期记忆的抽象接口。
 *
 * <p>长期记忆存储设备的历史故障案例与解决经验，使 Agent 在面对同型号设备的重复故障时
 * 能够"记住"过去的诊断结论，而不是每次从零推理。
 * 与短期记忆（SessionMemory）的核心区别：长期记忆按设备维度持久化，跨会话保留；
 * 检索采用语义向量搜索而非精确匹配，以应对描述方式不一致的历史记录。
 */
public interface LongTermMemory {
    /** 持久化一条新的故障记忆，实现类负责生成并附加向量嵌入 */
    void store(LongTermMemoryEntity entry);

    /**
     * 语义搜索与 query 最相关的历史记忆。
     * deviceId 不为 null 时在设备范围内检索，为 null 时跨设备全局检索。
     */
    List<LongTermMemoryEntity> search(String query, String deviceId, int topK);

    /** 按时间倒序返回设备的所有历史记忆，用于人工审查或报告生成 */
    List<LongTermMemoryEntity> findByDevice(String deviceId);
}
