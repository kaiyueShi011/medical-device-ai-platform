package com.medops.persistence.repository;

import com.medops.persistence.entity.LongTermMemoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;

/**
 * Agent 长期记忆 Repository，提供基于 pgvector 的历史经验语义检索。
 * 支持设备专属检索和全局检索两种模式，用于 RAG 流水线召回历史故障经验。
 */
@Repository
public interface LongTermMemoryRepository extends JpaRepository<LongTermMemoryEntity, String> {

    /**
     * 在指定设备的历史经验中进行语义相似度检索，优先复用同设备的历史解决方案。
     * 使用 pgvector <=> 余弦距离运算符，device_id 过滤确保结果与当前设备相关，
     * 避免其他设备的经验干扰诊断结论
     */
    @Query(value = """
            SELECT * FROM long_term_memory
            WHERE device_id = :deviceId
            ORDER BY embedding <=> CAST(:queryVector AS vector)
            LIMIT :topK
            """, nativeQuery = true)
    List<LongTermMemoryEntity> findSimilarByDevice(
            @Param("queryVector") String queryVector,
            @Param("deviceId") String deviceId,
            @Param("topK") int topK);

    /**
     * 全库历史经验语义检索，不限设备范围。
     * 当设备专属检索结果不足或置信度低时，扩大范围检索跨设备的相似故障经验
     */
    @Query(value = """
            SELECT * FROM long_term_memory
            ORDER BY embedding <=> CAST(:queryVector AS vector)
            LIMIT :topK
            """, nativeQuery = true)
    List<LongTermMemoryEntity> findSimilar(
            @Param("queryVector") String queryVector,
            @Param("topK") int topK);

    /** 按时间降序列举设备的所有历史经验，用于设备经验库管理界面 */
    List<LongTermMemoryEntity> findByDeviceIdOrderByCreatedAtDesc(String deviceId);
}
