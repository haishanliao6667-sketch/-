package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 社区动态（表 t_post）。
 */
@Data
@TableName("t_post")
public class Post {

    /** 动态ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 作者 */
    private Long userId;

    /** 分类板块 */
    private Integer categoryId;

    /** 标题（可空） */
    private String title;

    /** 正文 */
    private String content;

    /** 图片地址数组 */
    private String images;

    /** 校区 */
    private Integer campusId;

    /** 楼栋 */
    private String building;

    /** 是否匿名（树洞） */
    private Integer isAnonymous;

    /** 0公开 1仅好友 2仅自己 */
    private Integer visibility;

    /** 0待审 1正常 2下架 3作者删除 */
    private Integer status;

    /** 0通过 1提醒 2复审 3拦截 */
    private Integer auditLevel;

    /** 命中的敏感词 */
    private String auditHits;

    /** 人工复核：0无需复核 1待复核 2已通过 3已驳回 */
    private Integer reviewStatus;

    /** 点赞数 */
    private Integer likeCount;

    /** 评论数 */
    private Integer commentCount;

    /** 收藏数 */
    private Integer collectCount;

    /** 浏览数 */
    private Integer viewCount;

    /** 热度分 */
    private Integer hotScore;

    /** 置顶 */
    private Integer isTop;

    /** 加精 */
    private Integer isFeatured;

    /** 结构化扩展字段 */
    private String extra;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

}
