package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理后台的用户列表条目（含敏感字段的脱敏值）。
 */
@Data
public class AdminUserVO {

    private Long id;

    private String nickname;

    private String phoneMasked;

    private String studentNoMasked;

    private String realName;

    private String college;

    private String major;

    private Integer verifyStatus;

    /** 0正常 1禁言 2封禁 */
    private Integer status;

    private String statusText;

    /** 禁言/封禁到期时间，null 表示永久 */
    private LocalDateTime banUntil;

    private Integer creditScore;

    private Integer dealCount;

    private Integer violateCount;

    private Integer reportValidCnt;

    private LocalDateTime createdAt;

    public static String statusText(Integer status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case 0 -> "正常";
            case 1 -> "禁言";
            case 2 -> "封禁";
            default -> "未知";
        };
    }
}
