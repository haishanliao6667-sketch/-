package com.campus.market.controller;

import com.campus.market.common.Result;
import com.campus.market.dto.MessageReadRequest;
import com.campus.market.dto.MessageSendRequest;
import com.campus.market.service.MessageService;
import com.campus.market.vo.ConversationVO;
import com.campus.market.vo.MessagePageVO;
import com.campus.market.vo.MessageVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 私信：发消息、会话列表、离线补齐、已读与未读数。
 */
@Tag(name = "11 私信", description = "会话列表、消息三态、离线补齐、未读计数")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @Operation(summary = "发送私信",
            description = "仅好友可发起，非好友需对方开启「允许陌生人私信」；"
                    + "clientMsgId 为幂等键，重发不会产生重复消息；内容会过机审")
    @PostMapping("/messages")
    public Result<MessageVO> send(@Valid @RequestBody MessageSendRequest req) {
        return Result.ok("已发送", messageService.send(req));
    }

    @Operation(summary = "会话列表", description = "按最后消息时间倒序，带对方信息与未读数")
    @GetMapping("/conversations")
    public Result<List<ConversationVO>> conversations() {
        return Result.ok(messageService.conversations());
    }

    @Operation(summary = "拉取消息 / 离线补齐",
            description = "afterSeq 传上次拿到的最大 seq，即可只取新消息；不传则从头拉前 100 条")
    @GetMapping("/conversations/{id}/messages")
    public Result<MessagePageVO> messages(
            @PathVariable Long id,
            @RequestParam(required = false) Long afterSeq,
            @RequestParam(defaultValue = "50") long size) {
        return Result.ok(messageService.messages(id, afterSeq, size));
    }

    @Operation(summary = "标记已读",
            description = "传 lastSeq 表示读到第几条，不传则整个会话已读；同时清零该会话未读数")
    @PostMapping("/conversations/{id}/read")
    public Result<Void> read(@PathVariable Long id,
                             @RequestBody(required = false) MessageReadRequest req) {
        messageService.markRead(id, req == null ? null : req.getLastSeq());
        return Result.ok("已标记已读", null);
    }

    @Operation(summary = "删除会话", description = "只删自己这一侧，对方不受影响；对方再发消息会重新出现")
    @DeleteMapping("/conversations/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        messageService.deleteConversation(id);
        return Result.ok("已删除会话", null);
    }

    @Operation(summary = "全部会话未读总数", description = "底部导航红点用")
    @GetMapping("/messages/unread-count")
    public Result<Long> unreadTotal() {
        return Result.ok(messageService.unreadTotal());
    }

    @Operation(summary = "与某人的历史消息", description = "没有会话时返回空列表，不自动创建")
    @GetMapping("/messages/with/{userId}")
    public Result<List<MessageVO>> withUser(@PathVariable Long userId) {
        return Result.ok(messageService.conversationWith(userId));
    }
}
