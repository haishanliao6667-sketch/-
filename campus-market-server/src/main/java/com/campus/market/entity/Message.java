package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 私信消息（表 t_message）。
 */
@Data
@TableName("t_message")
public class Message {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会话 */
    private Long conversationId;

    /** 会话内单调递增序号 */
    private Long seq;

    /** 发送者 */
    private Long fromUserId;

    /** 接收者 */
    private Long toUserId;

    /** 客户端消息ID（去重） */
    private String clientMsgId;

    /** 1文字 2图片 3商品卡片 */
    private Integer contentType;

    /** 内容或JSON */
    private String content;

    /** 0发送中 1已送达 2已读 3发送失败 */
    private Integer status;

    private LocalDateTime readAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
