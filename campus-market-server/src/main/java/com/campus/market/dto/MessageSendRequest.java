package com.campus.market.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 发送私信。
 *
 * <p>{@code clientMsgId} 是<b>幂等键</b>：客户端在本地生成后随消息一起发出，
 * 网络超时重发时服务端凭它认出「这条已经收过了」，不会产生重复消息。
 * 缺省时服务端会生成一个（此时幂等性由客户端负责）。</p>
 */
@Data
public class MessageSendRequest {

    @NotNull(message = "请选择接收人")
    private Long toUserId;

    /** 1文字 2图片 3商品卡片 */
    private Integer contentType;

    /** 文字内容；图片为 URL；商品卡片为 JSON */
    private String content;

    /** 客户端消息ID，用于去重与重发 */
    private String clientMsgId;
}
