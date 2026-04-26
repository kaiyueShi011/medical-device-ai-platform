package com.medops.rag.ingestion;

import com.medops.persistence.entity.KnowledgeDocumentEntity;
import com.medops.persistence.repository.KnowledgeDocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * 文档入库管道 —— 将上传文件处理为可检索的向量化知识片段。
 *
 * <p>五步流水线：
 * <ol>
 *   <li><b>解析</b>：Apache Tika 解析 PDF/Word/Excel 等各类格式为纯文本</li>
 *   <li><b>清洗</b>：去除乱码、多余空白、无意义字符，规范化文本</li>
 *   <li><b>持久化</b>：在 PostgreSQL 保存文档元数据（标题、类型、来源文件）</li>
 *   <li><b>分块</b>：按语义或固定大小将长文本切分为适合向量化的片段</li>
 *   <li><b>向量化并建索引</b>：调用 Embedding API 生成向量，存入 pgvector</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIngestionPipeline {

    private final KnowledgeDocumentRepository documentRepository; // 文档元数据持久化
    private final DocumentCleaner cleaner;    // 文本清洗（去噪、规范化）
    private final DocumentChunker chunker;    // 文本分块（滑动窗口或语义分块）
    private final EmbeddingIndexer indexer;   // 向量化并写入 pgvector
    // Apache Tika：支持 PDF/Word/Excel/HTML 等 1000+ 种文件格式解析
    private final Tika tika = new Tika();

    /** 入库结果：文档 ID 和成功建索引的片段数量 */
    public record IngestionResult(String docId, int chunksIndexed) {}

    /**
     * 执行完整文档入库流程。
     *
     * @param file      上传的文件（PDF/Word/Excel 等）
     * @param docType   文档类型（如 "manual"=操作手册, "sop"=标准操作规程）
     * @param title     文档标题（为空时使用文件名）
     * @param createdBy 上传者用户名（用于审计）
     * @return IngestionResult 包含文档 ID 和入库片段数
     */
    public IngestionResult ingest(MultipartFile file, String docType, String title, String createdBy) throws Exception {
        log.info("Starting ingestion: file={} type={}", file.getOriginalFilename(), docType);

        // ── 步骤 1：解析文档（Tika 自动识别文件格式）──────────────────────
        // 无需手动判断文件类型，Tika 支持 PDF/DOCX/XLSX/HTML 等格式
        String rawText = tika.parseToString(file.getInputStream());

        // ── 步骤 2：清洗与规范化 ──────────────────────────────────────────
        // 去除多余空格、特殊字符、乱码，保留有效内容
        String cleanedText = cleaner.clean(rawText);

        // ── 步骤 3：保存文档元数据 ────────────────────────────────────────
        // 先保存文档记录，获取 docId，后续分块记录关联此 ID
        KnowledgeDocumentEntity doc = new KnowledgeDocumentEntity();
        doc.setId(UUID.randomUUID().toString());
        doc.setTitle(title != null ? title : file.getOriginalFilename()); // 无标题时用文件名
        doc.setDocType(docType);
        doc.setSourceFile(file.getOriginalFilename());
        doc.setCreatedBy(createdBy);
        documentRepository.save(doc);

        // ── 步骤 4：文本分块 ──────────────────────────────────────────────
        // 将长文档切分为 512-1024 token 的片段（过长则超出 Embedding 模型限制）
        List<String> chunks = chunker.chunk(cleanedText);
        log.info("Document {} split into {} chunks", doc.getId(), chunks.size());

        // ── 步骤 5：向量化并建索引 ────────────────────────────────────────
        // 批量调用 Embedding API，将每个片段转为 1536 维向量存入 pgvector
        int indexed = indexer.index(doc, chunks);
        return new IngestionResult(doc.getId(), indexed);
    }
}
