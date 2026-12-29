package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.PageResult;
import com.campus.market.common.UserContext;
import com.campus.market.entity.Notification;
import com.campus.market.mapper.NotificationMapper;
import com.campus.market.vo.NotificationVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 站内通知。
 *
 * <p>通知的产生是「点赞/评论」等写操作的副作用，不应阻塞主流程，
 * 也不应因为通知失败而回滚业务，因此统一异步执行、异常吞掉并记日志。</p>
 *
 * <p>后续接入 WebSocket 后，只需在此处追加一条在线推送，业务代码无需改动。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    /** 通知类型 */
    public static final int TYPE_LIKE = 1;
    public static final int TYPE_COMMENT = 2;
    public static final int TYPE_MENTION = 3;
    public static final int TYPE_FOLLOW = 4;
    public static final int TYPE_FRIEND_REQUEST = 5;
    public static final int TYPE_ORDER = 6;
    public static final int TYPE_AUDIT = 7;
    public static final int TYPE_SYSTEM = 8;

    /** 目标类型 */
    public static final int TARGET_POST = 1;
    public static final int TARGET_COMMENT = 2;
    public static final int TARGET_ITEM = 3;
    public static final int TARGET_USER = 4;
    public static final int TARGET_ORDER = 5;

    private final NotificationMapper notificationMapper;

    @Async
    public void push(Long toUserId, int type, String title, String content,
                     int targetType, Long targetId, Long fromUserId) {
        if (toUserId == null || toUserId <= 0) {
            return;
        }
        // 自己操作自己，不产生通知
        if (fromUserId != null && fromUserId.equals(toUserId)) {
            return;
        }
        try {
            Notification n = new Notification();
            n.setUserId(toUserId);
            n.setType(type);
            n.setTitle(truncate(title, 60));
            n.setContent(truncate(content, 240));
            n.setTargetType(targetType);
            n.setTargetId(targetId == null ? 0L : targetId);
            n.setFromUserId(fromUserId == null ? 0L : fromUserId);
            n.setIsRead(0);
            notificationMapper.insert(n);
        } catch (Exception e) {
            log.warn("通知写入失败，已忽略：to={} type={} err={}", toUserId, type, e.getMessage());
        }
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    /* ================================================================== */
    /* 读取与已读（M6-06 系统通知）                                        */
    /* ================================================================== */

    /**
     * 我的通知列表。
     *
     * @param type       通知类型，为空表示全部
     * @param unreadOnly 只看未读
     */
    public PageResult<NotificationVO> list(Integer type, Boolean unreadOnly, long page, long size) {
        Long me = UserContext.requireUserId();
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 50);

        var wrapper = Wrappers.<Notification>lambdaQuery()
                .eq(Notification::getUserId, me);
        if (type != null) {
            wrapper.eq(Notification::getType, type);
        }
        if (Boolean.TRUE.equals(unreadOnly)) {
            wrapper.eq(Notification::getIsRead, 0);
        }
        wrapper.orderByDesc(Notification::getId);

        Page<Notification> result = notificationMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<NotificationVO> records = result.getRecords().stream()
                .map(this::toVO)
                .collect(Collectors.toList());
        return PageResult.of(result.getTotal(), safePage, safeSize, records);
    }

    /** 未读通知数，给红点用 */
    public long unreadCount() {
        Long me = UserContext.requireUserId();
        Long count = notificationMapper.selectCount(Wrappers.<Notification>lambdaQuery()
                .eq(Notification::getUserId, me)
                .eq(Notification::getIsRead, 0));
        return count == null ? 0 : count;
    }

    /**
     * 标记已读。
     *
     * @param ids 指定通知ID；为空表示「全部标记已读」
     */
    @Transactional
    public void markRead(List<Long> ids) {
        Long me = UserContext.requireUserId();
        var update = Wrappers.<Notification>lambdaUpdate()
                .eq(Notification::getUserId, me)
                .eq(Notification::getIsRead, 0)
                .set(Notification::getIsRead, 1);
        if (ids != null && !ids.isEmpty()) {
            update.in(Notification::getId, ids);
        }
        int rows = notificationMapper.update(null, update);
        log.debug("用户 {} 标记已读 {} 条通知", me, rows);
    }

    private NotificationVO toVO(Notification notification) {
        NotificationVO vo = new NotificationVO();
        vo.setId(notification.getId());
        vo.setType(notification.getType());
        vo.setTypeText(NotificationVO.typeText(notification.getType()));
        vo.setTitle(notification.getTitle());
        vo.setContent(notification.getContent());
        vo.setTargetType(notification.getTargetType());
        vo.setTargetId(notification.getTargetId());
        vo.setFromUserId(notification.getFromUserId());
        vo.setRead(notification.getIsRead() != null && notification.getIsRead() == 1);
        vo.setCreatedAt(notification.getCreatedAt());
        return vo;
    }
}
