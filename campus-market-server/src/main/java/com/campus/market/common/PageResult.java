package com.campus.market.common;

import lombok.Data;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * 统一分页结果。前端只需判断 hasMore 即可决定是否继续加载。
 */
@Data
public class PageResult<T> implements Serializable {

    private long total;
    private long page;
    private long size;
    private long pages;
    private boolean hasMore;
    private List<T> records;

    public PageResult() {
        this.records = Collections.emptyList();
    }

    public PageResult(long total, long page, long size, List<T> records) {
        this.total = total;
        this.page = page;
        this.size = size;
        this.records = records == null ? Collections.emptyList() : records;
        this.pages = size <= 0 ? 0 : (total + size - 1) / size;
        this.hasMore = page * size < total;
    }

    public static <T> PageResult<T> of(long total, long page, long size, List<T> records) {
        return new PageResult<>(total, page, size, records);
    }

    public static <T> PageResult<T> empty(long page, long size) {
        return new PageResult<>(0, page, size, Collections.emptyList());
    }
}
