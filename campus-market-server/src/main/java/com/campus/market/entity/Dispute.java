package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 交易纠纷（表 t_dispute）。
 */
@Data
@TableName("t_dispute")
public class Dispute {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单 */
    private Long orderId;

    /** 发起人 */
    private Long userId;

    /** 纠纷说明 */
    private String reason;

    /** 凭证图片 */
    private String evidence;

    /** 0待处理 1处理中 2已解决 3已驳回 */
    private Integer status;

    /** 处理人 */
    private Long handlerId;

    /** 处理结果 */
    private String handleResult;

    private LocalDateTime handledAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
