package com.campus.market.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 交易评价请求（双向评价，买卖双方各自提交一次）。
 */
@Data
public class ReviewCreateRequest {

    @NotNull(message = "请指定订单")
    private Long orderId;

    /** 1-5 分，4 分及以上计为好评 */
    @NotNull(message = "请打分")
    @Min(value = 1, message = "评分为 1-5 分")
    @Max(value = 5, message = "评分为 1-5 分")
    private Integer score;

    @Size(max = 255, message = "评价内容不超过 255 字")
    private String content;

    /** 标签，如「描述相符」「爽快」 */
    private List<String> tags;
}
