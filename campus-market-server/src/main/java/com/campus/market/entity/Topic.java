package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 话题标签（表 t_topic）。
 */
@Data
@TableName("t_topic")
public class Topic {

    /** 话题ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 话题名（不含#） */
    private String name;

    /** 话题简介 */
    private String description;

    /** 动态数 */
    private Integer postCount;

    /** 热度分 */
    private Integer hotScore;

    /** 1正常 0隐藏 */
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
