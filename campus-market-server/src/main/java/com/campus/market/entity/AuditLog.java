package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 管理操作审计日志（表 t_audit_log）。
 */
@Data
@TableName("t_audit_log")
public class AuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 操作人 */
    private Long adminId;

    /** 操作人昵称快照 */
    private String adminName;

    /** 动作：POST_OFFLINE/BAN_USER/… */
    private String action;

    /** 对象类型 */
    private String targetType;

    /** 对象ID */
    private Long targetId;

    /** 详情 */
    private String detail;

    /** 来源IP */
    private String ip;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
