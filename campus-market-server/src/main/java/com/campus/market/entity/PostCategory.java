package com.campus.market.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 动态分类板块（表 t_post_category）。
 */
@Data
@TableName("t_post_category")
public class PostCategory {

    /** 分类ID */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 分类编码 */
    private String code;

    /** 分类名称 */
    private String name;

    /** 图标 */
    private String icon;

    /** 排序 */
    private Integer sortNo;

    /** 是否启用 1是 0否 */
    private Integer enabled;

}
