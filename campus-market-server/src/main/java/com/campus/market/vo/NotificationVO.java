package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内通知。
 */
@Data
public class NotificationVO {

    private Long id;

    /** 1点赞 2评论 3@ 4关注 5好友申请 6订单 7审核 8系统 */
    private Integer type;

    private String typeText;

    private String title;

    private String content;

    /** 跳转目标类型：1动态 2评论 3商品 4用户 5订单 */
    private Integer targetType;

    private Long targetId;

    /** 触发人，0 表示系统 */
    private Long fromUserId;

    private Boolean read;

    private LocalDateTime createdAt;

    public static String typeText(Integer type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case 1 -> "点赞";
            case 2 -> "评论";
            case 3 -> "提到我";
            case 4 -> "关注";
            case 5 -> "好友申请";
            case 6 -> "订单";
            case 7 -> "审核结果";
            case 8 -> "系统消息";
            default -> "通知";
        };
    }
}
