package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.entity.Comment;
import org.apache.ibatis.annotations.Mapper;

/**
 * 评论表。
 */
@Mapper
public interface CommentMapper extends BaseMapper<Comment> {
}
