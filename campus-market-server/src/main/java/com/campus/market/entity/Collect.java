package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 收藏（表 t_collect）。
 */
@Data
@TableName("t_collect")
public class Collect {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 收藏人 */
    private Long userId;

    /** 1动态 2商品 */
    private Integer targetType;

    /** 目标ID */
    private Long targetId;

    /** 收藏夹 */
    private String folder;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
