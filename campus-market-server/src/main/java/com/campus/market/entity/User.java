package com.campus.market.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户（表 t_user）。
 */
@Data
@TableName("t_user")
public class User {

    /** 用户ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 手机号（登录账号） */
    private String phone;

    /** 校园邮箱 */
    private String email;

    /** 密码哈希（BCrypt） */
    private String passwordHash;

    /** 昵称 */
    private String nickname;

    /** 头像 */
    private String avatarUrl;

    /** 个性签名 */
    private String signature;

    /** 0保密 1男 2女 */
    private Integer gender;

    /** 院系 */
    private String college;

    /** 专业 */
    private String major;

    /** 年级 */
    private String grade;

    /** 所在校区 */
    private Integer campusId;

    /** 楼栋（位置精度到楼栋） */
    private String building;

    /** 学号 */
    private String studentNo;

    /** 真实姓名（仅审核可见） */
    private String realName;

    /** 0未认证 1待审核 2已认证 3已驳回 */
    private Integer verifyStatus;

    /** 认证驳回原因 */
    private String verifyRemark;

    /** 信用分 0-100 */
    private Integer creditScore;

    /** 成交次数 */
    private Integer dealCount;

    /** 好评率 0-1 */
    private BigDecimal goodRate;

    /** 履约率 0-1 */
    private BigDecimal fulfillRate;

    /** 违规次数 */
    private Integer violateCount;

    /** 被举报成立次数 */
    private Integer reportValidCnt;

    /** 动态可见 0全校 1仅好友 */
    private Integer postVisible;

    /** 允许被搜索 1是 0否 */
    private Integer allowSearch;

    /** 允许陌生人私信 */
    private Integer allowStrangerMsg;

    /** 推送开关 */
    private Integer pushEnabled;

    /** 0正常 1禁言 2封禁 */
    private Integer status;

    /** 禁言/封禁到期时间 */
    private LocalDateTime banUntil;

    /** 最近登录 */
    private LocalDateTime lastLoginAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

}
