package com.campus.market.vo;

import lombok.Data;

import java.util.List;

/**
 * 全站搜索结果。
 */
@Data
public class SearchVO {

    private String keyword;

    private List<SearchHitVO> hits;

    /** 各类型命中数，客户端用来显示 tab 上的角标 */
    private long postCount;

    private long itemCount;

    private long userCount;

    private long total;
}
