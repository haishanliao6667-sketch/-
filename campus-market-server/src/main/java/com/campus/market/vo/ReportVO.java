package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 举报单。
 */
@Data
public class ReportVO {

    private Long id;

    private Long reporterId;

    private UserBriefVO reporter;

    /** 1动态 2评论 3商品 4用户 5私信 */
    private Integer targetType;

    private String targetTypeText;

    private Long targetId;

    /** 目标摘要：动态标题 / 商品标题 / 被举报人昵称 */
    private String targetSummary;

    /** 被举报内容的作者，处置时用 */
    private Long targetUserId;

    private Integer reasonCode;

    private String reasonText;

    private List<String> evidence;

    /** 0待处理 1已处理 2已驳回 */
    private Integer status;

    private String statusText;

    private String handleAction;

    private String handleNote;

    private LocalDateTime handledAt;

    private LocalDateTime createdAt;

    public static String targetTypeText(Integer type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case 1 -> "动态";
            case 2 -> "评论";
            case 3 -> "商品";
            case 4 -> "用户";
            case 5 -> "私信";
            default -> "未知";
        };
    }

    public static String statusText(Integer status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case 0 -> "待处理";
            case 1 -> "已处理";
            case 2 -> "已驳回";
            default -> "未知";
        };
    }

    public static String reasonText(Integer code) {
        if (code == null) {
            return null;
        }
        return switch (code) {
            case 1 -> "广告";
            case 2 -> "诈骗";
            case 3 -> "色情低俗";
            case 4 -> "违法违规";
            case 5 -> "辱骂攻击";
            case 6 -> "侵权";
            default -> "其他";
        };
    }
}
