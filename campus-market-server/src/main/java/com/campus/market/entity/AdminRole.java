package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 管理员角色（RBAC）（表 t_admin_role）。
 */
@Data
@TableName("t_admin_role")
public class AdminRole {

    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 管理员用户 */
    private Long userId;

    /** SUPER_ADMIN / MODERATOR / SUPPORT */
    private String role;

    private Long grantedBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
