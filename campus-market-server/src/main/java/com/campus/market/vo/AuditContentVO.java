package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 待人工复核内容条目（M10-02 内容审核队列），包括先审后发的未发布内容和先发后审的已发布内容。
 *
 * <p>帖子与商品共用同一个视图：两者都是「作者 + 标题 + 命中词 + 审核等级」，
 * 管理员看到的东西一模一样，没必要拆两套。</p>
 */
@Data
public class AuditContentVO {

    /** post / item */
    private String type;

    private String typeText;

    private Long id;

    private String title;

    private String summary;

    private String cover;

    private Long authorId;

    private String authorName;

    /** 0通过 1提醒 2复审 3拦截 */
    private Integer auditLevel;

    private String auditLevelText;

    /** 命中的敏感词，逗号分隔 */
    private String auditHits;

    /** 人工复核状态：1待复核 2已通过 3已驳回 */
    private Integer reviewStatus;

    private String reviewStatusText;

    /** 帖子：0待审 1正常 2下架；商品：0待审 1在售 … */
    private Integer status;

    /** 发布/交易状态，后台队列里用来区分“已发布待复核”和“待审未发布” */
    private String statusText;

    private LocalDateTime createdAt;

    public static String levelText(Integer level) {
        if (level == null) {
            return null;
        }
        return switch (level) {
            case 0 -> "通过";
            case 1 -> "提醒";
            case 2 -> "复审";
            case 3 -> "拦截";
            default -> "未知";
        };
    }

    public static String reviewStatusText(Integer status) {
        if (status == null) {
            return "无需复核";
        }
        return switch (status) {
            case 0 -> "无需复核";
            case 1 -> "待复核";
            case 2 -> "已通过";
            case 3 -> "已驳回";
            default -> "未知";
        };
    }

    public static String postStatusText(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 0 -> "待审未发布";
            case 1 -> "已发布待复核";
            case 2 -> "已下架";
            case 3 -> "作者已删除";
            default -> "状态 " + status;
        };
    }

    public static String itemStatusText(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 0 -> "待审未上架";
            case 1 -> "在售待复核";
            case 2 -> "已预订待复核";
            case 3 -> "已售出待复核";
            case 4 -> "已下架待复核";
            case 5 -> "违规下架";
            default -> "状态 " + status;
        };
    }
}
