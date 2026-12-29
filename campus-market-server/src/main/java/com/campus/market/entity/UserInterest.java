package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户兴趣标签（表 t_user_interest）。
 */
@Data
@TableName("t_user_interest")
public class UserInterest {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 兴趣标签 */
    private String tag;

    /** 权重 */
    private Integer weight;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
