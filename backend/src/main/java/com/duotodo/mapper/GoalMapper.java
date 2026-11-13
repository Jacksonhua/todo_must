package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.entity.Goal;
import org.apache.ibatis.annotations.Mapper;

/**
 * 目标表。
 */
@Mapper
public interface GoalMapper extends BaseMapper<Goal> {
}
