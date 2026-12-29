package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 敏感词库（表 t_sensitive_word）。
 */
@Data
@TableName("t_sensitive_word")
public class SensitiveWord {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 词条 */
    private String word;

    /** 1提醒 2复审 3拦截 */
    private Integer level;

    /** 分类：广告/违法/色情/代写/诈骗 */
    private String category;

    /** 启用 */
    private Integer enabled;

    /** 命中次数 */
    private Integer hitCount;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
