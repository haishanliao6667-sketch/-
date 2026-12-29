package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 好友申请（表 t_friend_request）。
 */
@Data
@TableName("t_friend_request")
public class FriendRequest {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 申请人 */
    private Long fromUserId;

    /** 被申请人 */
    private Long toUserId;

    /** 附言 */
    private String message;

    /** 0待处理 1已同意 2已拒绝 3已过期 */
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    private LocalDateTime handledAt;

}
