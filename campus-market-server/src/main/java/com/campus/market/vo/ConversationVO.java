package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 会话列表条目。
 */
@Data
public class ConversationVO {

    private Long id;

    /** 对方是谁（我自己那一侧不展示） */
    private UserBriefVO peer;

    private Long lastMsgId;

    private String lastMsgText;

    private LocalDateTime lastMsgTime;

    /** 我在这个会话里的未读数 */
    private Integer unread;

    /** 我是否删除了这个会话（删了还能被新消息重新激活） */
    private Boolean deleted;

    /** 附带一页消息，客户端打开会话时省一次请求（可选下发） */
    private List<MessageVO> recentMessages;
}
