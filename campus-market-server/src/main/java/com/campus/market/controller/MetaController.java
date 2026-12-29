package com.campus.market.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.entity.Campus;
import com.campus.market.entity.ItemCategory;
import com.campus.market.entity.PostCategory;
import com.campus.market.entity.Topic;
import com.campus.market.mapper.CampusMapper;
import com.campus.market.mapper.ItemCategoryMapper;
import com.campus.market.mapper.PostCategoryMapper;
import com.campus.market.mapper.TopicMapper;
import com.campus.market.service.ItemService;
import com.campus.market.service.PostService;
import com.campus.market.service.ReviewService;
import com.campus.market.vo.ItemVO;
import com.campus.market.vo.PostVO;
import com.campus.market.vo.ReviewVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 基础元数据：校区、板块、类目、话题，以及用户主页的动态列表。
 * <p>这些接口都是游客可访问的，客户端启动时一次性拉取并缓存。</p>
 */
@Tag(name = "04 基础数据")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MetaController {

    private final CampusMapper campusMapper;
    private final PostCategoryMapper postCategoryMapper;
    private final ItemCategoryMapper itemCategoryMapper;
    private final TopicMapper topicMapper;
    private final PostService postService;
    private final ItemService itemService;
    private final ReviewService reviewService;

    @Operation(summary = "校区列表")
    @GetMapping("/campuses")
    public Result<List<Campus>> campuses() {
        return Result.ok(campusMapper.selectList(
                Wrappers.<Campus>lambdaQuery().orderByAsc(Campus::getSortNo)));
    }

    @Operation(summary = "动态分类板块")
    @GetMapping("/categories/posts")
    public Result<List<PostCategory>> postCategories() {
        return Result.ok(postCategoryMapper.selectList(
                Wrappers.<PostCategory>lambdaQuery()
                        .eq(PostCategory::getEnabled, 1)
                        .orderByAsc(PostCategory::getSortNo)));
    }

    @Operation(summary = "商品类目")
    @GetMapping("/categories/items")
    public Result<List<ItemCategory>> itemCategories() {
        return Result.ok(itemCategoryMapper.selectList(
                Wrappers.<ItemCategory>lambdaQuery()
                        .eq(ItemCategory::getEnabled, 1)
                        .orderByAsc(ItemCategory::getSortNo)));
    }

    @Operation(summary = "热门话题")
    @GetMapping("/topics/hot")
    public Result<List<Topic>> hotTopics(@RequestParam(defaultValue = "20") int limit) {
        return Result.ok(topicMapper.selectList(
                Wrappers.<Topic>lambdaQuery()
                        .eq(Topic::getStatus, 1)
                        .orderByDesc(Topic::getHotScore)
                        .last("limit " + Math.min(Math.max(limit, 1), 50))));
    }

    @Operation(summary = "某用户的动态列表", description = "游客可访问")
    @GetMapping("/users/{id}/posts")
    public Result<PageResult<PostVO>> userPosts(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(postService.userPosts(id, page, size));
    }

    @Operation(summary = "某用户的商品列表", description = "游客可访问；本人可见全部状态，他人只见在售/已预订/已售出")
    @GetMapping("/users/{id}/items")
    public Result<PageResult<ItemVO>> userItems(
            @RequestParam(required = false) java.util.List<Integer> excludeStatus,
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(itemService.userItems(id, page, size, excludeStatus));
    }

    @Operation(summary = "某用户收到的交易评价", description = "游客可访问，个人主页「评价」页签用")
    @GetMapping("/users/{id}/reviews")
    public Result<PageResult<ReviewVO>> userReviews(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(reviewService.listByUser(id, page, size));
    }
}
