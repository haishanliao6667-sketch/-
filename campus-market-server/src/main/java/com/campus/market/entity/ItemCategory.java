package com.campus.market.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 商品类目（表 t_item_category）。
 */
@Data
@TableName("t_item_category")
public class ItemCategory {

    /** 类目ID */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 父类目，0为顶级 */
    private Integer parentId;

    /** 类目名称 */
    private String name;

    /** 图标 */
    private String icon;

    /** 排序 */
    private Integer sortNo;

    /** 是否启用 */
    private Integer enabled;

}
