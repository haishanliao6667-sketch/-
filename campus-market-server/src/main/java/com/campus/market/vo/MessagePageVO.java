package com.campus.market.vo;

import lombok.Data;

import java.util.List;

/**
 * 消息分页结果（离线补齐用）。
 *
 * <p>不用 {@code PageResult}：私信是「按 seq 往后拉」而不是按页码跳，
 * 客户端只需要知道「还有没有更新的」和「最后一条的 seq 是多少」。</p>
 */
@Data
public class MessagePageVO {

    private List<MessageVO> records;

    /** 还有更多（本次拉满了 size 条就认为可能还有） */
    private Boolean hasMore;

    /** 本批最后一条的 seq，下次带 afterSeq=lastSeq 继续拉 */
    private Long lastSeq;

    public static MessagePageVO of(List<MessageVO> records, int size) {
        MessagePageVO vo = new MessagePageVO();
        vo.setRecords(records);
        vo.setHasMore(records != null && records.size() >= size);
        vo.setLastSeq(records == null || records.isEmpty()
                ? null : records.get(records.size() - 1).getSeq());
        return vo;
    }
}
