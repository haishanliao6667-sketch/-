package com.campus.market.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 面交核销请求：卖家输入买家出示的核销码完成订单。
 */
@Data
public class OrderVerifyRequest {

    @NotBlank(message = "请填写核销码")
    private String code;
}
