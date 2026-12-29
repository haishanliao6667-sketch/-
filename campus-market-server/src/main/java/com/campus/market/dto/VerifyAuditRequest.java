package com.campus.market.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 认证审核（通过 / 驳回）请求。
 */
@Data
public class VerifyAuditRequest {

    /** 审核备注；驳回时作为驳回原因下发给申请人 */
    @Size(max = 200, message = "备注不超过 200 字")
    private String remark;
}
