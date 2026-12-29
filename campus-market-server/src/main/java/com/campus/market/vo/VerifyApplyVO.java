package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 学号认证申请视图（管理后台审核队列用）。
 *
 * <p>这里包含 {@code real_name} 等敏感信息，只对管理员下发，
 * 普通接口一律走 {@link UserBriefVO}。</p>
 */
@Data
public class VerifyApplyVO {

    private Long userId;

    private String nickname;

    private String avatarUrl;

    private String studentNo;

    private String realName;

    private String college;

    private String major;

    private String grade;

    /** 0未认证 1待审核 2已认证 3已驳回 */
    private Integer verifyStatus;

    private String verifyRemark;

    /** 注册时间，用来判断是否老账号才来认证 */
    private LocalDateTime createdAt;
}
