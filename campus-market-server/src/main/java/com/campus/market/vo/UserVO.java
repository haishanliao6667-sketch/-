package com.campus.market.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户信息视图对象。
 * <p>手机号、学号等敏感字段一律脱敏；仅当查看自己的资料时才会填充 settings 相关字段。</p>
 */
@Data
public class UserVO {

    private Long id;
    private String nickname;
    private String avatarUrl;
    private String signature;
    private Integer gender;

    private String college;
    private String major;
    private String grade;
    private Integer campusId;
    private String campusName;
    /** 位置精度只到楼栋 */
    private String building;

    /** 0未认证 1待审核 2已认证 3已驳回 */
    private Integer verifyStatus;
    /** 认证驳回原因，仅本人可见（下拉给申请人看，避免石沉大海） */
    private String verifyRemark;
    private Integer creditScore;
    private Integer dealCount;
    private BigDecimal goodRate;
    private BigDecimal fulfillRate;

    /** 统计：发布动态数、在售商品数、好友数 */
    private Integer postCount;
    private Integer itemCount;
    private Integer friendCount;

    private LocalDateTime createdAt;

    /* ---------- 仅查看自己时填充（已脱敏） ---------- */
    private String phoneMasked;
    private String studentNoMasked;
    private String emailMasked;

    /* ---------- 隐私设置：仅自己可见 ---------- */
    private Integer postVisible;
    private Integer allowSearch;
    private Integer allowStrangerMsg;
    private Integer pushEnabled;

    /* ---------- 关系：查看他人时填充 ---------- */
    /** 与当前登录用户是否为好友 */
    private Boolean isFriend;
    /** 自己是否已拉黑对方 */
    private Boolean blocked;
}
