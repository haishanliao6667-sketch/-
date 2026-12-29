package com.campus.market.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 学号认证请求。
 * <p>课程阶段不对接学校统一身份认证，仅校验格式与唯一性，审核由管理员人工完成。</p>
 */
@Data
public class VerifyRequest {

    @NotBlank(message = "学号不能为空")
    @Pattern(regexp = "^\\d{6,20}$", message = "学号格式不正确")
    private String studentNo;

    @NotBlank(message = "姓名不能为空")
    @Size(min = 2, max = 16, message = "姓名长度不正确")
    private String realName;

    @NotBlank(message = "院系不能为空")
    private String college;

    private String major;

    private String grade;
}
