package com.campus.market.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 提交举报。
 */
@Data
public class ReportCreateRequest {

    /** 1动态 2评论 3商品 4用户 5私信 */
    @NotNull(message = "举报对象类型不能为空")
    private Integer targetType;

    @NotNull(message = "举报对象不能为空")
    private Long targetId;

    /** 1广告 2诈骗 3色情 4违法 5辱骂 6侵权 9其他 */
    @NotNull(message = "请选择举报理由")
    private Integer reasonCode;

    @Size(max = 255, message = "补充说明不超过 255 字")
    private String reasonText;

    /** 证据图片地址 */
    private List<String> evidence;
}
