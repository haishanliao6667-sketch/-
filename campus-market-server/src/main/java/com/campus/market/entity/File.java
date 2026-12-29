package com.campus.market.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 图片与文件（表 t_file）。
 */
@Data
@TableName("t_file")
public class File {

    /** 文件ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 上传者 */
    private Long userId;

    /** 对象存储路径 */
    private String path;

    /** 访问地址 */
    private String url;

    /** 缩略图地址 */
    private String thumbUrl;

    /** 字节数 */
    private Integer sizeByte;

    /** 宽 */
    private Integer width;

    /** 高 */
    private Integer height;

    /** MIME类型 */
    private String mime;

    /** 被引用次数，用于孤儿文件清理 */
    private Integer refCount;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

}
