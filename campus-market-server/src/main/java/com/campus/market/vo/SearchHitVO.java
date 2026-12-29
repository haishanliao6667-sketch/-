package com.campus.market.vo;

import lombok.Data;

/**
 * 搜索结果条目。
 *
 * <p>帖子、商品、用户三种结果统一成同一个结构，客户端只需要一种卡片渲染，
 * 靠 {@code type} 决定点进去跳哪个页面。</p>
 */
@Data
public class SearchHitVO {

    public static final String TYPE_POST = "post";
    public static final String TYPE_ITEM = "item";
    public static final String TYPE_USER = "user";

    /** post / item / user */
    private String type;

    private String typeText;

    private Long id;

    /** 主标题：帖子标题或正文首行 / 商品标题 / 用户昵称 */
    private String title;

    /** 副标题：正文摘要 / 价格与成色 / 院系年级 */
    private String summary;

    /** 封面图（帖子首图 / 商品首图 / 头像） */
    private String cover;

    /** 右侧补充信息：价格 / 信用分 */
    private String extra;

    public static String typeText(String type) {
        return switch (type) {
            case TYPE_POST -> "动态";
            case TYPE_ITEM -> "商品";
            case TYPE_USER -> "用户";
            default -> "结果";
        };
    }
}
