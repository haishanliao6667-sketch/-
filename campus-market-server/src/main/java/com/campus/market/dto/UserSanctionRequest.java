package com.campus.market.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员处置用户。
 */
@Data
public class UserSanctionRequest {

    /** MUTE 禁言 / BAN 封禁 / UNBAN 解除 */
    @NotBlank(message = "请选择处置动作")
    private String action;

    /** 时长（天），UNBAN 时忽略；不传默认 7 天 */
    private Integer days;

    @Size(max = 200, message = "原因不超过 200 字")
    private String reason;
}
