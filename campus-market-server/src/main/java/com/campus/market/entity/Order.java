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
 * 交易订单（表 t_order）。
 */
@Data
@TableName("t_order")
public class Order {

    /** 订单ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号 */
    private String orderNo;

    /** 商品 */
    private Long itemId;

    /** 商品标题快照 */
    private String itemTitle;

    /** 成交价快照 */
    private BigDecimal itemPrice;

    /** 买家 */
    private Long buyerId;

    /** 卖家 */
    private Long sellerId;

    /** 订单金额 */
    private BigDecimal amount;

    /** 0待卖家确认 1待面交 2已完成 3已取消 4已关闭(超时) 5纠纷中 */
    private Integer status;

    /** 面交核销码 */
    private String verifyCode;

    /** 核销时间 */
    private LocalDateTime verifyAt;

    /** 取消原因 */
    private String cancelReason;

    /** 买家留言 */
    private String remark;

    /** 超时关闭时间 */
    private LocalDateTime expireAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

}
