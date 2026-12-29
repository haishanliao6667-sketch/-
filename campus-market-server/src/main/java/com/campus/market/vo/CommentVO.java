package com.campus.market.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 评论视图对象（支持楼中楼）。
 */
@Data
public class CommentVO {

    private Long id;
    private Long postId;
    private UserBriefVO author;

    private Long parentId;
    private Long rootId;
    /** 被回复人昵称，用于「回复 @某某」展示 */
    private String replyToNickname;

    private String content;
    private Integer likeCount;
    private Integer status;

    private Boolean liked;
    private Boolean mine;
    /** 作者是动态发布者时标记「楼主」 */
    private Boolean postOwner;

    private LocalDateTime createdAt;

    /** 二级回复：仅一级评论携带，默认展示前 2 条 */
    private List<CommentVO> replies;
    /** 二级回复总数 */
    private Integer replyCount;
}
