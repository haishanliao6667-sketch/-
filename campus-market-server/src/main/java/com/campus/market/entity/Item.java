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
 * 闲置商品（表 t_item）。
 */
@Data
@TableName("t_item")
public class Item {

    /** 商品ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 卖家 */
    private Long userId;

    /** 类目 */
    private Integer categoryId;

    /** 标题 */
    private String title;

    /** 描述 */
    private String description;

    /** 图片数组 */
    private String images;

    /** 价格 */
    private BigDecimal price;

    /** 原价 */
    private BigDecimal originalPrice;

    /** 可否议价 */
    private Integer negotiable;

    /** 成色 10全新 9几乎全新 8轻微使用 7明显使用 5能用 */
    private Integer conditionLevel;

    /** 0面交 1自提 2快递 3均可 */
    private Integer tradeMode;

    /** 校区 */
    private Integer campusId;

    /** 楼栋 */
    private String building;

    /** 0待审 1在售 2已预订 3已售出 4已下架 5违规下架 */
    private Integer status;

    /** 审核级别 */
    private Integer auditLevel;

    /** 命中词 */
    private String auditHits;

    /** 人工复核：0无需复核 1待复核 2已通过 3已驳回 */
    private Integer reviewStatus;

    /** 浏览数 */
    private Integer viewCount;

    /** 想要数 */
    private Integer wantCount;

    /** 关联课程号（教材专用检索） */
    private String courseCode;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

}
