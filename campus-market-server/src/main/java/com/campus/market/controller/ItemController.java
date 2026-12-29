package com.campus.market.controller;

import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.dto.ItemCreateRequest;
import com.campus.market.dto.ItemQueryRequest;
import com.campus.market.service.ItemService;
import com.campus.market.vo.ItemVO;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 闲置商品：发布、筛选、详情、上下架与「想要」。
 */
@Tag(name = "06 闲置交易", description = "商品发布、筛选、详情、上下架与想要")
@RestController
@RequestMapping("/api/v1/items")
@RequiredArgsConstructor
public class ItemController {

    private final ItemService itemService;

    @Operation(summary = "发布商品",
            description = "需已完成学号认证；标题与描述先过违禁品识别（代写、代考、烟酒、处方药等直接拦截）")
    @PostMapping
    public Result<ItemVO> create(@Valid @RequestBody ItemCreateRequest req) {
        ItemVO vo = itemService.create(req);
        String message = vo.getStatus() != null && vo.getStatus() == ItemService.STATUS_PENDING
                ? "已提交审核，通过后可见" : "发布成功";
        return Result.ok(message, vo);
    }

    @Operation(summary = "商品列表与筛选",
            description = "游客可访问。支持 keyword / categoryId / campusId / priceMin / priceMax / "
                    + "conditionMin / tradeMode / sellerId / status；"
                    + "sort 取值：new 最新（默认）/ price_asc / price_desc / want 想要最多")
    @GetMapping
    public Result<PageResult<ItemVO>> list(ItemQueryRequest query) {
        return Result.ok(itemService.list(query));
    }

    @Operation(summary = "商品详情", description = "游客可访问；他人访问会累加浏览量")
    @GetMapping("/{id}")
    public Result<ItemVO> detail(@PathVariable Long id) {
        return Result.ok(itemService.detail(id));
    }

    @Operation(summary = "同类推荐", description = "同分类在售商品，最多 6 条")
    @GetMapping("/{id}/related")
    public Result<List<ItemVO>> related(@PathVariable Long id) {
        return Result.ok(itemService.related(id));
    }

    @Operation(summary = "编辑商品", description = "仅卖家本人；已被预订或已售出的商品不可编辑")
    @PutMapping("/{id}")
    public Result<ItemVO> update(@PathVariable Long id, @Valid @RequestBody ItemCreateRequest req) {
        return Result.ok("已保存", itemService.update(id, req));
    }

    @Operation(summary = "上架", description = "把已下架的商品重新放回在售")
    @PostMapping("/{id}/on-shelf")
    public Result<Void> onShelf(@PathVariable Long id) {
        itemService.onShelf(id);
        return Result.ok("已上架", null);
    }

    @Operation(summary = "下架", description = "交易进行中的商品需先取消订单")
    @PostMapping("/{id}/off-shelf")
    public Result<Void> offShelf(@PathVariable Long id) {
        itemService.offShelf(id);
        return Result.ok("已下架", null);
    }

    @Operation(summary = "删除商品", description = "已产生交易记录的商品只能下架，不能删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        itemService.delete(id);
        return Result.ok("已删除", null);
    }

    @Operation(summary = "想要", description = "幂等：重复想要返回当前想要数")
    @PostMapping("/{id}/want")
    public Result<Integer> want(@PathVariable Long id) {
        return Result.ok("已加入想要", itemService.want(id));
    }

    @Operation(summary = "取消想要", description = "幂等")
    @DeleteMapping("/{id}/want")
    public Result<Integer> unwant(@PathVariable Long id) {
        return Result.ok("已取消", itemService.unwant(id));
    }
}
