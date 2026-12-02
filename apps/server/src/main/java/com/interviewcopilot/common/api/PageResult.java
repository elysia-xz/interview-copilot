package com.interviewcopilot.common.api;

import java.util.List;

/**
 * 分页结果（API.md §2.3）。
 *
 * @param items 当前页数据
 * @param total 总条数
 * @param page  页码（1 起）
 * @param size  每页条数
 */
public record PageResult<T>(List<T> items, long total, int page, int size) {

    public static <T> PageResult<T> of(List<T> items, long total, int page, int size) {
        return new PageResult<>(items, total, page, size);
    }

    public static <T> PageResult<T> empty(int page, int size) {
        return new PageResult<>(List.of(), 0L, page, size);
    }
}
