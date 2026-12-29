package com.campus.market.controller;

import com.campus.market.common.Result;
import com.campus.market.dto.ReviewCreateRequest;
import com.campus.market.service.ReviewService;
import com.campus.market.vo.ReviewVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 交易评价：下单双方在订单完成后互评，评价计入信用分。
 */
@Tag(name = "08 交易评价", description = "双向评价与订单评价查询")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    @Operation(summary = "提交评价",
            description = "仅已完成订单的买卖双方可提交，每人一次；写入后立即重算对方好评率与信用分")
    @PostMapping("/reviews")
    public Result<ReviewVO> create(@Valid @RequestBody ReviewCreateRequest req) {
        return Result.ok("评价成功", reviewService.create(req));
    }

    @Operation(summary = "某订单的双方评价", description = "仅该订单的买卖双方可见")
    @GetMapping("/orders/{id}/reviews")
    public Result<List<ReviewVO>> byOrder(@PathVariable Long id) {
        return Result.ok(reviewService.listByOrder(id));
    }
}
