package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 评论与回复（表 t_comment）。
 */
@Data
@TableName("t_comment")
public class Comment {

    /** 评论ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属动态 */
    private Long postId;

    /** 评论人 */
    private Long userId;

    /** 父评论，0为一级 */
    private Long parentId;

    /** 根评论，便于楼中楼聚合 */
    private Long rootId;

    /** 被回复人 */
    private Long replyToUserId;

    /** 内容 */
    private String content;

    /** 点赞数 */
    private Integer likeCount;

    /** 0待审 1正常 2下架 3折叠 */
    private Integer status;

    /** 审核级别 */
    private Integer auditLevel;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
