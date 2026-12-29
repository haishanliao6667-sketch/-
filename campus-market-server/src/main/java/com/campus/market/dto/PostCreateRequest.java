package com.campus.market.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 发布 / 编辑动态请求。
 */
@Data
public class PostCreateRequest {

    /** 分类板块ID，必填（业务层校验） */
    private Integer categoryId;

    @Size(max = 60, message = "标题不超过 60 字")
    private String title;

    @Size(min = 1, max = 5000, message = "正文长度需在 1-5000 字之间")
    private String content;

    /** 图片地址列表，最多 9 张（业务层校验） */
    private List<String> images;

    private Integer campusId;

    private String building;

    /** 是否匿名（树洞板块用） */
    private Boolean anonymous;

    /** 0公开 1仅好友 2仅自己 */
    private Integer visibility;

    /** 话题标签 */
    private List<String> topics;

    /**
     * 结构化扩展，按板块约定字段：
     * 拼单 GROUP：{ "needCount": 5, "deadline": "2026-11-01 12:00", "fee": 12.5 }
     * 失物 LOST：{ "lostType": "FOUND", "itemType": "校园卡", "place": "图书馆三楼" }
     */
    private Object extra;
}
