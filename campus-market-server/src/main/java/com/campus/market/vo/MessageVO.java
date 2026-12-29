package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 单条私信。
 */
@Data
public class MessageVO {

    private Long id;

    private Long conversationId;

    /** 会话内单调递增序号，客户端据此排序与断线补齐 */
    private Long seq;

    private Long fromUserId;

    private Long toUserId;

    /** 1文字 2图片 3商品卡片 */
    private Integer contentType;

    private String content;

    /** 0发送中 1已送达 2已读 3发送失败 */
    private Integer status;

    private String statusText;

    private LocalDateTime readAt;

    private LocalDateTime createdAt;

    /** 是否由当前用户发出 */
    private Boolean mine;

    /** 客户端消息ID，客户端用它把本地乐观消息与服务端消息对上 */
    private String clientMsgId;

    public static String statusText(Integer status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case 0 -> "发送中";
            case 1 -> "已送达";
            case 2 -> "已读";
            case 3 -> "发送失败";
            default -> "未知";
        };
    }
}
