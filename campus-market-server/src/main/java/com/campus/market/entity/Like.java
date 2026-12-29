package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 点赞（唯一键防重）（表 t_like）。
 */
@Data
@TableName("t_like")
public class Like {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 点赞人 */
    private Long userId;

    /** 1动态 2评论 3商品 */
    private Integer targetType;

    /** 目标ID */
    private Long targetId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
