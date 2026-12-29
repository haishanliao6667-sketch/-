package com.campus.market.dto;

import lombok.Data;

/**
 * 标记会话已读。
 *
 * <p>传 {@code lastSeq} 表示「我读到第几条」，只把 seq 不超过它的消息置为已读；
 * 不传则整个会话全部已读。</p>
 */
@Data
public class MessageReadRequest {

    private Long lastSeq;
}
