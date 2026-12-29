package com.campus.market.controller;

import com.campus.market.common.BizException;
import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.common.ResultCode;
import com.campus.market.dto.CommentCreateRequest;
import com.campus.market.dto.InteractionRequest;
import com.campus.market.service.InteractionService;
import com.campus.market.vo.CommentVO;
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
 * 互动：点赞、收藏、评论与回复。
 */
@Tag(name = "05 互动", description = "点赞、收藏、评论与楼中楼回复")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class InteractionController {

    private final InteractionService interactionService;

    /* ---------------- 点赞 ---------------- */

    @Operation(summary = "点赞", description = "缓存原子去重 + 数据库唯一键兜底；重复点赞返回 30005")
    @PostMapping("/likes")
    public Result<Integer> like(@Valid @RequestBody InteractionRequest req) {
        return Result.ok("点赞成功", interactionService.like(req.getTargetType(), req.getTargetId()));
    }

    @Operation(summary = "取消点赞",
            description = "幂等：未点过赞也返回成功。参数可放请求体，也可放 query —— "
                    + "微信小程序的 DELETE 请求带不了 body，只能拼 query")
    @DeleteMapping("/likes")
    public Result<Integer> unlike(@RequestBody(required = false) InteractionRequest body,
                                  @RequestParam(required = false) Integer targetType,
                                  @RequestParam(required = false) Long targetId) {
        Integer type = body != null && body.getTargetType() != null ? body.getTargetType() : targetType;
        Long id = body != null && body.getTargetId() != null ? body.getTargetId() : targetId;
        requireTarget(type, id);
        return Result.ok("已取消", interactionService.unlike(type, id));
    }

    /* ---------------- 收藏 ---------------- */

    @Operation(summary = "收藏")
    @PostMapping("/collects")
    public Result<Void> collect(@Valid @RequestBody InteractionRequest req) {
        interactionService.collect(req.getTargetType(), req.getTargetId(), req.getFolder());
        return Result.ok("收藏成功", null);
    }

    @Operation(summary = "取消收藏", description = "参数可放请求体，也可放 query（小程序 DELETE 带不了 body）")
    @DeleteMapping("/collects")
    public Result<Void> uncollect(@RequestBody(required = false) InteractionRequest body,
                                  @RequestParam(required = false) Integer targetType,
                                  @RequestParam(required = false) Long targetId) {
        Integer type = body != null && body.getTargetType() != null ? body.getTargetType() : targetType;
        Long id = body != null && body.getTargetId() != null ? body.getTargetId() : targetId;
        requireTarget(type, id);
        interactionService.uncollect(type, id);
        return Result.ok("已取消收藏", null);
    }

    /** DELETE 接口的参数兜底：请求体与 query 都没给就报参数错误，避免空指针 */
    private void requireTarget(Integer targetType, Long targetId) {
        if (targetType == null || targetType <= 0 || targetId == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "缺少 targetType / targetId");
        }
    }

    /* ---------------- 评论 ---------------- */

    @Operation(summary = "发表评论或回复", description = "parentId 不为 0 时为回复，自动挂到根评论下")
    @PostMapping("/posts/{postId}/comments")
    public Result<CommentVO> comment(@PathVariable Long postId,
                                     @Valid @RequestBody CommentCreateRequest req) {
        return Result.ok("评论成功", interactionService.addComment(postId, req));
    }

    @Operation(summary = "评论列表", description = "一级评论分页，每条带前 2 条回复；游客可访问")
    @GetMapping("/posts/{postId}/comments")
    public Result<PageResult<CommentVO>> comments(
            @PathVariable Long postId,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(interactionService.listComments(postId, page, size));
    }

    @Operation(summary = "展开某条评论的全部回复")
    @GetMapping("/comments/{rootId}/replies")
    public Result<List<CommentVO>> replies(@PathVariable Long rootId) {
        return Result.ok(interactionService.listReplies(rootId));
    }

    @Operation(summary = "删除评论", description = "评论作者或动态作者可删除")
    @DeleteMapping("/comments/{id}")
    public Result<Void> deleteComment(@PathVariable Long id) {
        interactionService.deleteComment(id);
        return Result.ok("已删除", null);
    }
}
