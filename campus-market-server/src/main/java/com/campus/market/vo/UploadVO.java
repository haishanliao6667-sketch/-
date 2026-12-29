package com.campus.market.vo;

import lombok.Data;

/**
 * 图片上传结果。
 */
@Data
public class UploadVO {

    private Long id;

    /** 相对路径，存库用 */
    private String path;

    /** 可直接用于显示的绝对地址 */
    private String url;

    /** 缩略图地址（当前与 url 相同，缩略图留到后续做） */
    private String thumbUrl;

    private Integer sizeByte;

    private Integer width;

    private Integer height;

    private String mime;
}
