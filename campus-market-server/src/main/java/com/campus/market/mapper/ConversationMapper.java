package com.campus.market.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.market.entity.Conversation;
import org.apache.ibatis.annotations.Mapper;

/**
 * Conversation 数据访问接口。
 * <p>通用 CRUD 由 MyBatis-Plus 的 BaseMapper 提供；复杂查询写在 XML 或自定义方法中。</p>
 */
@Mapper
public interface ConversationMapper extends BaseMapper<Conversation> {
}
