package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 私信会话（表 t_conversation）。
 */
@Data
@TableName("t_conversation")
public class Conversation {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 较小ID一方 */
    private Long userA;

    /** 较大ID一方 */
    private Long userB;

    /** 最后一条消息 */
    private Long lastMsgId;

    /** 最后一条摘要 */
    private String lastMsgText;

    private LocalDateTime lastMsgTime;

    /** a的未读数 */
    private Integer aUnread;

    /** b的未读数 */
    private Integer bUnread;

    /** a是否删除会话 */
    private Integer aDeleted;

    /** b是否删除会话 */
    private Integer bDeleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
