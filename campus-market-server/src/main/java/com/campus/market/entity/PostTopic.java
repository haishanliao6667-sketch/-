package com.campus.market.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 动态-话题关联（表 t_post_topic）。
 */
@Data
@TableName("t_post_topic")
public class PostTopic {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long postId;

    private Long topicId;

}
