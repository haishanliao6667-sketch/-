package com.campus.market.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 下单请求。
 */
@Data
public class OrderCreateRequest {

    @NotNull(message = "请选择商品")
    private Long itemId;

    /** 买家留言，如约见时间地点 */
    @Size(max = 255, message = "留言不超过 255 字")
    private String remark;
}
