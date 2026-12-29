package com.campus.market.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 商品列表筛选条件（GET 查询参数自动绑定）。
 *
 * <p>对应 M4-02「按分类、价格区间、成色、校区、发布时间筛选与排序」。
 * 所有字段均可缺省，缺省即不加该维度条件。</p>
 */
@Data
public class ItemQueryRequest {

    /** 关键词，匹配标题与描述 */
    private String keyword;

    private Integer categoryId;

    private Integer campusId;

    private BigDecimal priceMin;

    private BigDecimal priceMax;

    /** 成色下限，例如传 8 表示「轻微使用及以上」 */
    private Integer conditionMin;

    /** 交易方式 0面交 1自提 2快递 3均可 */
    private Integer tradeMode;

    /** 商品状态，缺省为 1在售；自己看自己的商品时可传 null 查全部 */
    private Integer status;

    /** 只看某个卖家 */
    private Long sellerId;

    /** 排序：new 最新（默认）/ price_asc / price_desc / want 想要最多 */
    private String sort;

    private long page = 1;

    private long size = 10;
}
