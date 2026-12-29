package com.campus.market.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 点赞 / 收藏 请求。
 */
@Data
public class InteractionRequest {

    /** 1动态 2评论 3商品 */
    @NotNull(message = "目标类型不能为空")
    private Integer targetType;

    @NotNull(message = "目标ID不能为空")
    private Long targetId;

    /** 收藏夹名称，仅收藏使用 */
    private String folder;
}
