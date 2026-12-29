package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 好友条目（好友列表 / 黑名单共用）。
 */
@Data
public class FriendVO {

    private Long userId;

    private String nickname;

    /** 备注名；未设置时回退为昵称，客户端直接展示 displayName */
    private String remark;

    private String displayName;

    private String avatarUrl;

    private String groupName;

    /** 0未认证 1待审核 2已认证 */
    private Integer verifyStatus;

    private Integer creditScore;

    private String college;

    private String major;

    /** 成为好友的时间（黑名单里是拉黑时间） */
    private LocalDateTime since;
}
