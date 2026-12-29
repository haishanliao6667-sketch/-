package com.campus.market.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 发布 / 编辑闲置商品请求。
 *
 * <p>必填项（类目、标题、描述、价格）在业务层校验，以便与「先审后发」的审核结果
 * 一起返回友好提示；这里只做长度与数值范围的兜底约束。</p>
 */
@Data
public class ItemCreateRequest {

    /** 类目ID，必填（业务层校验） */
    private Integer categoryId;

    @Size(max = 64, message = "标题不超过 64 字")
    private String title;

    @Size(max = 2000, message = "描述不超过 2000 字")
    private String description;

    /** 图片地址列表，最多 9 张（业务层校验） */
    private List<String> images;

    @DecimalMin(value = "0.00", message = "价格不能为负")
    @DecimalMax(value = "99999999.99", message = "价格超出范围")
    private BigDecimal price;

    @DecimalMin(value = "0.00", message = "原价不能为负")
    @DecimalMax(value = "99999999.99", message = "原价超出范围")
    private BigDecimal originalPrice;

    /** 可否议价 */
    private Boolean negotiable;

    /** 成色 10全新 9几乎全新 8轻微使用 7明显使用 5能用 */
    private Integer conditionLevel;

    /** 0面交 1自提 2快递 3均可 */
    private Integer tradeMode;

    private Integer campusId;

    private String building;

    /** 关联课程号（教材专用检索） */
    @Size(max = 32, message = "课程号不超过 32 位")
    private String courseCode;
}
