package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.dto.ItemProgress;
import com.duotodo.entity.GoalItem;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 子任务表。
 */
@Mapper
public interface GoalItemMapper extends BaseMapper<GoalItem> {

    /**
     * 批量统计多条目标的清单进度。
     *
     * <p>首页要显示「2/5」，但**不能把整个清单捞出来** —— 那会让 /me/relations 变成
     * 一次 N+1 查询。这里一条 SQL 拿齐。
     */
    List<ItemProgress> progressByGoalIds(@Param("goalIds") Collection<Long> goalIds);
}
