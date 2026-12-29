package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 动态视图对象。
 */
@Data
public class PostVO {

    private Long id;
    private UserBriefVO author;

    private Integer categoryId;
    private String categoryName;
    private String categoryCode;

    private String title;
    private String content;
    private List<String> images;

    private Integer campusId;
    private String campusName;
    private String building;

    private Boolean anonymous;

    /** 0待审 1正常 2下架 */
    private Integer status;
    private Integer auditLevel;

    private Integer likeCount;
    private Integer commentCount;
    private Integer collectCount;
    private Integer viewCount;
    private Boolean isTop;
    private Boolean isFeatured;

    /** 结构化扩展：拼单人数、失物状态等 */
    private Object extra;

    /* ---------- 与当前登录用户的关系 ---------- */
    private Boolean liked;
    private Boolean collected;
    /** 是否本人发布 */
    private Boolean mine;

    private LocalDateTime createdAt;
}
