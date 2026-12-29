package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 敏感词条目。
 */
@Data
public class WordVO {

    private Long id;

    private String word;

    /** 1提醒 2复审 3拦截 */
    private Integer level;

    private String levelText;

    private String category;

    private Boolean enabled;

    /** 累计命中次数 */
    private Integer hitCount;

    private LocalDateTime createdAt;

    public static String levelText(Integer level) {
        if (level == null) {
            return null;
        }
        return switch (level) {
            case 1 -> "提醒";
            case 2 -> "复审";
            case 3 -> "拦截";
            default -> "未知";
        };
    }
}
