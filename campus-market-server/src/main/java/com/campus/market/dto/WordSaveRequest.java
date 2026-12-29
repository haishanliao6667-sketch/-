package com.campus.market.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增 / 修改敏感词。
 */
@Data
public class WordSaveRequest {

    /** 有 id 为修改，无 id 为新增 */
    private Long id;

    @Size(max = 64, message = "词条不超过 64 字")
    private String word;

    /** 1提醒 2复审 3拦截 */
    private Integer level;

    /** 分类：广告 / 违法 / 色情 / 代写 / 诈骗 */
    @Size(max = 32, message = "分类不超过 32 字")
    private String category;

    /** 是否启用，缺省为启用 */
    private Boolean enabled;
}
