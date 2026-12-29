package com.campus.market.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 商品卡片 / 详情视图。
 *
 * <p>列表与详情共用同一个 VO：列表页不填 {@code description}，详情页全填，
 * 这样客户端只需维护一个模型。</p>
 */
@Data
public class ItemVO {

    private Long id;

    /** 卖家简要信息（含信用分与认证标识） */
    private UserBriefVO seller;

    private Integer categoryId;

    private String categoryName;

    private String title;

    private String description;

    private List<String> images;

    private BigDecimal price;

    private BigDecimal originalPrice;

    private Boolean negotiable;

    /** 成色数值 10/9/8/7/5 */
    private Integer conditionLevel;

    /** 成色文案 */
    private String conditionText;

    /** 交易方式 0面交 1自提 2快递 3均可 */
    private Integer tradeMode;

    private String tradeModeText;

    private Integer campusId;

    private String building;

    /** 0待审 1在售 2已预订 3已售出 4已下架 5违规下架 */
    private Integer status;

    private String statusText;

    private Integer viewCount;

    private Integer wantCount;

    /** 关联课程号（教材） */
    private String courseCode;

    /** 当前用户是否「想要」过 */
    private Boolean wanted;

    /** 当前用户是否收藏过 */
    private Boolean collected;

    /** 当前用户是否为卖家本人 */
    private Boolean mine;

    /** 该商品当前进行中的订单ID（供卖家快速跳转核销） */
    private Long activeOrderId;

    /** 防诈骗风险提示：命中「先付款」「私下转账」等词时下发（M4-11） */
    private String riskTip;

    private LocalDateTime createdAt;

    public static String conditionText(Integer level) {
        if (level == null) {
            return null;
        }
        return switch (level) {
            case 10 -> "全新";
            case 9 -> "几乎全新";
            case 8 -> "轻微使用痕迹";
            case 7 -> "明显使用痕迹";
            case 5 -> "能用即可";
            default -> "成色 " + level;
        };
    }

    public static String tradeModeText(Integer mode) {
        if (mode == null) {
            return null;
        }
        return switch (mode) {
            case 0 -> "面交";
            case 1 -> "自提";
            case 2 -> "快递";
            case 3 -> "面交/自提/快递均可";
            default -> "面议";
        };
    }

    public static String statusText(Integer status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case 0 -> "待审核";
            case 1 -> "在售";
            case 2 -> "已预订";
            case 3 -> "已售出";
            case 4 -> "已下架";
            case 5 -> "违规下架";
            default -> "未知";
        };
    }
}
