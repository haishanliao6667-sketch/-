package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 举报（表 t_report）。
 */
@Data
@TableName("t_report")
public class Report {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 举报人 */
    private Long reporterId;

    /** 1动态 2评论 3商品 4用户 5私信 */
    private Integer targetType;

    /** 目标ID */
    private Long targetId;

    /** 1广告 2诈骗 3色情 4违法 5辱骂 6侵权 9其他 */
    private Integer reasonCode;

    /** 补充说明 */
    private String reasonText;

    /** 证据图片 */
    private String evidence;

    /** 0待处理 1已处理 2已驳回 */
    private Integer status;

    /** 处理人 */
    private Long handlerId;

    /** 处置动作：下架/禁言/封禁/驳回 */
    private String handleAction;

    /** 处理说明（反馈给举报人） */
    private String handleNote;

    private LocalDateTime handledAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
