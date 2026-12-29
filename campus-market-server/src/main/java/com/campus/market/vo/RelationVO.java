package com.campus.market.vo;

import lombok.Data;

/**
 * 我与某个用户的关系，用于他人主页/商品详情决定按钮状态。
 */
@Data
public class RelationVO {

    public static final String NONE = "none";
    public static final String FRIEND = "friend";
    public static final String REQUEST_SENT = "request_sent";
    public static final String REQUEST_RECEIVED = "request_received";
    public static final String BLOCKED = "blocked";
    public static final String BLOCKED_ME = "blocked_me";

    private Long targetUserId;

    /** none / friend / request_sent / request_received / blocked / blocked_me */
    private String status;

    private String statusText;

    private Boolean friend;

    /** 对方是否已完成学号认证 */
    private Integer verifyStatus;

    /** 共同好友数 */
    private Long mutualFriendCount;

    /** 我对对方的备注名 */
    private String remark;

    public static String text(String status) {
        return switch (status) {
            case FRIEND -> "已是好友";
            case REQUEST_SENT -> "已发送申请";
            case REQUEST_RECEIVED -> "对方申请加你，待处理";
            case BLOCKED -> "你已拉黑对方";
            case BLOCKED_ME -> "对方已拉黑你";
            default -> "尚未添加";
        };
    }
}
