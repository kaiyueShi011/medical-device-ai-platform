package com.medops.persistence.repository;

import com.medops.persistence.entity.KnowledgeDocumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

/**
 * 知识库文档 Repository，管理文档元数据的查询。
 * 注意：删除文档时需先调用 KnowledgeChunkRepository.deleteByDocId 清理分片数据。
 */
@Repository
public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocumentEntity, String> {

    /**
     * 查询特定类型和状态的文档列表，常用于：
     * - 知识库管理界面按类型浏览 ACTIVE 文档
     * - 定期清理 DEPRECATED 状态的废弃文档
     */
    List<KnowledgeDocumentEntity> findByDocTypeAndStatus(String docType, String status);
}
