package com.campus.market.controller;

import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.service.NotificationService;
import com.campus.market.vo.NotificationVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 站内通知：点赞、评论、好友申请、订单、认证审核结果都在这里。
 *
 * <p>在这之前通知一直在往库里写（t_notification 已有几十条），却没有读的接口，
 * 等于只写不读；这个 Controller 把出口补上了。</p>
 */
@Tag(name = "12 通知", description = "站内通知列表、未读数、标记已读")
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @Operation(summary = "通知列表",
            description = "type 可按类型过滤（1点赞 2评论 4关注 5好友申请 6订单 7审核 8系统），"
                    + "unreadOnly=true 只看未读")
    @GetMapping
    public Result<PageResult<NotificationVO>> list(
            @RequestParam(required = false) Integer type,
            @RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return Result.ok(notificationService.list(type, unreadOnly, page, size));
    }

    @Operation(summary = "未读通知数", description = "红点用")
    @GetMapping("/unread-count")
    public Result<Long> unreadCount() {
        return Result.ok(notificationService.unreadCount());
    }

    @Operation(summary = "标记已读", description = "传 ids 指定几条；不传则全部标记已读")
    @PostMapping("/read")
    public Result<Void> read(@RequestBody(required = false) List<Long> ids) {
        notificationService.markRead(ids);
        return Result.ok("已标记已读", null);
    }
}
