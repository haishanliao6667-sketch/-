package com.campus.market.controller;

import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.dto.PostCreateRequest;
import com.campus.market.service.PostService;
import com.campus.market.vo.PostVO;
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

/**
 * 社区动态。
 */
@Tag(name = "03 社区内容", description = "发布动态、四路信息流、详情与删除")
@RestController
@RequestMapping("/api/v1/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;

    @Operation(summary = "发布动态", description = "需要已完成学号认证；正文会先过内容机审")
    @PostMapping
    public Result<PostVO> create(@Valid @RequestBody PostCreateRequest req) {
        return Result.ok("发布成功", postService.create(req));
    }

    @Operation(summary = "信息流",
            description = "flow 取值：latest 最新 / campus 同校区 / follow 好友 / recommend 推荐（默认 latest）")
    @GetMapping("/feed")
    public Result<PageResult<PostVO>> feed(
            @RequestParam(required = false, defaultValue = "latest") String flow,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(postService.feed(flow, categoryId, null, page, size));
    }

    @Operation(summary = "动态详情", description = "游客可访问，会累加浏览量")
    @GetMapping("/{id}")
    public Result<PostVO> detail(@PathVariable Long id) {
        return Result.ok(postService.detail(id));
    }

    @Operation(summary = "删除动态", description = "仅作者本人可删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        postService.delete(id);
        return Result.ok("已删除", null);
    }
}
