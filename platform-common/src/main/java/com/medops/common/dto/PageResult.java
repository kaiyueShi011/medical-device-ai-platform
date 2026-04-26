package com.medops.common.dto;

import lombok.Builder;
import lombok.Data;
import java.util.List;

/**
 * 分页结果 DTO —— 统一封装所有分页查询的响应结构。
 *
 * <p>遵循 API Response 规范，包含数据列表和分页元信息，
 * 前端可根据 totalPages 和 page 渲染分页控件。
 *
 * @param <T> 数据列表中的元素类型
 */
@Data
@Builder
public class PageResult<T> {
    private List<T> content;      // 当前页数据列表
    private long totalElements;   // 总记录数（用于计算总页数）
    private int totalPages;       // 总页数
    private int page;             // 当前页码（0-based）
    private int size;             // 每页大小
}
