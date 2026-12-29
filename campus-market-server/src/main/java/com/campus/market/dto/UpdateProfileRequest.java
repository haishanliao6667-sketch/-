package com.campus.market.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改个人资料 / 隐私设置请求。字段为 null 表示不修改。
 */
@Data
public class UpdateProfileRequest {

    @Size(min = 2, max = 16, message = "昵称长度需在 2-16 位之间")
    private String nickname;

    private String avatarUrl;

    @Size(max = 60, message = "个性签名不超过 60 字")
    private String signature;

    /** 0保密 1男 2女 */
    private Integer gender;

    private String college;

    private String major;

    private String grade;

    private Integer campusId;

    /** 楼栋：位置精度只到楼栋，不记录精确坐标 */
    private String building;

    /** 动态可见 0全校 1仅好友 */
    private Integer postVisible;

    /** 是否允许被搜索 */
    private Integer allowSearch;

    /** 是否允许陌生人私信 */
    private Integer allowStrangerMsg;

    /** 推送开关 */
    private Integer pushEnabled;

    /** 感兴趣的分类/话题标签 */
    private java.util.List<String> interests;
}
