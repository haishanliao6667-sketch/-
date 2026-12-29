package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 好友关系（双行对称存储）（表 t_friendship）。
 */
@Data
@TableName("t_friendship")
public class Friendship {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 拥有者 */
    private Long userId;

    /** 好友 */
    private Long friendId;

    /** 备注名 */
    private String remark;

    /** 分组 */
    private String groupName;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
