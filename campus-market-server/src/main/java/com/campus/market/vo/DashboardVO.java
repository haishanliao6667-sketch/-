package com.campus.market.vo;

import lombok.Data;

/**
 * 管理后台数据看板（M10-08）。
 *
 * <p>全部是现算的计数，没有单独的统计表 —— 校园场景数据量小，
 * 实时查比维护汇总表更不容易出错；真到几百万行再上定时汇总。</p>
 */
@Data
public class DashboardVO {

    /* 用户 */
    private Long userCount;

    private Long verifiedUserCount;

    private Long todayNewUsers;

    /* 内容 */
    private Long postCount;

    private Long todayPosts;

    private Long itemCount;

    private Long onSaleItemCount;

    /* 交易 */
    private Long orderCount;

    private Long doneOrderCount;

    /** 成交率 = 已完成 / 全部订单，保留两位小数 */
    private Double dealRate;

    /* 治理 */
    private Long pendingReports;

    private Long handledReports;

    private Long pendingVerifications;

    private Long sensitiveWordCount;

    /** 待审内容数（动态 + 商品里 status=0 的） */
    private Long pendingAuditContent;

    /* 社交 */
    private Long messageCount;

    private Long friendShipCount;
}
