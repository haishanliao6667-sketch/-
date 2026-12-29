package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 黑名单（表 t_block）。
 */
@Data
@TableName("t_block")
public class Block {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 拉黑发起人 */
    private Long userId;

    /** 被拉黑 */
    private Long blockUserId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
