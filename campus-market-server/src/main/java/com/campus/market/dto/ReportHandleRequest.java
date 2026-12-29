package com.campus.market.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员处置举报。
 */
@Data
public class ReportHandleRequest {

    /** IGNORE 驳回举报 / OFFLINE 下架内容 / MUTE 禁言作者 / BAN 封禁作者 */
    @NotBlank(message = "请选择处置动作")
    private String action;

    /** 处置时长（天），MUTE / BAN 时有效；不传默认 7 天 */
    private Integer days;

    /** 处理说明，会反馈给举报人 */
    @Size(max = 255, message = "处理说明不超过 255 字")
    private String note;
}
