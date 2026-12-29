package com.campus.market.controller;

import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.dto.ReportCreateRequest;
import com.campus.market.service.ReportService;
import com.campus.market.vo.ReportVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户侧举报入口（M10-03 的前半段）。
 */
@Tag(name = "13 举报", description = "提交举报、查看自己的举报进度")
@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @Operation(summary = "提交举报",
            description = "targetType：1动态 2评论 3商品 4用户 5私信；"
                    + "reasonCode：1广告 2诈骗 3色情 4违法 5辱骂 6侵权 9其他。同一对象只能有一条待处理举报")
    @PostMapping
    public Result<Long> submit(@Valid @RequestBody ReportCreateRequest req) {
        return Result.ok("举报已提交，我们会尽快处理", reportService.submit(req));
    }

    @Operation(summary = "我提交过的举报", description = "带处理结果，用户能看到举报有没有被处置")
    @GetMapping("/mine")
    public Result<PageResult<ReportVO>> mine(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(reportService.myReports(page, size));
    }
}
