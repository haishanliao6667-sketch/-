package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 交易评价视图，展示在个人主页的「评价」页签与商品详情页。
 */
@Data
public class ReviewVO {

    private Long id;

    private Long orderId;

    private Long fromUserId;

    private Long toUserId;

    /** 评价人简要信息 */
    private UserBriefVO fromUser;

    /** 被评价人昵称，省去客户端再查一次 */
    private String toNickname;

    /** 1-5 分 */
    private Integer score;

    private String content;

    /** 标签，逗号分隔 */
    private String tags;

    /** 本次交易的商品标题，便于评价列表有上下文 */
    private String itemTitle;

    private LocalDateTime createdAt;
}
