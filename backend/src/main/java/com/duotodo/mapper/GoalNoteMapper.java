package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.dto.UnreadNotes;
import com.duotodo.entity.GoalNote;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 目标留言表。
 */
@Mapper
public interface GoalNoteMapper extends BaseMapper<GoalNote> {

    /**
     * 批量统计"别人写给我、我还没读"的留言数（首页卡片上的小数字）。
     */
    List<UnreadNotes> countUnreadByGoalIds(@Param("goalIds") Collection<Long> goalIds,
                                            @Param("viewerId") Long viewerId);

    /**
     * 把这个目标下"别人写给我、还没读"的留言全部标记为已读。
     *
     * <p>只按 {@code author_id != 我} 过滤 —— 自己写的自己当然"读过"。
     */
    int markRead(@Param("goalId") Long goalId, @Param("viewerId") Long viewerId,
                 @Param("now") java.time.LocalDateTime now);
}
