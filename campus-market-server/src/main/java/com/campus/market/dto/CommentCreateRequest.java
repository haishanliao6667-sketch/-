package com.campus.market.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 发表评论 / 回复请求。
 */
@Data
public class CommentCreateRequest {

    /** 回复的父评论ID；一级评论传 0 或不传 */
    private Long parentId;

    @NotBlank(message = "评论内容不能为空")
    @Size(max = 500, message = "评论不超过 500 字")
    private String content;
}
