package com.jarytech.nexus.core.chat.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jarytech.nexus.core.chat.entity.Conversation;

/**
 * Conversation Mapper。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Mapper
public interface ConversationMapper extends BaseMapper<Conversation> {
}
