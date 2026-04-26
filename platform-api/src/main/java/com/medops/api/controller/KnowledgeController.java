package com.medops.api.controller;

import com.medops.rag.ingestion.DocumentIngestionPipeline;
import com.medops.security.rbac.RbacService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * KnowledgeController —— 知识库文档管理的 REST 入口。
 *
 * <p>提供文档上传与索引功能，文件经由 DocumentIngestionPipeline 完成
 * 清洗 → 分块 → 嵌入 → 持久化的全流程处理。
 * 接口返回 docId 和 chunksIndexed，让调用方可以确认文档已成功入库
 * 并了解被切分的片段数量（便于排查内容过少或过多的异常情况）。
 */
@Slf4j
@RestController
@RequestMapping("/api/knowledge")
@RequiredArgsConstructor
@Tag(name = "Knowledge", description = "Knowledge base document management")
public class KnowledgeController {

    private final DocumentIngestionPipeline ingestionPipeline;
    private final RbacService rbacService;

    /**
     * 上传文档并触发异步索引流程。
     *
     * <p>title 为可选参数：不传时由 Pipeline 从文件名或文档内容中提取。
     * 返回 internalServerError 而非直接抛异常，是为了让客户端收到结构化错误响应
     * 而非 Spring 默认的 500 HTML 页面。
     * 注意：此处直接暴露了 e.getMessage() 用于开发调试，生产环境应替换为通用错误消息。
     */
    @PostMapping(value = "/ingest", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload and index a document into the knowledge base")
    public ResponseEntity<Map<String, Object>> ingest(
            @RequestPart("file") MultipartFile file,
            @RequestParam("docType") String docType,
            @RequestParam(value = "title", required = false) String title) {
        try {
            String userId = rbacService.currentUserId();
            var result = ingestionPipeline.ingest(file, docType, title, userId);
            return ResponseEntity.ok(Map.of(
                    "docId", result.docId(),
                    "chunksIndexed", result.chunksIndexed(),
                    "fileName", file.getOriginalFilename(),
                    "status", "SUCCESS"
            ));
        } catch (Exception e) {
            log.error("Document ingestion failed: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(Map.of(
                    "status", "FAILED",
                    "error", e.getMessage()
            ));
        }
    }
}
