package com.campus.market.controller;

import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.dto.FriendRequestCreate;
import com.campus.market.dto.FriendUpdateRequest;
import com.campus.market.service.FriendService;
import com.campus.market.vo.FriendRequestVO;
import com.campus.market.vo.FriendVO;
import com.campus.market.vo.RelationVO;
import com.campus.market.vo.UserBriefVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 好友关系：申请、处理、列表、备注分组、删除与黑名单。
 *
 * <p>全部接口都需要登录；发送申请与处理申请还要求已完成学号认证。</p>
 */
@Tag(name = "10 好友关系", description = "好友申请、分组备注、共同好友、黑名单")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class FriendController {

    private final FriendService friendService;

    /* ---------------- 好友申请 ---------------- */

    @Operation(summary = "发起好友申请",
            description = "需已完成认证；不能加自己、不能重复申请；若对方已先申请你则直接成为好友")
    @PostMapping("/friends/requests")
    public Result<FriendRequestVO> send(@Valid @RequestBody FriendRequestCreate req) {
        return Result.ok("申请已发送", friendService.sendRequest(req));
    }

    @Operation(summary = "好友申请列表",
            description = "box=in 收到的（默认）/ out 发出的；status 缺省只看待处理，传具体值可查历史")
    @GetMapping("/friends/requests")
    public Result<PageResult<FriendRequestVO>> requests(
            @RequestParam(required = false, defaultValue = "in") String box,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(friendService.requests(box, status, page, size));
    }

    @Operation(summary = "待处理申请数", description = "给底部导航红点用")
    @GetMapping("/friends/requests/pending-count")
    public Result<Long> pendingCount() {
        return Result.ok(friendService.pendingCount());
    }

    @Operation(summary = "同意好友申请")
    @PostMapping("/friends/requests/{id}/accept")
    public Result<Void> accept(@PathVariable Long id) {
        friendService.acceptRequest(id);
        return Result.ok("已添加为好友", null);
    }

    @Operation(summary = "拒绝好友申请")
    @PostMapping("/friends/requests/{id}/reject")
    public Result<Void> reject(@PathVariable Long id) {
        friendService.rejectRequest(id);
        return Result.ok("已拒绝", null);
    }

    /* ---------------- 好友列表 ---------------- */

    @Operation(summary = "好友列表", description = "按分组、备注名排序；groupName 可筛选某个分组")
    @GetMapping("/friends")
    public Result<PageResult<FriendVO>> list(
            @RequestParam(required = false) String groupName,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "50") long size) {
        return Result.ok(friendService.listFriends(groupName, page, size));
    }

    @Operation(summary = "修改备注与分组")
    @PutMapping("/friends/{friendId}")
    public Result<Void> update(@PathVariable Long friendId,
                               @Valid @RequestBody FriendUpdateRequest req) {
        friendService.updateFriend(friendId, req);
        return Result.ok("已保存", null);
    }

    @Operation(summary = "删除好友", description = "双向删除好友关系")
    @DeleteMapping("/friends/{friendId}")
    public Result<Void> remove(@PathVariable Long friendId) {
        friendService.removeFriend(friendId);
        return Result.ok("已删除好友", null);
    }

    /* ---------------- 关系与共同好友 ---------------- */

    @Operation(summary = "我与某人的关系",
            description = "none / friend / request_sent / request_received / blocked / blocked_me")
    @GetMapping("/friends/{userId}/relation")
    public Result<RelationVO> relation(@PathVariable Long userId) {
        return Result.ok(friendService.relation(userId));
    }

    @Operation(summary = "共同好友名单", description = "最多 20 人，个人主页展示入口用")
    @GetMapping("/friends/{userId}/mutual")
    public Result<List<UserBriefVO>> mutual(@PathVariable Long userId) {
        return Result.ok(friendService.mutualFriends(userId));
    }

    /* ---------------- 黑名单 ---------------- */

    @Operation(summary = "拉黑", description = "单向；连带解除好友关系。重复拉黑幂等")
    @PostMapping("/blocks/{userId}")
    public Result<Void> block(@PathVariable Long userId) {
        friendService.block(userId);
        return Result.ok("已拉黑", null);
    }

    @Operation(summary = "解除拉黑", description = "幂等")
    @DeleteMapping("/blocks/{userId}")
    public Result<Void> unblock(@PathVariable Long userId) {
        friendService.unblock(userId);
        return Result.ok("已解除拉黑", null);
    }

    @Operation(summary = "黑名单列表")
    @GetMapping("/blocks")
    public Result<List<FriendVO>> blocks() {
        return Result.ok(friendService.blockList());
    }
}
