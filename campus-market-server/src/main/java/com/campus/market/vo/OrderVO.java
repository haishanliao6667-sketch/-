package com.campus.market.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单视图。
 *
 * <p>核销码只对买家下发：面交时买家出示、卖家在核销接口里填写，
 * 这样即使卖家看到订单也无法绕过买家自行完成交易。</p>
 */
@Data
public class OrderVO {

    private Long id;

    private String orderNo;

    private Long itemId;

    private String itemTitle;

    /** 商品首图，便于订单列表直接展示 */
    private String itemImage;

    private BigDecimal itemPrice;

    /** 商品当前状态，用于判断是否可再次购买 */
    private Integer itemStatus;

    private Long buyerId;

    private Long sellerId;

    private UserBriefVO buyer;

    private UserBriefVO seller;

    private BigDecimal amount;

    /** 0待卖家确认 1待面交 2已完成 3已取消 4已关闭(超时) 5纠纷中 */
    private Integer status;

    private String statusText;

    /** 当前用户在此订单中的角色：buyer / seller */
    private String myRole;

    /** 面交核销码，仅买家可见 */
    private String verifyCode;

    private LocalDateTime verifyAt;

    private String cancelReason;

    private String remark;

    private LocalDateTime expireAt;

    /** 当前用户是否已评价 */
    private Boolean reviewed;

    /** 当前用户是否还能操作（取消 / 确认 / 核销 / 评价） */
    private Boolean canCancel;

    private Boolean canVerify;

    private Boolean canReview;

    private LocalDateTime createdAt;

    public static String statusText(Integer status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case 0 -> "待卖家确认";
            case 1 -> "待面交";
            case 2 -> "已完成";
            case 3 -> "已取消";
            case 4 -> "已关闭";
            case 5 -> "纠纷中";
            default -> "未知";
        };
    }
}
