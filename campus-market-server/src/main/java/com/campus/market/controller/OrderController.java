package com.campus.market.controller;

import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.dto.OrderCancelRequest;
import com.campus.market.dto.OrderCreateRequest;
import com.campus.market.dto.OrderVerifyRequest;
import com.campus.market.service.OrderService;
import com.campus.market.vo.OrderVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 交易订单：下单、卖家确认、面交核销、取消与查询。
 *
 * <p>平台只做信息撮合：订单不产生任何支付、担保或资金托管动作，
 * 面交核销只是「双方确认线下已交付」的凭证。</p>
 */
@Tag(name = "07 交易订单", description = "下单、确认、面交核销、取消与订单查询")
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @Operation(summary = "下单",
            description = "需已完成学号认证；同一买家对同一商品重复下单会返回原订单（幂等），"
                    + "并发下单由条件更新保证只有一单成功")
    @PostMapping
    public Result<OrderVO> create(@Valid @RequestBody OrderCreateRequest req) {
        return Result.ok("下单成功，等待卖家确认", orderService.create(req));
    }

    @Operation(summary = "订单列表",
            description = "role：buyer 我买到的 / seller 我卖出的 / 缺省为全部；status 可按订单状态过滤")
    @GetMapping
    public Result<PageResult<OrderVO>> list(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(orderService.list(role, status, page, size));
    }

    @Operation(summary = "订单详情",
            description = "仅买卖双方可看；核销码只下发给买家")
    @GetMapping("/{id}")
    public Result<OrderVO> detail(@PathVariable Long id) {
        return Result.ok(orderService.detail(id));
    }

    @Operation(summary = "卖家确认订单", description = "待卖家确认 → 待面交")
    @PostMapping("/{id}/confirm")
    public Result<OrderVO> confirm(@PathVariable Long id) {
        return Result.ok("已确认，请按约定面交", orderService.confirm(id));
    }

    @Operation(summary = "面交核销",
            description = "仅卖家可操作：线下交付后输入买家出示的 6 位核销码，订单转「已完成」，商品转「已售出」")
    @PostMapping("/{id}/verify")
    public Result<OrderVO> verify(@PathVariable Long id, @Valid @RequestBody OrderVerifyRequest req) {
        return Result.ok("核销成功，交易完成", orderService.verify(id, req.getCode()));
    }

    @Operation(summary = "取消订单",
            description = "买家或卖家均可，仅限待确认/待面交；取消后商品自动回到在售")
    @PostMapping("/{id}/cancel")
    public Result<OrderVO> cancel(@PathVariable Long id,
                                  @RequestBody(required = false) OrderCancelRequest req) {
        String reason = req == null ? null : req.getReason();
        return Result.ok("订单已取消", orderService.cancel(id, reason));
    }
}
