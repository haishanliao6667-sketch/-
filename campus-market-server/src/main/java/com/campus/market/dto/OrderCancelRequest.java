package com.campus.market.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 取消订单请求。
 */
@Data
public class OrderCancelRequest {

    @Size(max = 128, message = "取消原因不超过 128 字")
    private String reason;
}
