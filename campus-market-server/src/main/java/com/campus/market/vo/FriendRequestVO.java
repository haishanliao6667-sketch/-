package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 好友申请视图。收到的申请带 fromUser，发出的申请带 toUser。
 */
@Data
public class FriendRequestVO {

    private Long id;

    /** 申请人（收到的申请里展示） */
    private UserBriefVO fromUser;

    /** 被申请人（发出的申请里展示） */
    private UserBriefVO toUser;

    /** 附言 */
    private String message;

    /** 0待处理 1已同意 2已拒绝 3已过期 */
    private Integer status;

    private String statusText;

    /** 相对当前用户的方向：in 别人申请我 / out 我申请别人 */
    private String direction;

    private LocalDateTime createdAt;

    private LocalDateTime handledAt;

    public static String statusText(Integer status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case 0 -> "待处理";
            case 1 -> "已同意";
            case 2 -> "已拒绝";
            case 3 -> "已过期";
            default -> "未知";
        };
    }
}
