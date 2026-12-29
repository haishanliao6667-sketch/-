package com.campus.market.controller;

import com.campus.market.common.Result;
import com.campus.market.service.SearchService;
import com.campus.market.vo.SearchVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 全站搜索。
 */
@Tag(name = "15 搜索", description = "动态 / 商品 / 用户 全站搜索")
@RestController
@RequestMapping("/api/v1/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchService searchService;

    @Operation(summary = "全站搜索",
            description = "type 取值 all（默认）/ post / item / user；游客可访问，会排除互相拉黑的用户")
    @GetMapping
    public Result<SearchVO> search(
            @RequestParam String keyword,
            @RequestParam(required = false, defaultValue = "all") String type,
            @RequestParam(required = false) Integer limit) {
        return Result.ok(searchService.search(keyword, type, limit));
    }
}
